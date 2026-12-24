// ESP OS 1.0 Core Firmware — NodeMCU V3 ESP8266 (CH340)
// Board: NodeMCU 1.0 (ESP-12E Module)
// Core:  ESP8266 Arduino Core 3.1.2
// Flash: 4MB (FS:1MB OTA:~1019KB) or 4MB (FS:2MB OTA:~1019KB)

#include "config.h"
#include "storage.h"
#include "network.h"
#include "protocol.h"

static EspStorage gStorage;
static EspNetwork gNetwork;
static EspProtocol gProtocol(gStorage, gNetwork);
static RuntimeConfig gConfig;

static char gSerialRxBuf[ESP_OS_MAX_FRAME_LEN + 1];
static char gTcpRxBuf[ESP_OS_MAX_FRAME_LEN + 1];
static size_t gSerialRxLen = 0;
static bool gSerialDropping = false;
static uint32_t gSerialLastMs = 0;

static void dispatchFrame(const char* line, const char* via) {
  gProtocol.handleLine(line, via);
}

static void pollSerial() {
  if ((gSerialRxLen > 0 || gSerialDropping) && (millis() - gSerialLastMs > ESP_OS_SERIAL_TIMEOUT)) {
    gSerialRxLen = 0;
    gSerialDropping = false;
  }

  while (Serial.available() > 0) {
    int raw = Serial.read();
    if (raw < 0) break;
    char ch = (char)raw;
    gSerialLastMs = millis();

    if (ch == '\r') continue;
    if (ch == '\n') {
      if (gSerialDropping) {
        gSerialDropping = false;
        gSerialRxLen = 0;
        Serial.println("{\"t\":\"res\",\"id\":0,\"ok\":false,\"e\":{\"code\":\"E_FRAME_TOO_LARGE\",\"msg\":\"Exceeded 512 bytes\"}}");
      } else if (gSerialRxLen > 0) {
        gSerialRxBuf[gSerialRxLen] = '\0';
        gSerialRxLen = 0;
        dispatchFrame(gSerialRxBuf, "usb");
      }
      continue;
    }

    if (gSerialDropping) continue;
    if (gSerialRxLen + 1 < sizeof(gSerialRxBuf)) {
      gSerialRxBuf[gSerialRxLen++] = ch;
    } else {
      gSerialDropping = true;
      gSerialRxLen = 0;
    }
  }
}

void setup() {
  Serial.begin(ESP_OS_SERIAL_BAUD);
  delay(80);

  bool fsOk = gStorage.begin();
  gStorage.loadConfig(gConfig);

  if (gConfig.serialBaud != ESP_OS_SERIAL_BAUD) {
    Serial.flush();
    Serial.begin(gConfig.serialBaud);
    delay(40);
  }

  gNetwork.begin(gConfig);
  gProtocol.begin();

  Serial.print("{\"t\":\"evt\",\"ev\":\"BOOT\",\"d\":{\"fw\":\"");
  Serial.print(ESP_OS_FW_VERSION);
  Serial.print("\",\"fs\":");
  Serial.print(fsOk ? "true" : "false");
  Serial.println("}}");
}

void loop() {
  gProtocol.tickUptime();
  pollSerial();
  gNetwork.poll(gTcpRxBuf, sizeof(gTcpRxBuf), dispatchFrame);
  gProtocol.servicePendingRestart();
  yield();
}
