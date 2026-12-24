#ifndef ESP_OS_NETWORK_H
#define ESP_OS_NETWORK_H

#include <Arduino.h>
#include <ESP8266WiFi.h>
#include "config.h"

class EspNetwork {
public:
  EspNetwork() : _server(ESP_OS_TCP_PORT) {}
  void begin(const RuntimeConfig& cfg);
  void poll(char* rxBuf, size_t rxCap, void (*onFrame)(const char* line, const char* via));
  bool sendLine(const char* line);
  bool hasClient();
  uint8_t stationCount() const { return WiFi.softAPgetStationNum(); }
  uint8_t channel() const { return _channel; }
  uint16_t port() const { return _port; }
  const char* ssid() const { return _ssid; }
  IPAddress localIp() const { return WiFi.softAPIP(); }
  void flushClient();
  void disconnectClient();

private:
  WiFiServer _server;
  WiFiClient _client;
  char _ssid[33] = ESP_OS_AP_SSID;
  uint8_t _channel = ESP_OS_AP_CHANNEL;
  uint16_t _port = ESP_OS_TCP_PORT;
  size_t _rxLen = 0;
  bool _dropping = false;
  uint32_t _lastRxMs = 0;
  uint32_t _lastActivityMs = 0;
};

#endif // ESP_OS_NETWORK_H
