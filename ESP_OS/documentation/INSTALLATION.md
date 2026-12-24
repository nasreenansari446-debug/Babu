# ESP OS 1.0 — Installation & Build Guide (Stages 2, 11)

## Part A: Flashing ESP8266 Firmware (NodeMCU V3 CH340)

### Option 1 — Arduino IDE 1.8.x / 2.x (Recommended)
1. Open **File → Preferences** and add this Boards Manager URL:
   `https://arduino.esp8266.com/stable/package_esp8266com_index.json`
2. Open **Tools → Board → Boards Manager**, install **esp8266** version **3.1.2**.
3. Open `ESP_OS/firmware/ESP_OS.ino` (all `.h` and `.cpp` files must remain in the same folder).
4. Set board options:
   - Board: **NodeMCU 1.0 (ESP-12E Module)**
   - Flash Size: **4MB (FS:1MB OTA:~1019KB)** or **4MB (FS:2MB OTA:~1019KB)**
   - CPU Frequency: **80 MHz**
   - Upload Speed: **115200** (or 921600 if cable is reliable)
5. Connect NodeMCU V3 via a **data-capable** USB cable (install CH340 driver on Windows/macOS if needed).
6. Click **Upload**. Open Serial Monitor at **115200 baud** (Newline `\n`) and confirm the JSON `BOOT` event appears.

### Option 2 — ArduinoDroid (On Android via USB OTG)
1. ArduinoDroid does NOT support LittleFS Data Uploader plugins and can struggle with multi-file C++ tabs.
2. Open the self-contained single sketch:
   `ESP_OS/firmware/single_sketch/ESP_OS_Single/ESP_OS_Single.ino`
3. Install/select ESP8266 board support and choose **NodeMCU 1.0 (ESP-12E Module)** with a 4M flash partition that includes filesystem space.
4. Connect NodeMCU V3 using a **data USB cable + OTG adapter**, grant USB permission, compile, and upload.
5. On first boot, firmware automatically creates `/system`, `/data/notes`, `/data/files`, `/logs`, `/system/version.txt`, `/system/config.json`, and `/data/notes/welcome.txt`.

---

## Part B: Building the Native Android APK

### Standard Route — Android Studio (Recommended & Verified)
1. Open the folder `ESP_OS/android/` in **Android Studio** (JDK 17 bundled).
2. Ensure internet access is available ONLY during initial Gradle sync to fetch:
   - `androidx.core:core-ktx:1.13.1`
   - `androidx.appcompat:appcompat:1.7.0`
   - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1`
   - `com.github.mik3y:usb-serial-for-android:3.8.0` (via JitPack)
3. Once synced, click **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Copy `app/build/outputs/apk/debug/app-debug.apk` to your Android device (Android 9 / API 28 or newer).
5. Enable "Install unknown apps" for your file manager and install the APK.
6. After installation, **ESP OS 1.0 runs 100% offline** with zero Play Services and zero WebView.

### Option 2 — Build a Real APK From Your Phone (Free, via GitHub Actions)
No PC required. The ZIP already includes `.github/workflows/build-apk.yml`:
1. Create a free GitHub repository and upload the unzipped repository contents (`.github/` and `ESP_OS/`).
2. Open the repository's **Actions** tab and run **Build ESP OS 1.0 Debug APK**.
3. Wait 2–4 minutes for JDK 17, Gradle 8.7, and the Android SDK to compile `app-debug.apk`.
4. Download the **ESP_OS_1.0-debug-apk** artifact, unzip it, and install `app-debug.apk` on your Android 9+ device.

On-device Android IDE apps generally cannot reliably resolve JitPack + Kotlin 1.9 + AGP 8.4 within phone RAM limits, so Android Studio or GitHub Actions is the reliable route.
