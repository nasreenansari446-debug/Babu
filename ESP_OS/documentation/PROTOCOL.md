# ESP OS 1.0 — Shared Communication Protocol Specification (v1.0)

## 1. Framing & Limits
- Transport: Identical over **USB Serial (CH340, 115200 8N1)** and **Wi-Fi TCP (192.168.4.1:5000)**.
- Encoding: UTF-8 JSON object per line, terminated by a single Line Feed `\n` (`0x0A`). CR (`\r`) is stripped on receive.
- Hard max frame size: **512 UTF-8 bytes** (including payload, excluding `\n`).
- Oversized lines are discarded up to the next `\n`, returning `E_FRAME_TOO_LARGE`.
- Boot noise rule (USB): After reset, ESP8266 ROM prints 74880-baud garbage. Android ignores non-`{` lines until the first valid frame.
- Chunked file transfers: Max **240 raw bytes** per `FS_READ`/`FS_WRITE` chunk (<= 320 Base64 chars).
- Max single ESP8266 file size: **32768 bytes** (32 KB).
- Max active TCP command client: **1**.
- Timeouts: **3000 ms** standard command, **5000 ms** file transfer, **5000 ms** keepalive PING.

## 2. Envelope Format
Short keys minimize RAM usage on ESP8266 while staying human-readable:

Request (Android -> ESP8266):
`{"t":"cmd","id":1,"c":"STATUS"}`
`{"t":"cmd","id":11,"c":"FS_READ","p":{"path":"/system/version.txt","off":0,"len":180}}`

Success Response (ESP8266 -> Android):
`{"t":"res","id":1,"ok":true,"d":{"fw":"ESP_OS_1.0","up":420,"heap":36480,"frag":8,"clients":1,"fs":true,"via":"usb"}}`

Error Response (ESP8266 -> Android):
`{"t":"res","id":11,"ok":false,"e":{"code":"E_NOT_FOUND","msg":"File not found"}}`

Event (ESP8266 -> Android, optional unsolicited):
`{"t":"evt","ev":"BOOT","d":{"fw":"ESP_OS_1.0","fs":true}}`

## 3. Command Catalog (16 Whitelisted Commands)
### PING (System)
Lightweight connectivity heartbeat returning controller uptime and active transport.
- Max Request: 64 B | Max Response: 128 B | LittleFS: No
- Request:  `{"t":"cmd","id":1,"c":"PING"}`
- Response: `{"t":"res","id":1,"ok":true,"d":{"pong":true,"up":142,"via":"wifi"}}`
- Validation: No extra parameters accepted; id must be unsigned integer >= 1
- Errors: E_BAD_JSON, E_FRAME_TOO_LARGE

### HELP (System)
Lists the whitelisted commands compiled into the current firmware build.
- Max Request: 64 B | Max Response: 384 B | LittleFS: No
- Request:  `{"t":"cmd","id":2,"c":"HELP"}`
- Response: `{"t":"res","id":2,"ok":true,"d":{"cmds":["PING","HELP","INFO","STATUS","VERSION","UPTIME","MEMORY","WIFI","STORAGE","FS_LIST","FS_READ","FS_WRITE","FS_DELETE","FS_RENAME","FS_MKDIR","RESTART"]}}`
- Validation: Read-only; safe from Terminal app
- Errors: E_BAD_JSON

### VERSION (System)
Returns firmware version, protocol version, and ESP8266 SDK version string.
- Max Request: 64 B | Max Response: 192 B | LittleFS: No
- Request:  `{"t":"cmd","id":3,"c":"VERSION"}`
- Response: `{"t":"res","id":3,"ok":true,"d":{"fw":"ESP_OS_1.0","proto":"1.0","board":"NodeMCU_V3_ESP8266","sdk":"3.1.2"}}`
- Validation: Used by Android ConnectionManager immediately after connect for compatibility check
- Errors: E_BAD_JSON

### INFO (System)
Returns static hardware identity details (chip ID, CPU MHz, flash size, reset reason).
- Max Request: 64 B | Max Response: 256 B | LittleFS: No
- Request:  `{"t":"cmd","id":4,"c":"INFO"}`
- Response: `{"t":"res","id":4,"ok":true,"d":{"chip":"0x00A1B2C3","mhz":80,"flash_kb":4096,"reset":"Power on","fs_ready":true}}`
- Validation: No flash writes; reads directly from ESP API
- Errors: E_BAD_JSON

