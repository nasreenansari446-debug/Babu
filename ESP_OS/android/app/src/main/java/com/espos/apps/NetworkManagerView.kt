package com.espos.apps

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.espos.communication.ConnectionManager
import com.espos.core.EspResult
import com.espos.desktop.EspUi
import com.espos.settings.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class NetworkManagerView(
    context: Context,
    private val conn: ConnectionManager,
    private val settings: SettingsManager,
    private val scope: CoroutineScope,
    accent: Int
) : LinearLayout(context) {
    private lateinit var statusLabel: TextView
    private lateinit var testOutput: TextView

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 14)
        setPadding(pad, pad, pad, pad)

        statusLabel = EspUi.makeLabel(context, "Status: Checking...", 13f, EspUi.INK, bold = true)
        addView(statusLabel)

        addView(EspUi.makeLabel(context, "Wi-Fi SoftAP TCP (join ESP_OS_8266 and tap Stay connected)", 12f, accent, bold = true).apply {
            setPadding(0, EspUi.dp(context, 12), 0, EspUi.dp(context, 4))
        })

        val ipEdit = EditText(context).apply {
            setText(settings.wifiIp)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        val portEdit = EditText(context).apply {
            setText(settings.wifiPort.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        addView(ipEdit)
        addView(portEdit, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 6) })

        val wifiBtns = LinearLayout(context).apply { orientation = HORIZONTAL }
        wifiBtns.addView(EspUi.makeButton(context, "Connect Wi-Fi", primary = true, accent = accent) {
            val ip = ipEdit.text.toString().trim().ifBlank { "192.168.4.1" }
            val port = portEdit.text.toString().toIntOrNull() ?: 5000
            settings.wifiIp = ip
            settings.wifiPort = port
            conn.connectWifi(ip, port)
        })
        wifiBtns.addView(EspUi.makeButton(context, "Disconnect") { conn.disconnect() })
        addView(wifiBtns, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 8) })

        addView(EspUi.makeLabel(context, "USB Serial CH340 (OTG adapter + data cable required)", 12f, accent, bold = true).apply {
            setPadding(0, EspUi.dp(context, 16), 0, EspUi.dp(context, 4))
        })
        val usbBtns = LinearLayout(context).apply { orientation = HORIZONTAL }
        usbBtns.addView(EspUi.makeButton(context, "Connect USB (${settings.usbBaudRate})", accent = accent) {
            conn.connectUsb(settings.usbBaudRate)
        })
        usbBtns.addView(EspUi.makeButton(context, "Test PING") {
            scope.launch {
                val res = conn.sendCommand("PING")
                testOutput.text = if (res is EspResult.Ok) "PING OK: ${res.value}" else "PING failed: ${(res as EspResult.Err).message}"
            }
        })
        addView(usbBtns)

        testOutput = EspUi.makeLabel(context, "No connection test run yet.", 12f, EspUi.MUTED).apply {
            setPadding(0, EspUi.dp(context, 12), 0, 0)
        }
        addView(testOutput)

        scope.launch {
            conn.status.collect { snap ->
                statusLabel.text = "Mode: ${snap.mode.name} · ${snap.state.name}\n${snap.detail}"
            }
        }
    }
}
