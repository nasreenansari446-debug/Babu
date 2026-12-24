package com.espos.core

enum class TransportMode {
    DISCONNECTED,
    USB,
    WIFI
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class ConnectionSnapshot(
    val mode: TransportMode = TransportMode.DISCONNECTED,
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val detail: String = "Not connected",
    val lastSuccessMs: Long = 0L,
    val transferLocked: Boolean = false
)

sealed class EspResult<out T> {
    data class Ok<T>(val value: T) : EspResult<T>()
    data class Err(val code: String, val message: String) : EspResult<Nothing>()
}

enum class AppCategory(val label: String) {
    SYSTEM("System"),
    UTILITIES("Utilities"),
    PRODUCTIVITY("Productivity"),
    NETWORK("Network"),
    INFORMATION("Information")
}

enum class EspAppId(
    val title: String,
    val description: String,
    val category: AppCategory,
    val pinned: Boolean,
    val needsEsp: Boolean
) {
    CALCULATOR("Calculator", "Offline arithmetic with history", AppCategory.UTILITIES, true, false),
    CLOCK("Clock", "12/24h time, stopwatch, timer, alarms", AppCategory.UTILITIES, true, false),
    CALENDAR("Calendar", "Monthly view and local reminders", AppCategory.PRODUCTIVITY, false, false),
    NOTEPAD("Notepad", "Offline notes with autosave and search", AppCategory.PRODUCTIVITY, true, false),
    FILE_MANAGER("File Manager", "ESP8266 LittleFS and local app files", AppCategory.SYSTEM, true, true),
    TERMINAL("Terminal", "Validated ESP OS command console", AppCategory.SYSTEM, false, true),
    SYSTEM_MONITOR("System Monitor", "Live ESP8266 heap, uptime, and storage", AppCategory.INFORMATION, true, true),
    NETWORK_MANAGER("Network", "USB OTG and Wi-Fi SoftAP link control", AppCategory.NETWORK, true, true),
    SETTINGS("Settings", "Theme, baud rate, Wi-Fi IP, and reset", AppCategory.SYSTEM, false, false)
}

data class EspFileEntry(
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

data class NoteRecord(
    val id: String,
    var title: String,
    var body: String,
    var updatedAtMs: Long
)

data class CalendarReminder(
    val id: String,
    val dateKey: String,
    val title: String
)
