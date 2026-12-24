# ESP OS 1.0 — System Architecture (Stage 1)

## Project Scope & Honest Boundaries
ESP OS 1.0 is a two-component embedded desktop system:
1. **Component A — ESP OS Core Firmware** (Arduino C++, NodeMCU V3 ESP8266 CH340, ESP8266 Arduino Core 3.1.2)
2. **Component B — ESP OS Android Desktop** (Native Kotlin Android APK, minSdk 28 / Android 9+, zero WebView, zero browser, zero Play Services)

The ESP8266 does NOT have native USB video output and does NOT run Android apps.
- **Android** performs 100% of graphical rendering, window management, touch/keyboard input, and offline applications.
- **ESP8266** performs embedded controller operations: USB serial / Wi-Fi TCP command processing, hardware diagnostics, SoftAP management, and LittleFS file storage.

## Transport Architecture
Both transports carry the exact same framed protocol (ESP OS Protocol v1.0):
- **USB Serial**: NodeMCU CH340 <-> USB data cable <-> OTG adapter <-> Android USB Host (`mik3y/usb-serial-for-android`). Default 115200 bps (8N1), fallback 57600 / 38400 / 9600 bps.
- **Wi-Fi SoftAP TCP**: ESP8266 hosts WPA2-PSK access point `ESP_OS_8266` at `192.168.4.1` with raw TCP `WiFiServer` on port `5000`. Android binds sockets explicitly to the non-internet Wi-Fi `Network` via `network.bindSocket(socket)`.

## Single-Transport Concurrency Lock
`ConnectionManager` maintains a single active transport state:
`DISCONNECTED | USB_CONNECTING | USB_CONNECTED | WIFI_CONNECTING | WIFI_CONNECTED`

- Never sends duplicate commands across USB and Wi-Fi simultaneously.
- Blocks switching transports while a chunked LittleFS file transfer is in progress.
- All I/O executes on `Dispatchers.IO` — never on the Android main UI thread.

## Android Package Layout
```
com.espos.app            MainActivity, BootActivity, EspOsApplication
com.espos.core           Result types, Event bus, Dispatcher helpers
com.espos.communication  ConnectionManager, Transport interface, Protocol v1.0
com.espos.usb            UsbTransport (CH340/CH341A, API 31-33 PendingIntent)
com.espos.wifi           WifiTransport (TCP socket, NetworkCallback binding)
com.espos.storage        AndroidLocalStore (app-private), EspStorageClient
com.espos.settings       SettingsManager (SharedPreferences, safe defaults)
com.espos.desktop        DesktopActivity, Taskbar, Launcher, WindowManager
com.espos.apps           Calculator, Clock, Calendar, Notepad, FileManager,
                         Terminal, SystemMonitor, NetworkManager, Settings
```

## ESP8266 Memory & Flash Layout
- Target: NodeMCU V3 (ESP-12E), 32-bit Tensilica L106 @ 80 MHz, 4 MB Flash, ~80 KB user RAM.
- Expected free heap with SoftAP + LittleFS active: ~35–48 KB.
- Safety floor: reject non-essential requests with `E_LOW_MEMORY` if free heap < 8192 bytes.
- LittleFS partition: `4MB (FS:1MB OTA:~1019KB)` or `4MB (FS:2MB OTA:~1019KB)`.
- Directory structure (auto-created on boot if missing):
  - `/system/config.json`
  - `/system/version.txt`
  - `/data/notes/`
  - `/data/files/`
  - `/logs/`

## ESP OS Interface Design System
- Palette: Navy canvas `#060E1A`, Surface `#0B1626`, Raised `#102035`, Cyan accent `#22D3EE`, Secondary blue `#38BDF8`.
- Assets: VectorDrawables only (small APK, crisp scaling across J7 Pro, DOMO SL40 2C, and Galaxy A22).
- Windowing: Full-screen panes by default on phones; lightweight floating/resizable panes on tablets.
- No heavy blur effects or GPU-intensive shaders.

## Security Model
- WPA2-PSK protected SoftAP (no open AP by default; password configurable in `config.json`).
- Command whitelist only — no arbitrary code execution or shell pass-through.
- Normalized LittleFS paths restricted to `/system`, `/data`, `/logs` (max 63 chars, no `..`).
- Hard 512-byte frame ceiling prevents heap exhaustion and oversized-packet attacks.
- Protected file `/system/version.txt` cannot be overwritten or deleted remotely.
