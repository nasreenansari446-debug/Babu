package com.espos.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.espos.communication.EspTransport
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class WifiTransport(
    private val context: Context,
    private val host: String,
    private val port: Int
) : EspTransport {

    private var socket: Socket? = null
    private var output: OutputStream? = null
    private var readerThread: Thread? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val active = AtomicBoolean(false)

    override val isConnected: Boolean
        get() = active.get() && socket?.isClosed == false

    override fun connect(onLine: (String) -> Unit, onDisconnected: (String) -> Unit) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifiNetwork = findWifiNetworkNoInternet(cm)

        val sock = Socket()
        sock.tcpNoDelay = true
        // Bind directly to the ESP8266 Wi-Fi AP so Android 13 doesn't route to mobile data
        if (wifiNetwork != null) {
            try {
                wifiNetwork.bindSocket(sock)
            } catch (_: Exception) {
                // Continue and attempt normal route if binding is unnecessary
            }
        }

        try {
            sock.connect(InetSocketAddress(host, port), 5000)
        } catch (e: Exception) {
            try { sock.close() } catch (_: Exception) {}
            throw IOException("Cannot reach $host:$port. Join ESP_OS_8266 Wi-Fi and tap Stay connected.")
        }

        socket = sock
        output = sock.getOutputStream()
        active.set(true)

        readerThread = Thread({
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                while (active.get()) {
                    val line = reader.readLine() ?: break
                    if (line.trim().startsWith("{")) {
                        onLine(line.trim())
                    }
                }
                if (active.getAndSet(false)) {
                    onDisconnected("Wi-Fi TCP connection closed by ESP8266")
                }
            } catch (e: Exception) {
                if (active.getAndSet(false)) {
                    onDisconnected("Wi-Fi link lost: ${e.message}")
                }
            }
        }, "EspOsWifiRx").apply { isDaemon = true; start() }
    }

    private fun findWifiNetworkNoInternet(cm: ConnectivityManager): Network? {
        val latch = CountDownLatch(1)
        var found: Network? = null
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                found = network
                latch.countDown()
            }
            override fun onUnavailable() {
                latch.countDown()
            }
        }
        networkCallback = callback
        return try {
            cm.requestNetwork(request, callback)
            latch.await(1500, TimeUnit.MILLISECONDS)
            found
        } catch (_: Exception) {
            null
        }
    }

    override fun sendRaw(frame: String) {
        val out = output ?: throw IOException("Wi-Fi socket is not open")
        out.write(frame.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    override fun disconnect() {
        active.set(false)
        try { output?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        output = null
        socket = null
        readerThread = null
        networkCallback?.let {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        networkCallback = null
    }
}
