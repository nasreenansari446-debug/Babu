package com.espos.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.espos.communication.EspTransport
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class UsbTransport(
    private val context: Context,
    private val baudRate: Int
) : EspTransport, SerialInputOutputManager.Listener {

    companion object {
        private const val ACTION_USB_PERMISSION = "com.espos.app.USB_PERMISSION"
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private var serialPort: UsbSerialPort? = null
    private var ioManager: SerialInputOutputManager? = null
    private var detachReceiver: BroadcastReceiver? = null
    private var lineCallback: ((String) -> Unit)? = null
    private var disconnectCallback: ((String) -> Unit)? = null
    private val rxBuffer = StringBuilder()

    override val isConnected: Boolean
        get() = serialPort?.isOpen == true

    override fun connect(onLine: (String) -> Unit, onDisconnected: (String) -> Unit) {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            throw IOException("This Android device does not support USB Host / OTG mode.")
        }

        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) {
            throw IOException("No supported USB serial device found. Check your OTG adapter and data cable.")
        }

        val driver = drivers.first()
        val device = driver.device

        if (!usbManager.hasPermission(device)) {
            val granted = requestPermissionBlocking(device)
            if (!granted) {
                throw IOException("USB permission denied for CH340 device.")
            }
        }

        val connection = usbManager.openDevice(device)
            ?: throw IOException("Unable to open USB device handle.")

        val port = driver.ports.firstOrNull()
            ?: throw IOException("USB serial driver exposes no ports.")

        port.open(connection)
        port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        try { port.setDTR(false) } catch (_: UnsupportedOperationException) {}
        try { port.setRTS(false) } catch (_: UnsupportedOperationException) {}

        serialPort = port
        lineCallback = onLine
        disconnectCallback = onDisconnected

        registerDetachReceiver(device)
        ioManager = SerialInputOutputManager(port, this).also { it.start() }
    }

    private fun requestPermissionBlocking(device: UsbDevice): Boolean {
        val latch = CountDownLatch(1)
        var granted = false

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == ACTION_USB_PERMISSION) {
                    granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    latch.countDown()
                }
            }
        }

        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val permIntent = Intent(ACTION_USB_PERMISSION).apply {
            // Required for mutable PendingIntent on Android 13 (API 33+)
            setPackage(context.packageName)
        }
        val pendingIntent = PendingIntent.getBroadcast(context, 0, permIntent, flags)
        usbManager.requestPermission(device, pendingIntent)

        latch.await(15, TimeUnit.SECONDS)
        try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
        return granted
    }

    private fun registerDetachReceiver(device: UsbDevice) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                    val detached: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    if (detached?.deviceId == device.deviceId) {
                        disconnect()
                        disconnectCallback?.invoke("USB cable disconnected")
                    }
                }
            }
        }
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        detachReceiver = receiver
    }

    override fun onNewData(data: ByteArray) {
        val chunk = String(data, Charsets.UTF_8)
        synchronized(rxBuffer) {
            for (ch in chunk) {
                if (ch == '\r') continue
                if (ch == '\n') {
                    val line = rxBuffer.toString().trim()
                    rxBuffer.setLength(0)
                    // Filter out ESP8266 ROM boot noise printed at 74880 baud
                    if (line.startsWith("{")) {
                        lineCallback?.invoke(line)
                    }
                } else if (rxBuffer.length < 1024) {
                    rxBuffer.append(ch)
                } else {
                    rxBuffer.setLength(0)
                }
            }
        }
    }

    override fun onRunError(e: Exception) {
        disconnect()
        disconnectCallback?.invoke("USB serial error: ${e.message}")
    }

    override fun sendRaw(frame: String) {
        val port = serialPort ?: throw IOException("USB port not open")
        port.write(frame.toByteArray(Charsets.UTF_8), 2000)
    }

    override fun disconnect() {
        ioManager?.listener = null
        ioManager?.stop()
        ioManager = null
        try { serialPort?.close() } catch (_: Exception) {}
        serialPort = null
        detachReceiver?.let {
            try { context.unregisterReceiver(it) } catch (_: Exception) {}
        }
        detachReceiver = null
        synchronized(rxBuffer) { rxBuffer.setLength(0) }
    }
}
