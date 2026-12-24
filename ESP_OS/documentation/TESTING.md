# ESP OS 1.0 — Testing & Verification Checklist (Stage 12)

Use this honest verification matrix as you compile, install, and test on real hardware.
Nothing is marked Passed until physically verified.

| Area | Check | Galaxy A22 (Android 13) | DOMO SL40 2C (Android 10) | Galaxy J7 Pro (Android 9) |
| --- | --- | --- | --- | --- |
| Build | Firmware compiles (Core 3.1.2) | Not yet verified | Not yet verified | Not yet verified |
| Build | APK compiles (Android Studio) | Not yet verified | Not yet verified | Not yet verified |
| Install | APK installs cleanly offline | Not yet verified | Not yet verified | Not yet verified |
| USB | CH340 detected via OTG + data cable | Not yet verified | Not yet verified | Not yet verified |
| USB | USB permission dialog (FLAG_MUTABLE) | Not yet verified | Not yet verified | Not yet verified |
| USB | Disconnect warning & reconnect | Not yet verified | Not yet verified | Not yet verified |
| Wi-Fi | Join `ESP_OS_8266` ("Stay connected") | Not yet verified | Not yet verified | Not yet verified |
| Wi-Fi | TCP socket `192.168.4.1:5000` PING | Not yet verified | Not yet verified | Not yet verified |
| Wi-Fi | Reconnect after ESP8266 RESTART | Not yet verified | Not yet verified | Not yet verified |
| Apps | Calculator offline arithmetic + history | Not yet verified | Not yet verified | Not yet verified |
| Apps | Clock 12/24h, stopwatch, timer, alarm | Not yet verified | Not yet verified | Not yet verified |
| Apps | Calendar monthly grid & reminders | Not yet verified | Not yet verified | Not yet verified |
| Apps | Notepad create/search/autosave | Not yet verified | Not yet verified | Not yet verified |
| Storage | LittleFS list, write, read, delete | Not yet verified | Not yet verified | Not yet verified |
| Storage | Android local files create/read/delete | Not yet verified | Not yet verified | Not yet verified |
| UI | Portrait & landscape rotation | Not yet verified | Not yet verified | Not yet verified |
| UI | Tablet floating windows (drag/min) | Not yet verified | Not yet verified | Not yet verified |
| System | Terminal whitelist blocks bad commands | Not yet verified | Not yet verified | Not yet verified |
| System | System Monitor shows real heap/uptime | Not yet verified | Not yet verified | Not yet verified |
