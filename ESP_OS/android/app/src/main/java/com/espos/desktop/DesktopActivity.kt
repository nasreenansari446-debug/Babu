package com.espos.desktop

import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.espos.app.EspOsApplication
import com.espos.apps.CalculatorView
import com.espos.apps.CalendarView
import com.espos.apps.ClockView
import com.espos.apps.FileManagerView
import com.espos.apps.NetworkManagerView
import com.espos.apps.NotepadView
import com.espos.apps.SettingsView
import com.espos.apps.SystemMonitorView
import com.espos.apps.TerminalView
import com.espos.core.AppCategory
import com.espos.core.ConnectionState
import com.espos.core.EspAppId
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DesktopActivity : AppCompatActivity() {
    private lateinit var app: EspOsApplication
    private lateinit var workspace: FrameLayout
    private lateinit var windowManager: EspWindowManager
    private lateinit var taskbarApps: LinearLayout
    private lateinit var statusConnText: TextView
    private lateinit var statusClockText: TextView
    private lateinit var statusBatteryText: TextView
    private lateinit var launcherOverlay: FrameLayout
    private lateinit var notificationsOverlay: FrameLayout
    private lateinit var rootContainer: LinearLayout

    private val notifications = mutableListOf("ESP OS 1.0 desktop started (offline mode ready)")
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            updateStatusBarClockAndBattery()
            clockHandler.postDelayed(this, 15000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as EspOsApplication
        buildDesktopUi()
        observeConnection()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    launcherOverlay.visibility == View.VISIBLE -> launcherOverlay.visibility = View.GONE
                    notificationsOverlay.visibility == View.VISIBLE -> notificationsOverlay.visibility = View.GONE
                    windowManager.handleBack() -> Unit
                    else -> confirmExitDesktop()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        clockHandler.post(clockTick)
    }

    override fun onPause() {
        clockHandler.removeCallbacks(clockTick)
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        workspace.post { windowManager.applyLayoutMode() }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.isCtrlPressed == true && keyCode == KeyEvent.KEYCODE_SPACE) {
            toggleLauncher()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isTabletLayout(): Boolean =
        resources.configuration.smallestScreenWidthDp >= 600

    private fun accent(): Int = EspUi.accentFor(app.settings.accentTheme)

    private fun buildDesktopUi() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(wallpaperColor())
        }

        // Top Status Bar
        val statusBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(EspUi.SURFACE)
            setPadding(EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 8), EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 8))
        }
        statusBar.addView(EspUi.makeLabel(this, "ESP OS 1.0", 13f, EspUi.INK, bold = true))
        val spacer = View(this)
        statusBar.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        statusConnText = EspUi.makeLabel(this, "ESP: Off", 11f, EspUi.MUTED).apply {
            setPadding(EspUi.dp(this@DesktopActivity, 10), 0, EspUi.dp(this@DesktopActivity, 10), 0)
            setOnClickListener { openApp(EspAppId.NETWORK_MANAGER) }
        }
        statusBatteryText = EspUi.makeLabel(this, "--%", 11f, EspUi.MUTED).apply {
            setPadding(0, 0, EspUi.dp(this@DesktopActivity, 10), 0)
        }
        statusClockText = EspUi.makeLabel(this, "--:--", 12f, EspUi.INK, bold = true).apply {
            setOnClickListener { toggleNotifications() }
        }
        statusBar.addView(statusConnText)
        statusBar.addView(statusBatteryText)
        statusBar.addView(statusClockText)
        rootContainer.addView(statusBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Main Desktop Workspace (icons + floating/full windows + overlays)
        workspace = FrameLayout(this)
        val iconGridScroll = ScrollView(this)
        val iconGrid = GridLayout(this).apply {
            columnCount = if (isTabletLayout()) 5 else 3
            val pad = EspUi.dp(this@DesktopActivity, 16)
            setPadding(pad, pad, pad, pad)
        }
        EspAppId.values().forEach { id ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = EspUi.panelBg(EspUi.SURFACE, EspUi.BORDER, 10, this@DesktopActivity)
                setPadding(EspUi.dp(this@DesktopActivity, 10), EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 10), EspUi.dp(this@DesktopActivity, 14))
                setOnClickListener { openApp(id) }
            }
            val badge = TextView(this).apply {
                text = id.title.take(2).uppercase()
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(EspUi.CANVAS)
                background = EspUi.panelBg(if (id.needsEsp) EspUi.BLUE else accent(), if (id.needsEsp) EspUi.BLUE else accent(), 8, this@DesktopActivity)
            }
            tile.addView(badge, LinearLayout.LayoutParams(EspUi.dp(this, 42), EspUi.dp(this, 42)))
            val label = EspUi.makeLabel(this, id.title, 11f, EspUi.INK).apply {
                gravity = Gravity.CENTER
                setPadding(0, EspUi.dp(this@DesktopActivity, 8), 0, 0)
            }
            tile.addView(label)
            val glp = GridLayout.LayoutParams().apply {
                width = EspUi.dp(this@DesktopActivity, 96)
                setMargins(EspUi.dp(this@DesktopActivity, 6), EspUi.dp(this@DesktopActivity, 6), EspUi.dp(this@DesktopActivity, 6), EspUi.dp(this@DesktopActivity, 6))
            }
            iconGrid.addView(tile, glp)
        }
        iconGridScroll.addView(iconGrid)
        workspace.addView(iconGridScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        windowManager = EspWindowManager(this, workspace, ::isTabletLayout, ::refreshTaskbar)

        launcherOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(0xDD060E1A.toInt())
            setOnClickListener { visibility = View.GONE }
        }
        notificationsOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(0x99060E1A.toInt())
            setOnClickListener { visibility = View.GONE }
        }
        workspace.addView(launcherOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        workspace.addView(notificationsOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        rootContainer.addView(workspace, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Taskbar
        val taskbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(EspUi.SURFACE)
            setPadding(EspUi.dp(this@DesktopActivity, 8), EspUi.dp(this@DesktopActivity, 6), EspUi.dp(this@DesktopActivity, 8), EspUi.dp(this@DesktopActivity, 6))
        }
        taskbar.addView(EspUi.makeButton(this, "Apps", primary = true, accent = accent()) { toggleLauncher() })

        val appsScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        taskbarApps = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(EspUi.dp(this@DesktopActivity, 8), 0, EspUi.dp(this@DesktopActivity, 8), 0)
        }
        appsScroll.addView(taskbarApps)
        taskbar.addView(appsScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        taskbar.addView(EspUi.makeButton(this, "Alerts") { toggleNotifications() })
        val powerSpace = View(this)
        taskbar.addView(powerSpace, LinearLayout.LayoutParams(EspUi.dp(this, 6), 1))
        taskbar.addView(EspUi.makeButton(this, "Exit") { confirmExitDesktop() })
        rootContainer.addView(taskbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        setContentView(rootContainer)
    }

    private fun wallpaperColor(): Int = when (app.settings.wallpaperStyle) {
        "Midnight Slate" -> 0xFF0A1424.toInt()
        "Carbon Blue" -> 0xFF040A14.toInt()
        else -> EspUi.CANVAS
    }

    private fun observeConnection() {
        lifecycleScope.launch {
            app.connectionManager.status.collect { snap ->
                val color = when (snap.state) {
                    ConnectionState.CONNECTED -> EspUi.OK
                    ConnectionState.CONNECTING -> EspUi.WARN
                    ConnectionState.ERROR -> EspUi.ERR
                    ConnectionState.DISCONNECTED -> EspUi.MUTED
                }
                statusConnText.text = when (snap.state) {
                    ConnectionState.CONNECTED -> "${snap.mode.name}: On"
                    ConnectionState.CONNECTING -> "Connecting..."
                    ConnectionState.ERROR -> "ESP: Error"
                    ConnectionState.DISCONNECTED -> "ESP: Off"
                }
                statusConnText.setTextColor(color)
                if (snap.state == ConnectionState.ERROR) {
                    pushNotification("Connection warning: ${snap.detail}")
                }
            }
        }
    }

    private fun pushNotification(msg: String) {
        val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        notifications.add(0, "[$stamp] $msg")
        if (notifications.size > 20) notifications.removeLast()
    }

    private fun updateStatusBarClockAndBattery() {
        val pattern = if (app.settings.use24HourClock) "HH:mm · MMM d" else "h:mm a · MMM d"
        statusClockText.text = SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) {
            statusBatteryText.text = "${(level * 100) / scale}%"
        }
    }

    private fun openApp(id: EspAppId) {
        launcherOverlay.visibility = View.GONE
        notificationsOverlay.visibility = View.GONE
        app.settings.pushRecent(id.name)
        windowManager.openOrFocus(id, { createAppView(id) }, accent())
    }

    private fun createAppView(id: EspAppId): View = when (id) {
        EspAppId.CALCULATOR -> CalculatorView(this, accent())
        EspAppId.CLOCK -> ClockView(this, app.settings, accent())
        EspAppId.CALENDAR -> CalendarView(this, app.localStore, accent())
        EspAppId.NOTEPAD -> NotepadView(this, app.localStore, accent())
        EspAppId.FILE_MANAGER -> FileManagerView(this, app.connectionManager, app.localStore, lifecycleScope, accent())
        EspAppId.TERMINAL -> TerminalView(this, app.connectionManager, lifecycleScope, accent())
        EspAppId.SYSTEM_MONITOR -> SystemMonitorView(this, app.connectionManager, lifecycleScope, accent())
        EspAppId.NETWORK_MANAGER -> NetworkManagerView(this, app.connectionManager, app.settings, lifecycleScope, accent())
        EspAppId.SETTINGS -> SettingsView(this, app.settings, app.connectionManager, app.localStore, accent()) {
            rootContainer.setBackgroundColor(wallpaperColor())
            updateStatusBarClockAndBattery()
            pushNotification("Settings applied")
        }
    }

    private fun refreshTaskbar() {
        taskbarApps.removeAllViews()
        val active = windowManager.activeApp()
        windowManager.openWindows().forEach { win ->
            val label = if (win.minimized) "[${win.appId.title}]" else win.appId.title
            val btn = EspUi.makeButton(this, label, primary = (win.appId == active && !win.minimized), accent = accent()) {
                openApp(win.appId)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = EspUi.dp(this@DesktopActivity, 6)
            }
            taskbarApps.addView(btn, lp)
        }
    }

    private fun toggleLauncher() {
        notificationsOverlay.visibility = View.GONE
        if (launcherOverlay.visibility == View.VISIBLE) {
            launcherOverlay.visibility = View.GONE
            return
        }
        launcherOverlay.removeAllViews()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = EspUi.panelBg(EspUi.SURFACE, EspUi.BORDER, 12, this@DesktopActivity)
            setPadding(EspUi.dp(this@DesktopActivity, 16), EspUi.dp(this@DesktopActivity, 16), EspUi.dp(this@DesktopActivity, 16), EspUi.dp(this@DesktopActivity, 16))
            isClickable = true
        }
        card.addView(EspUi.makeLabel(this, "Application Launcher", 16f, EspUi.INK, bold = true))

        val search = EditText(this).apply {
            hint = "Search ESP OS applications..."
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, this@DesktopActivity)
            setPadding(EspUi.dp(this@DesktopActivity, 12), EspUi.dp(this@DesktopActivity, 8), EspUi.dp(this@DesktopActivity, 12), EspUi.dp(this@DesktopActivity, 8))
        }
        card.addView(search, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = EspUi.dp(this@DesktopActivity, 10)
            bottomMargin = EspUi.dp(this@DesktopActivity, 10)
        })

        var selectedCat: AppCategory? = null
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun renderList(q: String) {
            listContainer.removeAllViews()
            val query = q.trim().lowercase()
            val items = EspAppId.values().filter { id ->
                (selectedCat == null || id.category == selectedCat) &&
                (query.isEmpty() || id.title.lowercase().contains(query) || id.description.lowercase().contains(query))
            }
            if (items.isEmpty()) {
                listContainer.addView(EspUi.makeLabel(this, "No matching apps.", 12f, EspUi.MUTED))
                return
            }
            items.forEach { id ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = EspUi.panelBg(EspUi.RAISED, EspUi.BORDER, 6, this@DesktopActivity)
                    setPadding(EspUi.dp(this@DesktopActivity, 12), EspUi.dp(this@DesktopActivity, 10), EspUi.dp(this@DesktopActivity, 12), EspUi.dp(this@DesktopActivity, 10))
                    setOnClickListener { openApp(id) }
                }
                val tag = if (id.pinned) "${id.category.label} · Pinned" else id.category.label
                row.addView(EspUi.makeLabel(this, "${id.title}  (${tag})", 13f, EspUi.INK, bold = true))
                row.addView(EspUi.makeLabel(this, id.description, 11f, EspUi.MUTED))
                listContainer.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = EspUi.dp(this@DesktopActivity, 6)
                })
            }
        }

        val catScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        listOf<Pair<String, AppCategory?>>(
            "All" to null,
            "System" to AppCategory.SYSTEM,
            "Utilities" to AppCategory.UTILITIES,
            "Productivity" to AppCategory.PRODUCTIVITY,
            "Network" to AppCategory.NETWORK,
            "Info" to AppCategory.INFORMATION
        ).forEach { (label, cat) ->
            val btn = EspUi.makeButton(this, label, accent = accent()) {
                selectedCat = cat
                renderList(search.text.toString())
            }
            catRow.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = EspUi.dp(this@DesktopActivity, 6)
            })
        }
        catScroll.addView(catRow)
        card.addView(catScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = EspUi.dp(this@DesktopActivity, 10)
        })

        val scroll = ScrollView(this)
        scroll.addView(listContainer)
        card.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderList(s?.toString() ?: "")
            override fun afterTextChanged(s: Editable?) = Unit
        })
        renderList("")

        launcherOverlay.addView(card, FrameLayout.LayoutParams(
            if (isTabletLayout()) EspUi.dp(this, 440) else FrameLayout.LayoutParams.MATCH_PARENT,
            if (isTabletLayout()) EspUi.dp(this, 480) else FrameLayout.LayoutParams.MATCH_PARENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            val m = EspUi.dp(this@DesktopActivity, 12)
            setMargins(m, m, m, m)
        })
        launcherOverlay.visibility = View.VISIBLE
    }

    private fun toggleNotifications() {
        launcherOverlay.visibility = View.GONE
        if (notificationsOverlay.visibility == View.VISIBLE) {
            notificationsOverlay.visibility = View.GONE
            return
        }
        notificationsOverlay.removeAllViews()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = EspUi.panelBg(EspUi.SURFACE, EspUi.BORDER, 10, this@DesktopActivity)
            setPadding(EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 14), EspUi.dp(this@DesktopActivity, 14))
            isClickable = true
        }
        panel.addView(EspUi.makeLabel(this, "Notifications", 14f, EspUi.INK, bold = true))
        val scroll = ScrollView(this)
        val items = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        notifications.forEach { n ->
            val tv = EspUi.makeLabel(this, n, 12f, EspUi.MUTED).apply {
                setPadding(0, EspUi.dp(this@DesktopActivity, 6), 0, EspUi.dp(this@DesktopActivity, 6))
            }
            items.addView(tv)
        }
        scroll.addView(items)
        panel.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, EspUi.dp(this, 220)))
        panel.addView(EspUi.makeButton(this, "Clear alerts") {
            notifications.clear()
            notifications.add("No active notifications")
            notificationsOverlay.visibility = View.GONE
        })
        notificationsOverlay.addView(panel, FrameLayout.LayoutParams(EspUi.dp(this, 300), FrameLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            val m = EspUi.dp(this@DesktopActivity, 12)
            setMargins(m, m, m, m)
        })
        notificationsOverlay.visibility = View.VISIBLE
    }

    private fun confirmExitDesktop() {
        AlertDialog.Builder(this)
            .setTitle("Shut down ESP OS 1.0?")
            .setMessage("This closes all open desktop windows and disconnects the ESP8266 link.")
            .setPositiveButton("Shut down") { _, _ ->
                setContentView(BootScreenView(this, "Shutting down ESP OS 1.0..."))
                app.connectionManager.disconnect()
                Handler(Looper.getMainLooper()).postDelayed({ finish() }, 700L)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
