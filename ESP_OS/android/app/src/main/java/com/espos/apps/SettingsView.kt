package com.espos.apps

import android.content.Context
import android.os.Build
import android.widget.LinearLayout
import android.widget.ScrollView
import com.espos.communication.ConnectionManager
import com.espos.desktop.EspUi
import com.espos.settings.SettingsManager
import com.espos.storage.AndroidLocalStore

class SettingsView(
    context: Context,
    private val settings: SettingsManager,
    private val conn: ConnectionManager,
    private val localStore: AndroidLocalStore,
    private val accent: Int,
    private val onApplied: () -> Unit
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val scroll = ScrollView(context)
        val col = LinearLayout(context).apply {
            orientation = VERTICAL
            val pad = EspUi.dp(context, 14)
            setPadding(pad, pad, pad, pad)
        }

        col.addView(EspUi.makeLabel(context, "Clock Format", 13f, accent, bold = true))
        val clockRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        clockRow.addView(EspUi.makeButton(context, "24-hour") { settings.use24HourClock = true; onApplied() })
        clockRow.addView(EspUi.makeButton(context, "12-hour") { settings.use24HourClock = false; onApplied() })
        col.addView(clockRow)

        col.addView(EspUi.makeLabel(context, "Theme Accent", 13f, accent, bold = true).apply { setPadding(0, EspUi.dp(context, 12), 0, 0) })
        val themeRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf("Cyan", "Sky Blue", "Emerald").forEach { name ->
            themeRow.addView(EspUi.makeButton(context, name) { settings.accentTheme = name; onApplied() })
        }
        col.addView(themeRow)

        col.addView(EspUi.makeLabel(context, "Wallpaper", 13f, accent, bold = true).apply { setPadding(0, EspUi.dp(context, 12), 0, 0) })
        val wallRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf("Deep Navy", "Midnight Slate", "Carbon Blue").forEach { name ->
            wallRow.addView(EspUi.makeButton(context, name) { settings.wallpaperStyle = name; onApplied() })
        }
        col.addView(wallRow)

        col.addView(EspUi.makeLabel(context, "USB CH340 Baud Rate", 13f, accent, bold = true).apply { setPadding(0, EspUi.dp(context, 12), 0, 0) })
        val baudRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf(115200, 57600, 38400, 9600).forEach { b ->
            baudRow.addView(EspUi.makeButton(context, b.toString()) { settings.usbBaudRate = b; onApplied() })
        }
        col.addView(baudRow)

        col.addView(EspUi.makeLabel(context, "Device & Storage Info", 13f, accent, bold = true).apply { setPadding(0, EspUi.dp(context, 14), 0, 4) })
        val freeMb = localStore.usableSpaceBytes() / (1024L * 1024L)
        col.addView(EspUi.makeLabel(context, "Android: ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})", 12f, EspUi.MUTED))
        col.addView(EspUi.makeLabel(context, "Local free space: ${freeMb} MB", 12f, EspUi.MUTED))
        col.addView(EspUi.makeLabel(context, "ESP8266 link: ${conn.status.value.mode.name} · ${conn.status.value.state.name}", 12f, EspUi.MUTED))

        col.addView(EspUi.makeLabel(context, "About ESP OS 1.0", 13f, accent, bold = true).apply { setPadding(0, EspUi.dp(context, 14), 0, 4) })
        col.addView(EspUi.makeLabel(context, "Native Kotlin Android Desktop + NodeMCU V3 ESP8266 Core 3.1.2. Offline-first, zero WebView, zero Play Services.", 12f, EspUi.MUTED))

        col.addView(EspUi.makeButton(context, "Reset application settings", primary = false) {
            settings.resetAll()
            onApplied()
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 16) })

        scroll.addView(col)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}
