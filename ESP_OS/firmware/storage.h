#ifndef ESP_OS_STORAGE_H
#define ESP_OS_STORAGE_H

#include <Arduino.h>
#include <LittleFS.h>
#include "config.h"

class EspStorage {
public:
  bool begin();
  bool isReady() const { return _ready; }
  bool loadConfig(RuntimeConfig& cfg);
  bool saveConfig(const RuntimeConfig& cfg);
  bool getInfo(FSInfo& info);

  static bool isPathValid(const char* path);
  static bool isPathProtected(const char* path);
  static bool isMkdirAllowed(const char* path);

  // Writes a chunk (mode 'w' truncates, 'a' appends). Returns error code or nullptr on success.
  const char* writeChunk(const char* path, char mode, const uint8_t* data, size_t len, size_t& outTotalSize);
  const char* readChunk(const char* path, size_t offset, size_t reqLen, uint8_t* outBuf, size_t& outRead, bool& outEof);
  const char* removePath(const char* path);
  const char* renamePath(const char* fromPath, const char* toPath);
  const char* makeDir(const char* path);
  const char* listDirJson(const char* path, size_t offset, size_t limit, char* outItemsJson, size_t outCap, bool& outMore);

private:
  bool _ready = false;
  void seedDefaults();
};

#endif // ESP_OS_STORAGE_H
