package com.espos.communication

import android.content.Context
import com.espos.core.ConnectionSnapshot
import com.espos.core.ConnectionState
import com.espos.core.EspResult
import com.espos.core.TransportMode
import com.espos.settings.SettingsManager
import com.espos.usb.UsbTransport
import com.espos.wifi.WifiTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class ConnectionManager(
    private val context: Context,
    private val settings: SettingsManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandMutex = Mutex()
    private val nextId = AtomicLong(1L)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<EspProtocol.ParsedFrame.Response>>()
    private val transferLocked = AtomicBoolean(false)

    private var activeTransport: EspTransport? = null

    private val _status = MutableStateFlow(ConnectionSnapshot())
    val status: StateFlow<ConnectionSnapshot> = _status.asStateFlow()

    private val _events = MutableStateFlow<String?>(null)
    val events: StateFlow<String?> = _events.asStateFlow()

    fun isConnected(): Boolean = _status.value.state == ConnectionState.CONNECTED

    fun connectUsb(baudRate: Int = settings.usbBaudRate) {
        if (transferLocked.get()) {
            _status.value = _status.value.copy(detail = "Finish active file transfer before switching")
            return
        }
        scope.launch {
            disconnectInternal("Switching to USB")
            _status.value = ConnectionSnapshot(TransportMode.USB, ConnectionState.CONNECTING, "Opening CH340 USB serial @ $baudRate bps...")
            val transport = UsbTransport(context, baudRate)
            try {
                transport.connect(
                    onLine = { handleIncomingLine(it) },
                    onDisconnected = { reason -> handleTransportDropped(TransportMode.USB, reason) }
                )
                activeTransport = transport
                _status.value = ConnectionSnapshot(TransportMode.USB, ConnectionState.CONNECTED, "USB Serial · $baudRate bps", System.currentTimeMillis())
                sendCommand("PING")
            } catch (e: Exception) {
                transport.disconnect()
                activeTransport = null
                _status.value = ConnectionSnapshot(TransportMode.USB, ConnectionState.ERROR, e.message ?: "USB connection failed")
            }
        }
    }

    fun connectWifi(ip: String = settings.wifiIp, port: Int = settings.wifiPort) {
        if (transferLocked.get()) {
            _status.value = _status.value.copy(detail = "Finish active file transfer before switching")
            return
        }
        scope.launch {
            disconnectInternal("Switching to Wi-Fi")
            _status.value = ConnectionSnapshot(TransportMode.WIFI, ConnectionState.CONNECTING, "Connecting to $ip:$port...")
            val transport = WifiTransport(context, ip, port)
            try {
                transport.connect(
                    onLine = { handleIncomingLine(it) },
                    onDisconnected = { reason -> handleTransportDropped(TransportMode.WIFI, reason) }
                )
                activeTransport = transport
                _status.value = ConnectionSnapshot(TransportMode.WIFI, ConnectionState.CONNECTED, "Wi-Fi TCP · $ip:$port", System.currentTimeMillis())
                sendCommand("PING")
            } catch (e: Exception) {
                transport.disconnect()
                activeTransport = null
                _status.value = ConnectionSnapshot(TransportMode.WIFI, ConnectionState.ERROR, e.message ?: "Wi-Fi connection failed")
            }
        }
    }

    fun disconnect() {
        if (transferLocked.get()) {
            _status.value = _status.value.copy(detail = "Waiting for file transfer to finish before disconnect")
            return
        }
        scope.launch {
            disconnectInternal("Disconnected by user")
            _status.value = ConnectionSnapshot(TransportMode.DISCONNECTED, ConnectionState.DISCONNECTED, "Not connected")
        }
    }

    private fun disconnectInternal(reason: String) {
        activeTransport?.disconnect()
        activeTransport = null
        failAllPending("E_DISCONNECTED", reason)
    }

    private fun handleTransportDropped(mode: TransportMode, reason: String) {
        activeTransport = null
        transferLocked.set(false)
        failAllPending("E_DISCONNECTED", reason)
        _status.value = ConnectionSnapshot(mode, ConnectionState.ERROR, reason)
    }

    private fun failAllPending(code: String, message: String) {
        val entries = pending.entries.toList()
        entries.forEach { (id, deferred) ->
            pending.remove(id)
            deferred.complete(EspProtocol.ParsedFrame.Response(id, false, null, code, message))
        }
    }

    private fun handleIncomingLine(line: String) {
        val parsed = EspProtocol.parseResponse(line) ?: return
        when (parsed) {
            is EspProtocol.ParsedFrame.Response -> {
                _status.value = _status.value.copy(lastSuccessMs = System.currentTimeMillis())
                pending.remove(parsed.id)?.complete(parsed)
            }
            is EspProtocol.ParsedFrame.Event -> {
                _events.value = "Event: ${parsed.name}"
            }
        }
    }

    suspend fun sendCommand(
        command: String,
        params: JSONObject? = null,
        timeoutMs: Long = EspProtocol.REQUEST_TIMEOUT_MS
    ): EspResult<JSONObject> = withContext(Dispatchers.IO) {
        val upper = command.uppercase()
        if (upper !in EspProtocol.ALLOWED_COMMANDS) {
            return@withContext EspResult.Err("E_UNKNOWN_CMD", "Command '$upper' is not allowed")
        }
        commandMutex.withLock {
            val transport = activeTransport
                ?: return@withLock EspResult.Err("E_DISCONNECTED", "ESP8266 is not connected")
            if (!transport.isConnected) {
                return@withLock EspResult.Err("E_DISCONNECTED", "Transport is closed")
            }

            val id = nextId.getAndIncrement()
            val frame = try {
                EspProtocol.buildRequest(id, upper, params)
            } catch (e: Exception) {
                return@withLock EspResult.Err("E_FRAME_TOO_LARGE", e.message ?: "Frame build error")
            }

            val deferred = CompletableDeferred<EspProtocol.ParsedFrame.Response>()
            pending[id] = deferred
            try {
                transport.sendRaw(frame)
            } catch (e: Exception) {
                pending.remove(id)
                handleTransportDropped(_status.value.mode, e.message ?: "Write failed")
                return@withLock EspResult.Err("E_IO", e.message ?: "Send failed")
            }

            val response = withTimeoutOrNull(timeoutMs) { deferred.await() }
            pending.remove(id)
            if (response == null) {
                return@withLock EspResult.Err("E_TIMEOUT", "ESP8266 did not respond within ${timeoutMs} ms")
            }
            if (!response.ok) {
                return@withLock EspResult.Err(response.errorCode ?: "E_FAIL", response.errorMessage ?: "Command failed")
            }
            if (upper == "RESTART") {
                disconnectInternal("ESP8266 restarting")
                _status.value = ConnectionSnapshot(TransportMode.DISCONNECTED, ConnectionState.DISCONNECTED, "ESP8266 restarted — reconnect when ready")
            }
            EspResult.Ok(response.data ?: JSONObject())
        }
    }

    suspend fun withTransferLock(block: suspend () -> Unit) {
        transferLocked.set(true)
        _status.value = _status.value.copy(transferLocked = true)
        try {
            block()
        } finally {
            transferLocked.set(false)
            _status.value = _status.value.copy(transferLocked = false)
        }
    }

    fun shutdown() {
        disconnectInternal("Application closed")
        scope.cancel()
    }
}
