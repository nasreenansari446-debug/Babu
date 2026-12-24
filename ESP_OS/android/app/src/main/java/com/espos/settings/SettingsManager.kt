package com.espos.settings

import android.content.Context
import com.espos.communication.EspProtocol

class SettingsManager(context: Context) {
    private val prefs = context.getSharedPreferences("esp_os_settings", Context.MODE_PRIVATE)

    var use24HourClock: Boolean
        get() = prefs.getBoolean("clock_24h", true)
        set(value) = prefs.edit().putBoolean("clock_24h", value).apply()

    var usbBaudRate: Int
        get() = prefs.getInt("usb_baud", EspProtocol.DEFAULT_BAUD)
        set(value) = prefs.edit().putInt("usb_baud", value).apply()

    var wifiIp: String
        get() = prefs.getString("wifi_ip", EspProtocol.DEFAULT_WIFI_IP) ?: EspProtocol.DEFAULT_WIFI_IP
        set(value) = prefs.edit().putString("wifi_ip", value.trim()).apply()

    var wifiPort: Int
        get() = prefs.getInt("wifi_port", EspProtocol.DEFAULT_WIFI_PORT)
        set(value) = prefs.edit().putInt("wifi_port", value).apply()

    var accentTheme: String
        get() = prefs.getString("accent_theme", "Cyan") ?: "Cyan"
        set(value) = prefs.edit().putString("accent_theme", value).apply()

    var wallpaperStyle: String
        get() = prefs.getString("wallpaper", "Deep Navy") ?: "Deep Navy"
        set(value) = prefs.edit().putString("wallpaper", value).apply()

    var recentApps: List<String>
        get() = (prefs.getString("recent_apps", "") ?: "").split(",").filter { it.isNotBlank() }
        set(value) = prefs.edit().putString("recent_apps", value.take(5).joinToString(",")).apply()

    fun pushRecent(appId: String) {
        val next = listOf(appId) + recentApps.filter { it != appId }
        recentApps = next.take(5)
    }

    fun resetAll() {
        prefs.edit().clear().apply()
    }
}
