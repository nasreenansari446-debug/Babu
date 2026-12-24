#ifndef ESP_OS_CONFIG_H
#define ESP_OS_CONFIG_H

#include <Arduino.h>

// Firmware & protocol identity
#define ESP_OS_FW_VERSION     "ESP_OS_1.0"
#define ESP_OS_PROTO_VERSION  "1.0"
#define ESP_OS_BOARD_NAME     "NodeMCU_V3_ESP8266"
#define ESP_OS_SDK_LABEL      "3.1.2"

// USB Serial (CH340) defaults
#define ESP_OS_SERIAL_BAUD    115200
#define ESP_OS_SERIAL_TIMEOUT 1500UL

// Wi-Fi SoftAP defaults (change password before field use)
#define ESP_OS_AP_SSID        "ESP_OS_8266"
#define ESP_OS_AP_PASSWORD    "espos12345"
#define ESP_OS_AP_CHANNEL     6
#define ESP_OS_AP_MAX_STA     2
#define ESP_OS_TCP_PORT       5000
#define ESP_OS_TCP_IDLE_MS    15000UL

// Protocol buffer & memory safety limits
#define ESP_OS_MAX_FRAME_LEN  512
#define ESP_OS_MAX_PATH_LEN   63
#define ESP_OS_MAX_FILE_SIZE  32768UL
#define ESP_OS_MAX_CHUNK_RAW  240
#define ESP_OS_MIN_FREE_HEAP  8192UL

// Default LittleFS directories
#define ESP_OS_DIR_SYSTEM     "/system"
#define ESP_OS_DIR_DATA       "/data"
#define ESP_OS_DIR_NOTES      "/data/notes"
#define ESP_OS_DIR_FILES      "/data/files"
#define ESP_OS_DIR_LOGS       "/logs"
#define ESP_OS_FILE_VERSION   "/system/version.txt"
#define ESP_OS_FILE_CONFIG    "/system/config.json"

struct RuntimeConfig {
  char apSsid[33];
  char apPassword[65];
  uint8_t apChannel;
  uint16_t tcpPort;
  uint32_t serialBaud;
};

#endif // ESP_OS_CONFIG_H
