#ifndef ESP_OS_PROTOCOL_H
#define ESP_OS_PROTOCOL_H

#include <Arduino.h>
#include "config.h"
#include "storage.h"
#include "network.h"

class EspProtocol {
public:
  EspProtocol(EspStorage& storage, EspNetwork& network)
    : _storage(storage), _network(network) {}

  void begin();
  void tickUptime();
  void handleLine(const char* line, const char* via);
  void servicePendingRestart();
  uint32_t uptimeSeconds();

private:
  EspStorage& _storage;
  EspNetwork& _network;
  uint32_t _lastMillis = 0;
  uint64_t _uptimeMs = 0;
  uint32_t _minHeapSeen = 0xFFFFFFFFUL;
  bool _restartPending = false;
  uint32_t _restartAtMs = 0;
  char _txBuf[ESP_OS_MAX_FRAME_LEN + 1];

  void emitLine(const char* via, const char* json);
  void emitError(const char* via, uint32_t id, const char* code, const char* msg);

  static bool findStringField(const char* json, const char* key, char* out, size_t outCap);
  static bool findUintField(const char* json, const char* key, uint32_t& outVal);
  static size_t base64Encode(const uint8_t* src, size_t len, char* out, size_t outCap);
  static bool base64Decode(const char* src, uint8_t* out, size_t outCap, size_t& outLen);
};

#endif // ESP_OS_PROTOCOL_H
