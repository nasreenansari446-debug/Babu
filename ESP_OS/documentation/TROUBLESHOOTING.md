# ESP OS 1.0 — Troubleshooting Guide (Stage 12)

## 1. USB Serial Not Detected
- **Cause:** Charge-only USB cable, missing OTG adapter, or Android device without USB Host hardware.
- **Fix:** Swap to a known data-sync USB cable. Check OTG support in Android settings. If the phone lacks USB Host mode, use **Wi-Fi mode** instead (Manifest sets `usb.host required="false"`).

## 2. USB Permission Denied or SecurityException on Android 13
- **Cause:** Older forks or implicit mutable `PendingIntent` fail on API 33 (Galaxy A22).
- **Fix:** Ensure `UsbTransport.kt` retains `PendingIntent.FLAG_MUTABLE` and `permIntent.setPackage(context.packageName)`. Unplug and replug the OTG cable, then approve the dialog.

## 3. Wi-Fi Connected to `ESP_OS_8266` But TCP Times Out
- **Cause:** Android 13 / Samsung Smart Network Switch sees "No internet" and redirects sockets to mobile data.
- **Fix:** When Android prompts *"This network has no internet access"*, tap **Stay connected**. Temporarily turn off Mobile Data or Samsung Auto-Switch to mobile data if it continues dropping. Confirm IP `192.168.4.1` and port `5000`.

## 4. `E_FS_UNAVAILABLE` on File Commands
- **Cause:** NodeMCU flash partition was compiled with `FS:none` or flash metadata is corrupted.
- **Fix:** Re-upload firmware with **4MB (FS:1MB OTA:~1019KB)** or **4MB (FS:2MB OTA:~1019KB)** selected.

## 5. `E_FRAME_TOO_LARGE` or Corrupted Responses
- **Cause:** Single JSON frame exceeded 512 bytes or noisy USB cable at 115200 baud.
- **Fix:** Keep file writes chunked (handled automatically at <= 240 raw bytes). Lower USB baud rate to **57600** or **9600** in both Settings and `/system/config.json`.

## 6. `E_BUSY` on Wi-Fi Connect
- **Cause:** Another device or a previous half-open TCP socket still holds the single ESP8266 command slot.
- **Fix:** Wait 15 seconds for the firmware idle timeout cleanup, or reboot the NodeMCU.

## 7. `E_LOW_MEMORY` Warning
- **Cause:** ESP8266 free heap dipped below 8192 bytes.
- **Fix:** Close extra apps/transfers, run `MEMORY` in Terminal to check fragmentation, and issue `RESTART` if needed.
