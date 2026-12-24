# ESP OS 1.0 — Verified Compatibility Matrix (Stage 1)

Every proposed hardware component, firmware library, Android API, and build toolchain was checked before Stage 2 implementation.

## NodeMCU V3 (ESP-12E, CH340) [Verified]
- Category: Hardware
- Spec / Version: 32-bit Tensilica L106 · 4 MB Flash · ~80 KB RAM
- Verification Note: Supports ESP8266 Arduino Core 3.1.2, LittleFS, 802.11 b/g/n SoftAP, and USB-UART bridge via CH340.
- Engineering Mitigation: No native USB video output; Android renders 100% of graphics while ESP8266 handles embedded commands.

## Qinheng CH340 / CH341A USB-Serial [Verified]
- Category: Hardware
- Spec / Version: VID 0x1A86 (6790) · PID 0x7523 (29987) / 0x5523 (21795)
- Verification Note: Supported without root by mik3y/usb-serial-for-android Ch34xSerialDriver. Default 115200 baud.
- Engineering Mitigation: Requires a data-capable USB cable and OTG adapter; ROM prints boot noise at 74880 baud on reset.

## ESP8266 Arduino Core [Verified]
- Category: Firmware
- Spec / Version: 3.1.2 (Stable)
- Verification Note: Current stable release via package_esp8266com_index.json. Select board "NodeMCU 1.0 (ESP-12E Module)".
- Engineering Mitigation: Explicitly avoid ESP32 headers (WiFi.h, Preferences.h, SPIFFS.h/ESP32) — use ESP8266WiFi.h and LittleFS.h.

## LittleFS Filesystem [Caveat]
- Category: Firmware
- Spec / Version: Bundled with Core 3.1.2 · 1 MB or 2 MB flash partition
- Verification Note: Power-loss-safe directory storage replacing deprecated SPIFFS. Requires matching 4 MB flash partition selection.
- Engineering Mitigation: If flash size is set to "FS:none", LittleFS.begin() fails. Firmware handles mount failure gracefully.

## ESP8266WiFi + WiFiServer TCP [Verified]
- Category: Firmware
- Spec / Version: Bundled with Core 3.1.2 · Port 5000
- Verification Note: Hosts WPA2 SoftAP (ESP_OS_8266 at 192.168.4.1) and raw TCP server with WiFiClient.setNoDelay(true).
- Engineering Mitigation: Limit to 1 active command client (optional 2nd slot rejected with E_BUSY) to preserve heap RAM.

## Bounded Custom JSON Frame Parser [Verified]
- Category: Firmware
- Spec / Version: Zero external dependency · Static 512 B RX/TX buffers
- Verification Note: Zero heap fragmentation risk and zero third-party library install required in ArduinoDroid or Arduino IDE.
- Engineering Mitigation: Strictly scoped to flat v1.0 command frames (<= 512 bytes) with deterministic key/value extraction.

## mik3y/usb-serial-for-android [Caveat]
- Category: Library
- Spec / Version: v3.8.0 – v3.10.0 (JitPack) · lib minSdk 17
- Verification Note: Native CH340/CH341A support with no root or Play Services. Works cleanly on Android 9, 10, and 13.
- Engineering Mitigation: Android 12+ requires PendingIntent.FLAG_MUTABLE; Android 13+ requires intent.setPackage(packageName).

## Samsung Galaxy A22 (Android 13) [Caveat]
- Category: Android
- Spec / Version: API 33 · One UI · arm64
- Verification Note: Primary modern target. Supports USB Host/OTG, Wi-Fi TCP, mutable explicit PendingIntent, and NEARBY_WIFI_DEVICES.
- Engineering Mitigation: One UI Smart Network Switch drops no-internet APs; use network.bindSocket() and tap "Stay connected".

## DOMO SL40 2C (Android 10) [Caveat]
- Category: Android
- Spec / Version: API 29 · Tablet / entry hardware
- Verification Note: Supports API 29 native views and Wi-Fi TCP. Verify hardware OTG availability per unit before promising USB mode.
- Engineering Mitigation: Set android.hardware.usb.host required="false" in manifest; keep lightweight layouts with no heavy blur.

## Samsung Galaxy J7 Pro (Android 9) [Verified]
- Category: Android
- Spec / Version: API 28 · Minimum SDK target
- Verification Note: Baseline minSdk=28 target. Supports USB Host/OTG (Micro-USB OTG adapter needed) and direct Wi-Fi TCP sockets.
- Engineering Mitigation: Avoid API 29+ calls without SDK_INT guards; stick to VectorDrawables and lean RecyclerView/View layouts.

## Android Studio (Recommended APK Build) [Verified]
- Category: Toolchain
- Spec / Version: Gradle · Kotlin · compileSdk 34 / minSdk 28
- Verification Note: Full support for Kotlin, JitPack usb-serial-for-android resolution, XML resources, and signed/debug APK output.
- Engineering Mitigation: Requires a PC/macOS/Linux host (or remote CI runner) to compile Gradle + Android SDK cleanly.

## ArduinoDroid (On-Device Firmware Flash) [Caveat]
- Category: Toolchain
- Spec / Version: Android IDE · ESP8266 board package
- Verification Note: Can compile and upload ESP8266 sketches over OTG on supported phones, but lacks desktop LittleFS uploader plugins.
- Engineering Mitigation: Stage 2 provides both modular multi-file firmware AND a single-sketch .ino file; initial FS seeded in setup().

## WebView / Browser OS / ESP32 Libs [Unsupported]
- Category: Android
- Spec / Version: Excluded by architecture rules
- Verification Note: Explicitly prohibited: WebView desktop UI, HTTP webpage desktop, PWA runtime, Google Play Services, and ESP32 libraries.
- Engineering Mitigation: Native Kotlin Android UI + raw TCP/USB framed protocol + ESP8266-only firmware only.

## Critical Android 12/13 API Details
1. **USB Host Permission PendingIntent**:
   - API 31+ (Android 12/13): MUST use `PendingIntent.FLAG_MUTABLE`.
   - API 33+ (Android 13): Mutable intents MUST be explicit (`intent.setPackage(context.packageName)`).
   - API 28–30 (Android 9/10): Use flag `0`.
2. **Non-Internet Wi-Fi AP Routing (Samsung Galaxy A22, Android 13)**:
   - Use `ConnectivityManager.requestNetwork()` with `TRANSPORT_WIFI` and `removeCapability(NET_CAPABILITY_INTERNET)`.
   - Bind sockets directly with `network.bindSocket(socket)` instead of forcing the entire process globally when possible.
   - Instruct the user to tap **"Stay connected"** if Samsung Smart Network Switch displays a no-internet prompt.
3. **USB Host Feature Declaration**:
   - `<uses-feature android:name="android.hardware.usb.host" android:required="false" />`
   - Ensures devices without OTG hardware can still install ESP OS 1.0 and operate over Wi-Fi.