### STATUS (System)
Compact snapshot used by the System Monitor and taskbar indicator.
- Max Request: 64 B | Max Response: 256 B | LittleFS: No
- Request:  `{"t":"cmd","id":5,"c":"STATUS"}`
- Response: `{"t":"res","id":5,"ok":true,"d":{"fw":"ESP_OS_1.0","up":420,"heap":36480,"frag":8,"clients":1,"fs":true,"via":"usb"}}`
- Validation: Avoid polling faster than once per 2 seconds to keep Wi-Fi and UART smooth
- Errors: E_BAD_JSON, E_LOW_MEMORY

### UPTIME (System)
Reports seconds elapsed since last boot using millis() rollover tracking.
- Max Request: 64 B | Max Response: 128 B | LittleFS: No
- Request:  `{"t":"cmd","id":6,"c":"UPTIME"}`
- Response: `{"t":"res","id":6,"ok":true,"d":{"up":420}}`
- Validation: Tracks 32-bit millis() wraparound internally so uptime stays accurate past 49 days
- Errors: E_BAD_JSON

### MEMORY (System)
Reports real-time ESP8266 heap telemetry for memory diagnostics.
- Max Request: 64 B | Max Response: 192 B | LittleFS: No
- Request:  `{"t":"cmd","id":7,"c":"MEMORY"}`
- Response: `{"t":"res","id":7,"ok":true,"d":{"heap":36480,"max_blk":33280,"frag":8,"min_heap":28120}}`
- Validation: Reads ESP.getFreeHeap(), getMaxFreeBlockSize(), getHeapFragmentation()
- Errors: E_BAD_JSON

### WIFI (Network)
Returns SoftAP SSID, local IP, TCP port, channel, connected stations, and link RSSI when available.
- Max Request: 64 B | Max Response: 256 B | LittleFS: No
- Request:  `{"t":"cmd","id":8,"c":"WIFI"}`
- Response: `{"t":"res","id":8,"ok":true,"d":{"mode":"AP","ssid":"ESP_OS_8266","ip":"192.168.4.1","port":5000,"ch":6,"sta":1,"tcp":1}}`
- Validation: Never returns the plaintext Wi-Fi password over the wire
- Errors: E_BAD_JSON

### STORAGE (Storage)
Reports LittleFS partition capacity, used bytes, free bytes, and max file limit.
- Max Request: 64 B | Max Response: 192 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":9,"c":"STORAGE"}`
- Response: `{"t":"res","id":9,"ok":true,"d":{"fs":"LittleFS","ready":true,"total":1024000,"used":16384,"free":1007616,"max_file":32768}}`
- Validation: Uses FSInfo struct directly; no recursive walk
- Errors: E_FS_UNAVAILABLE

### FS_LIST (Storage)
Lists directory entries in pages of up to 6 entries so each frame stays under 512 bytes.
- Max Request: 128 B | Max Response: 480 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":10,"c":"FS_LIST","p":{"path":"/data/notes","off":0,"lim":5}}`
- Response: `{"t":"res","id":10,"ok":true,"d":{"path":"/data/notes","off":0,"more":false,"items":[{"n":"welcome.txt","s":42,"d":false}]}}`
- Validation: path must start with /system, /data, or /logs; lim clamped to 1..6; Rejects ".." segments
- Errors: E_PATH_DENIED, E_NOT_FOUND, E_FS_UNAVAILABLE, E_INVALID_PARAM

### FS_READ (Storage)
Reads one chunk of a LittleFS file (up to 240 raw bytes, Base64-encoded inside JSON).
- Max Request: 160 B | Max Response: 480 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":11,"c":"FS_READ","p":{"path":"/system/version.txt","off":0,"len":180}}`
- Response: `{"t":"res","id":11,"ok":true,"d":{"off":0,"size":10,"eof":true,"b64":"RVNQX09TXzEuMA=="}}`
- Validation: len clamped to 1..240 bytes so Base64 (<= 320 chars) + envelope stays < 512 B; Rejects directory paths
- Errors: E_PATH_DENIED, E_NOT_FOUND, E_FS_UNAVAILABLE, E_IO, E_INVALID_PARAM

### FS_WRITE (Storage)
Writes one chunk (up to 240 raw bytes, Base64) to a file; mode "w" truncates, "a" appends.
- Max Request: 496 B | Max Response: 160 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":12,"c":"FS_WRITE","p":{"path":"/data/notes/log.txt","m":"w","b64":"SGVsbG8gRVNQIE9T"}}`
- Response: `{"t":"res","id":12,"ok":true,"d":{"path":"/data/notes/log.txt","wrote":12,"size":12}}`
- Validation: Base64 payload max 320 chars (240 raw bytes); Rejects writes that push file size past 32768 bytes; Blocks overwriting /system/version.txt; m must be "w" or "a"
- Errors: E_FRAME_TOO_LARGE, E_PATH_DENIED, E_STORAGE_FULL, E_FS_UNAVAILABLE, E_IO, E_INVALID_PARAM

