# ESP OS 1.0 — Hardware Connection & Wiring Guide (Stage 1)

No soldering and no external modules are required for Version 1.0.

## Bill of Materials
- 1 × NodeMCU V3 development board (ESP8266 ESP-12E, CH340 USB-to-serial chip)
- 1 × Data-capable USB cable matching the NodeMCU port (Micro-USB or USB-C depending on board revision)
- 1 × USB OTG adapter matching the Android device (Micro-USB OTG for Galaxy J7 Pro; USB-C OTG for Galaxy A22)
- 1 × Android 9+ smartphone or tablet (tested targets: Galaxy A22, DOMO SL40 2C, Galaxy J7 Pro)

## Method A: Wired USB Serial Connection
`NodeMCU V3 USB Port  -->  Data USB Cable  -->  OTG Adapter  -->  Android Device`

1. Confirm your cable supports **data transfer** (charge-only cables will power the board LED but Android will detect no USB device).
2. Confirm your Android device supports **USB Host / OTG**.
3. Open **ESP OS 1.0** on Android, select **USB Serial**, and tap **Connect**.
4. Approve the Android USB permission dialog for **CH340 Serial (VID 0x1A86)**.
5. Default baud rate is **115200**. If unstable on long cables, switch to **57600** or **9600** in Settings.

Important: USB serial carries framed command data only. It is NOT HDMI/DisplayPort/USB video output.

## Method B: Wireless Wi-Fi SoftAP Connection
1. Power the NodeMCU V3 using any 5 V USB charger or power bank.
2. Wait ~3 seconds for `ESP_OS_8266` Wi-Fi network to appear.
3. In Android Wi-Fi settings, join **`ESP_OS_8266`** using the configured WPA2 password.
4. When Android warns *"This network has no internet access"*, choose **Stay connected**.
5. Open **ESP OS 1.0**, select **Wi-Fi**, verify IP **`192.168.4.1`** and port **`5000`**, and tap **Connect**.
6. Verify live status inside System Monitor.

## Target Device Notes
- **Samsung Galaxy A22 (Android 13)**: USB-C OTG; disable aggressive Auto-Switch to mobile data if Wi-Fi drops.
- **DOMO SL40 2C (Android 10)**: Verify OTG support on the specific tablet revision; Wi-Fi mode always works.
- **Samsung Galaxy J7 Pro (Android 9)**: Requires Micro-USB OTG adapter; uses lightweight Android 9 vector UI.
