package com.espos.apps

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.espos.communication.ConnectionManager
import com.espos.core.EspResult
import com.espos.desktop.EspUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SystemMonitorView(
    context: Context,
    private val conn: ConnectionManager,
    private val scope: CoroutineScope,
    accent: Int
) : LinearLayout(context) {
    private val readingsText: TextView

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 14)
        setPadding(pad, pad, pad, pad)

        val head = LinearLayout(context).apply { orientation = HORIZONTAL }
        head.addView(EspUi.makeLabel(context, "Hardware Monitor (No fabricated values)", 13f, EspUi.INK, bold = true), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        head.addView(EspUi.makeButton(context, "Refresh", primary = true, accent = accent) { refreshReadings() })
        addView(head)

        val scroll = ScrollView(context)
        readingsText = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(EspUi.INK)
            setPadding(0, EspUi.dp(context, 12), 0, 0)
        }
        scroll.addView(readingsText)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        refreshReadings()
    }

    private fun refreshReadings() {
        val snap = conn.status.value
        val rt = Runtime.getRuntime()
        val androidUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val lastComm = if (snap.lastSuccessMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(snap.lastSuccessMs))
        } else "Never"

        val base = StringBuilder()
        base.append("=== ANDROID HOST (local) ===\n")
        base.append("Link mode:      ${snap.mode.name} (${snap.state.name})\n")
        base.append("Last response:  $lastComm\n")
        base.append("App heap used:  ${androidUsedMb} MB\n\n")
        base.append("=== ESP8266 HARDWARE (real readings) ===\n")

        if (!conn.isConnected()) {
            base.append("Not connected to ESP8266.\nConnect via Network Manager for real heap, uptime, and LittleFS data.")
            readingsText.text = base.toString()
            return
        }

        scope.launch {
            val status = conn.sendCommand("STATUS")
            val mem = conn.sendCommand("MEMORY")
            val storage = conn.sendCommand("STORAGE")
            val wifi = conn.sendCommand("WIFI")

            if (status is EspResult.Ok) {
                base.append("Firmware:       ${status.value.optString("fw")}\n")
                base.append("Uptime:         ${status.value.optLong("up")} s\n")
                base.append("Via transport:  ${status.value.optString("via")}\n")
            }
            if (mem is EspResult.Ok) {
                base.append("Free heap:      ${mem.value.optLong("heap")} B\n")
                base.append("Max free block: ${mem.value.optLong("max_blk")} B\n")
                base.append("Fragmentation:  ${mem.value.optInt("frag")}%\n")
                base.append("Min heap seen:  ${mem.value.optLong("min_heap")} B\n")
            }
            if (wifi is EspResult.Ok) {
                base.append("SoftAP SSID:    ${wifi.value.optString("ssid")}\n")
                base.append("AP IP / Port:   ${wifi.value.optString("ip")}:${wifi.value.optInt("port")}\n")
                base.append("AP Clients:     ${wifi.value.optInt("sta")}\n")
            }
            if (storage is EspResult.Ok) {
                base.append("LittleFS used:  ${storage.value.optLong("used")} / ${storage.value.optLong("total")} B\n")
            } else if (storage is EspResult.Err) {
                base.append("LittleFS:       Unavailable (${storage.code})\n")
            }
            readingsText.text = base.toString()
        }
    }
}