### FS_DELETE (Storage)
Deletes a file or empty directory inside permitted roots.
- Max Request: 128 B | Max Response: 128 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":13,"c":"FS_DELETE","p":{"path":"/data/notes/old.txt"}}`
- Response: `{"t":"res","id":13,"ok":true,"d":{"deleted":true}}`
- Validation: Protected paths (/system, /system/version.txt, /data, /logs) cannot be deleted
- Errors: E_PATH_DENIED, E_NOT_FOUND, E_FS_UNAVAILABLE, E_IO

### FS_RENAME (Storage)
Renames or moves a file within permitted LittleFS roots.
- Max Request: 192 B | Max Response: 128 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":14,"c":"FS_RENAME","p":{"from":"/data/notes/a.txt","to":"/data/notes/b.txt"}}`
- Response: `{"t":"res","id":14,"ok":true,"d":{"renamed":true}}`
- Validation: Both from and to must pass root and traversal validation; Protected /system files blocked
- Errors: E_PATH_DENIED, E_NOT_FOUND, E_FS_UNAVAILABLE, E_IO

### FS_MKDIR (Storage)
Creates a subdirectory inside /data or /logs.
- Max Request: 128 B | Max Response: 128 B | LittleFS: Yes
- Request:  `{"t":"cmd","id":15,"c":"FS_MKDIR","p":{"path":"/data/files/proj1"}}`
- Response: `{"t":"res","id":15,"ok":true,"d":{"created":true}}`
- Validation: Max path length 63 chars; Only allowed under /data or /logs
- Errors: E_PATH_DENIED, E_FS_UNAVAILABLE, E_STORAGE_FULL, E_IO

### RESTART (Control)
Acknowledges reboot request, flushes UART/TCP TX buffer, and triggers safe ESP.restart() after 250 ms.
- Max Request: 64 B | Max Response: 128 B | LittleFS: No
- Request:  `{"t":"cmd","id":16,"c":"RESTART"}`
- Response: `{"t":"res","id":16,"ok":true,"d":{"restarting":true,"delay_ms":250}}`
- Validation: Never calls ESP.restart() before flushing the acknowledgement frame; Android marks session disconnected immediately after
- Errors: E_BUSY

## 4. Error Codes
- `E_FRAME_TOO_LARGE`: Incoming line exceeded 512 UTF-8 bytes. Recovery: Wait for next LF delimiter and send a smaller chunk/frame.
- `E_BAD_JSON`: Malformed JSON or missing required fields (t, id, c). Recovery: Validate frame syntax and UTF-8 encoding before sending.
- `E_UNKNOWN_CMD`: Command not in the v1.0 whitelist. Recovery: Query HELP to inspect supported commands.
- `E_INVALID_PARAM`: Parameter missing, wrong type, or out of allowed bounds. Recovery: Check integer ranges, Base64 chunk size (<= 240 B raw), and fields.
- `E_PATH_DENIED`: Path escaped allowed roots, used "..", or exceeded 63 chars. Recovery: Use normalized paths under /system, /data, or /logs.
- `E_FS_UNAVAILABLE`: LittleFS failed to mount at boot or is offline. Recovery: Verify 4 MB flash partition includes an FS region.
- `E_NOT_FOUND`: Target file or directory does not exist. Recovery: Run FS_LIST on the parent directory first.
- `E_STORAGE_FULL`: Insufficient LittleFS free bytes or file exceeds 32 KB limit. Recovery: Delete unused files in /data or /logs.
- `E_IO`: Low-level LittleFS open/read/write/rename failure. Recovery: Retry once; inspect STORAGE info and restart if persistent.
- `E_BUSY`: Another transport or client already holds the session lock. Recovery: Disconnect the second client or wait for file transfer end.
- `E_LOW_MEMORY`: ESP8266 free heap dropped below 8192 bytes safety floor. Recovery: Abort transfer, close extra sockets, or issue RESTART.

## 5. Multi-Packet & Fragmentation Handling
- ESP8266 reads bytes incrementally into a fixed `char rxBuf[513]` buffer in `loop()` without `readStringUntil()` blocking.
- Multiple back-to-back lines in one TCP segment are dispatched sequentially on each `\n`.
- Partial lines across TCP packets wait cleanly until `\n` arrives or the 1500 ms partial-line timer resets the buffer.
