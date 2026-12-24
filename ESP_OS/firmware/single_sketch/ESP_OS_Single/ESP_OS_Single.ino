// ============================================================================
// ESP OS 1.0 — Single-Sketch Firmware (ArduinoDroid Compatible)
// Target:  NodeMCU V3 (ESP8266 ESP-12E, CH340 USB-to-Serial)
// Core:    ESP8266 Arduino Core 3.1.2
// Board:   NodeMCU 1.0 (ESP-12E Module)
// Flash:   4MB (FS:1MB OTA:~1019KB) or 4MB (FS:2MB OTA:~1019KB)
// Note:    NO ESP32 libraries used. Initial LittleFS files are seeded in setup().
// ============================================================================

#include <Arduino.h>
#include <ESP8266WiFi.h>
#include <LittleFS.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>

// ---- CONFIGURATION ----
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

// ---- STORAGE ----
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

// ---- NETWORK ----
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

// ---- PROTOCOL ----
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

// ---- STORAGE IMPLEMENTATION ----
static bool startsWithRoot(const char* path, const char* root) {
  size_t rlen = strlen(root);
  return (strncmp(path, root, rlen) == 0) && (path[rlen] == '\0' || path[rlen] == '/');
}

bool EspStorage::isPathValid(const char* path) {
  if (!path || path[0] != '/') return false;
  size_t len = strlen(path);
  if (len == 0 || len > ESP_OS_MAX_PATH_LEN) return false;
  if (strstr(path, "..") != nullptr) return false;
  if (strchr(path, '\\') != nullptr) return false;
  if (strstr(path, "//") != nullptr) return false;
  if (strchr(path, '"') != nullptr) return false;
  return startsWithRoot(path, ESP_OS_DIR_SYSTEM) ||
         startsWithRoot(path, ESP_OS_DIR_DATA) ||
         startsWithRoot(path, ESP_OS_DIR_LOGS);
}

bool EspStorage::isPathProtected(const char* path) {
  if (!path) return true;
  const char* protectedList[] = {
    ESP_OS_DIR_SYSTEM,
    ESP_OS_FILE_VERSION,
    ESP_OS_DIR_DATA,
    ESP_OS_DIR_NOTES,
    ESP_OS_DIR_FILES,
    ESP_OS_DIR_LOGS
  };
  for (size_t i = 0; i < sizeof(protectedList) / sizeof(protectedList[0]); i++) {
    if (strcmp(path, protectedList[i]) == 0) return true;
  }
  return false;
}

bool EspStorage::isMkdirAllowed(const char* path) {
  if (!isPathValid(path)) return false;
  if (startsWithRoot(path, ESP_OS_DIR_SYSTEM)) return false;
  return startsWithRoot(path, ESP_OS_DIR_DATA) || startsWithRoot(path, ESP_OS_DIR_LOGS);
}

bool EspStorage::begin() {
  _ready = LittleFS.begin();
  if (!_ready) {
    return false;
  }
  seedDefaults();
  return true;
}

void EspStorage::seedDefaults() {
  if (!LittleFS.exists(ESP_OS_DIR_SYSTEM)) LittleFS.mkdir(ESP_OS_DIR_SYSTEM);
  if (!LittleFS.exists(ESP_OS_DIR_DATA))   LittleFS.mkdir(ESP_OS_DIR_DATA);
  if (!LittleFS.exists(ESP_OS_DIR_NOTES))  LittleFS.mkdir(ESP_OS_DIR_NOTES);
  if (!LittleFS.exists(ESP_OS_DIR_FILES))  LittleFS.mkdir(ESP_OS_DIR_FILES);
  if (!LittleFS.exists(ESP_OS_DIR_LOGS))   LittleFS.mkdir(ESP_OS_DIR_LOGS);

  if (!LittleFS.exists(ESP_OS_FILE_VERSION)) {
    File f = LittleFS.open(ESP_OS_FILE_VERSION, "w");
    if (f) {
      f.print(ESP_OS_FW_VERSION);
      f.close();
    }
  }

  if (!LittleFS.exists(ESP_OS_FILE_CONFIG)) {
    RuntimeConfig def;
    strncpy(def.apSsid, ESP_OS_AP_SSID, sizeof(def.apSsid) - 1);
    def.apSsid[sizeof(def.apSsid) - 1] = '\0';
    strncpy(def.apPassword, ESP_OS_AP_PASSWORD, sizeof(def.apPassword) - 1);
    def.apPassword[sizeof(def.apPassword) - 1] = '\0';
    def.apChannel = ESP_OS_AP_CHANNEL;
    def.tcpPort = ESP_OS_TCP_PORT;
    def.serialBaud = ESP_OS_SERIAL_BAUD;
    saveConfig(def);
  }

  const char* welcomePath = "/data/notes/welcome.txt";
  if (!LittleFS.exists(welcomePath)) {
    File f = LittleFS.open(welcomePath, "w");
    if (f) {
      f.print("ESP OS 1.0 LittleFS ready on NodeMCU V3.");
      f.close();
    }
  }
}

static bool extractSimpleString(const char* src, const char* key, char* out, size_t outCap) {
  char pattern[24];
  snprintf(pattern, sizeof(pattern), "\"%s\":\"", key);
  const char* pos = strstr(src, pattern);
  if (!pos) return false;
  pos += strlen(pattern);
  size_t i = 0;
  while (*pos && *pos != '"' && i + 1 < outCap) {
    out[i++] = *pos++;
  }
  out[i] = '\0';
  return i > 0;
}

static bool extractSimpleInt(const char* src, const char* key, uint32_t& outVal) {
  char pattern[24];
  snprintf(pattern, sizeof(pattern), "\"%s\":", key);
  const char* pos = strstr(src, pattern);
  if (!pos) return false;
  pos += strlen(pattern);
  while (*pos == ' ') pos++;
  if (*pos < '0' || *pos > '9') return false;
  outVal = (uint32_t)strtoul(pos, nullptr, 10);
  return true;
}

bool EspStorage::loadConfig(RuntimeConfig& cfg) {
  strncpy(cfg.apSsid, ESP_OS_AP_SSID, sizeof(cfg.apSsid) - 1);
  cfg.apSsid[sizeof(cfg.apSsid) - 1] = '\0';
  strncpy(cfg.apPassword, ESP_OS_AP_PASSWORD, sizeof(cfg.apPassword) - 1);
  cfg.apPassword[sizeof(cfg.apPassword) - 1] = '\0';
  cfg.apChannel = ESP_OS_AP_CHANNEL;
  cfg.tcpPort = ESP_OS_TCP_PORT;
  cfg.serialBaud = ESP_OS_SERIAL_BAUD;

  if (!_ready || !LittleFS.exists(ESP_OS_FILE_CONFIG)) return false;
  File f = LittleFS.open(ESP_OS_FILE_CONFIG, "r");
  if (!f) return false;

  char buf[256];
  size_t n = f.readBytes(buf, sizeof(buf) - 1);
  buf[n] = '\0';
  f.close();

  char tmp[65];
  if (extractSimpleString(buf, "ssid", tmp, sizeof(cfg.apSsid))) {
    strncpy(cfg.apSsid, tmp, sizeof(cfg.apSsid) - 1);
    cfg.apSsid[sizeof(cfg.apSsid) - 1] = '\0';
  }
  if (extractSimpleString(buf, "pass", tmp, sizeof(cfg.apPassword)) && strlen(tmp) >= 8) {
    strncpy(cfg.apPassword, tmp, sizeof(cfg.apPassword) - 1);
    cfg.apPassword[sizeof(cfg.apPassword) - 1] = '\0';
  }
  uint32_t val = 0;
  if (extractSimpleInt(buf, "ch", val) && val >= 1 && val <= 13) cfg.apChannel = (uint8_t)val;
  if (extractSimpleInt(buf, "port", val) && val >= 1024 && val <= 65535) cfg.tcpPort = (uint16_t)val;
  if (extractSimpleInt(buf, "baud", val) && (val == 9600 || val == 38400 || val == 57600 || val == 115200)) {
    cfg.serialBaud = val;
  }
  return true;
}

bool EspStorage::saveConfig(const RuntimeConfig& cfg) {
  if (!_ready) return false;
  File f = LittleFS.open(ESP_OS_FILE_CONFIG, "w");
  if (!f) return false;
  char buf[220];
  snprintf(buf, sizeof(buf),
    "{\"ssid\":\"%s\",\"pass\":\"%s\",\"ch\":%u,\"port\":%u,\"baud\":%lu}",
    cfg.apSsid, cfg.apPassword, cfg.apChannel, cfg.tcpPort, (unsigned long)cfg.serialBaud);
  f.print(buf);
  f.close();
  return true;
}

bool EspStorage::getInfo(FSInfo& info) {
  if (!_ready) return false;
  return LittleFS.info(info);
}

const char* EspStorage::writeChunk(const char* path, char mode, const uint8_t* data, size_t len, size_t& outTotalSize) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isPathValid(path) || isPathProtected(path)) return "E_PATH_DENIED";
  if (mode != 'w' && mode != 'a') return "E_INVALID_PARAM";

  FSInfo info;
  if (!LittleFS.info(info)) return "E_IO";
  size_t freeBytes = (info.totalBytes > info.usedBytes) ? (info.totalBytes - info.usedBytes) : 0;

  size_t existingSize = 0;
  if (mode == 'a' && LittleFS.exists(path)) {
    File check = LittleFS.open(path, "r");
    if (check) {
      existingSize = check.size();
      check.close();
    }
  }
  if (existingSize + len > ESP_OS_MAX_FILE_SIZE) return "E_STORAGE_FULL";
  if (len + 512 > freeBytes && mode == 'a') return "E_STORAGE_FULL";

  File f = LittleFS.open(path, mode == 'w' ? "w" : "a");
  if (!f) return "E_IO";

  size_t written = (len > 0) ? f.write(data, len) : 0;
  outTotalSize = f.size();
  f.close();

  if (written != len) return "E_IO";
  return nullptr;
}

const char* EspStorage::readChunk(const char* path, size_t offset, size_t reqLen, uint8_t* outBuf, size_t& outRead, bool& outEof) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isPathValid(path)) return "E_PATH_DENIED";
  if (!LittleFS.exists(path)) return "E_NOT_FOUND";
  if (reqLen == 0 || reqLen > ESP_OS_MAX_CHUNK_RAW) return "E_INVALID_PARAM";

  File f = LittleFS.open(path, "r");
  if (!f || f.isDirectory()) {
    if (f) f.close();
    return "E_NOT_FOUND";
  }

  size_t fileSize = f.size();
  if (offset >= fileSize) {
    outRead = 0;
    outEof = true;
    f.close();
    return nullptr;
  }

  f.seek(offset, SeekSet);
  outRead = f.read(outBuf, reqLen);
  outEof = (offset + outRead) >= fileSize;
  f.close();
  return nullptr;
}

const char* EspStorage::removePath(const char* path) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isPathValid(path) || isPathProtected(path)) return "E_PATH_DENIED";
  if (!LittleFS.exists(path)) return "E_NOT_FOUND";

  File f = LittleFS.open(path, "r");
  bool isDir = f && f.isDirectory();
  if (f) f.close();

  bool ok = isDir ? LittleFS.rmdir(path) : LittleFS.remove(path);
  return ok ? nullptr : "E_IO";
}

const char* EspStorage::renamePath(const char* fromPath, const char* toPath) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isPathValid(fromPath) || !isPathValid(toPath)) return "E_PATH_DENIED";
  if (isPathProtected(fromPath) || isPathProtected(toPath)) return "E_PATH_DENIED";
  if (!LittleFS.exists(fromPath)) return "E_NOT_FOUND";
  return LittleFS.rename(fromPath, toPath) ? nullptr : "E_IO";
}

const char* EspStorage::makeDir(const char* path) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isMkdirAllowed(path)) return "E_PATH_DENIED";
  if (LittleFS.exists(path)) return nullptr;
  return LittleFS.mkdir(path) ? nullptr : "E_IO";
}

const char* EspStorage::listDirJson(const char* path, size_t offset, size_t limit, char* outItemsJson, size_t outCap, bool& outMore) {
  if (!_ready) return "E_FS_UNAVAILABLE";
  if (!isPathValid(path)) return "E_PATH_DENIED";
  if (limit < 1) limit = 1;
  if (limit > 6) limit = 6;
  outMore = false;

  if (!LittleFS.exists(path)) return "E_NOT_FOUND";

  Dir dir = LittleFS.openDir(path);
  size_t idx = 0;
  size_t emitted = 0;
  size_t pos = 0;
  if (outCap < 4) return "E_IO";
  outItemsJson[pos++] = '[';

  while (dir.next()) {
    if (idx < offset) {
      idx++;
      continue;
    }
    if (emitted >= limit) {
      outMore = true;
      break;
    }
    String nameStr = dir.fileName();
    char cleanName[48];
    size_t ni = 0;
    for (size_t c = 0; c < nameStr.length() && ni + 1 < sizeof(cleanName); c++) {
      char ch = nameStr[c];
      if (ch != '"' && ch != '\\' && ch >= 32) cleanName[ni++] = ch;
    }
    cleanName[ni] = '\0';

    char entry[96];
    int written = snprintf(entry, sizeof(entry), "%s{\"n\":\"%s\",\"s\":%lu,\"d\":%s}",
      emitted > 0 ? "," : "",
      cleanName,
      (unsigned long)dir.fileSize(),
      dir.isDirectory() ? "true" : "false");

    if (written <= 0 || pos + (size_t)written + 2 >= outCap) {
      outMore = true;
      break;
    }
    memcpy(outItemsJson + pos, entry, (size_t)written);
    pos += (size_t)written;
    emitted++;
    idx++;
  }

  outItemsJson[pos++] = ']';
  outItemsJson[pos] = '\0';
  return nullptr;
}

// ---- NETWORK IMPLEMENTATION ----
void EspNetwork::begin(const RuntimeConfig& cfg) {
  strncpy(_ssid, cfg.apSsid, sizeof(_ssid) - 1);
  _ssid[sizeof(_ssid) - 1] = '\0';
  _channel = cfg.apChannel;
  _port = cfg.tcpPort;

  WiFi.persistent(false);
  WiFi.mode(WIFI_AP);
  IPAddress localIp(192, 168, 4, 1);
  IPAddress gateway(192, 168, 4, 1);
  IPAddress subnet(255, 255, 255, 0);
  WiFi.softAPConfig(localIp, gateway, subnet);
  WiFi.softAP(_ssid, cfg.apPassword, _channel, 0, ESP_OS_AP_MAX_STA);

  _server = WiFiServer(_port);
  _server.begin();
  _server.setNoDelay(true);
}

bool EspNetwork::hasClient() {
  return _client && _client.connected();
}

void EspNetwork::flushClient() {
  if (_client && _client.connected()) {
    _client.flush();
  }
}

void EspNetwork::disconnectClient() {
  if (_client) {
    _client.stop();
  }
  _rxLen = 0;
  _dropping = false;
}

bool EspNetwork::sendLine(const char* line) {
  if (!_client || !_client.connected()) return false;
  _client.write((const uint8_t*)line, strlen(line));
  _client.write('\n');
  _lastActivityMs = millis();
  return true;
}

void EspNetwork::poll(char* rxBuf, size_t rxCap, void (*onFrame)(const char* line, const char* via)) {
  // Accept at most 1 active command session; reject extra client with E_BUSY
  if (_server.hasClient()) {
    WiFiClient incoming = _server.accept();
    if (!_client || !_client.connected()) {
      _client = incoming;
      _client.setNoDelay(true);
      _rxLen = 0;
      _dropping = false;
      _lastActivityMs = millis();
    } else {
      const char* busyMsg = "{\"t\":\"res\",\"id\":0,\"ok\":false,\"e\":{\"code\":\"E_BUSY\",\"msg\":\"Session busy\"}}\n";
      incoming.write((const uint8_t*)busyMsg, strlen(busyMsg));
      incoming.flush();
      incoming.stop();
    }
  }

  if (!_client || !_client.connected()) {
    if (_rxLen > 0) _rxLen = 0;
    return;
  }

  // Idle timeout cleanup prevents dead half-open sockets after phone sleep
  if (millis() - _lastActivityMs > ESP_OS_TCP_IDLE_MS) {
    disconnectClient();
    return;
  }

  // Partial-line timeout prevents stuck buffers
  if ((_rxLen > 0 || _dropping) && (millis() - _lastRxMs > ESP_OS_SERIAL_TIMEOUT)) {
    _rxLen = 0;
    _dropping = false;
  }

  while (_client.available() > 0) {
    int raw = _client.read();
    if (raw < 0) break;
    char ch = (char)raw;
    _lastRxMs = millis();
    _lastActivityMs = millis();

    if (ch == '\r') continue;
    if (ch == '\n') {
      if (_dropping) {
        _dropping = false;
        _rxLen = 0;
        sendLine("{\"t\":\"res\",\"id\":0,\"ok\":false,\"e\":{\"code\":\"E_FRAME_TOO_LARGE\",\"msg\":\"Exceeded 512 bytes\"}}");
      } else if (_rxLen > 0) {
        rxBuf[_rxLen] = '\0';
        _rxLen = 0;
        onFrame(rxBuf, "wifi");
      }
      continue;
    }

    if (_dropping) continue;
    if (_rxLen + 1 < rxCap) {
      rxBuf[_rxLen++] = ch;
    } else {
      _dropping = true;
      _rxLen = 0;
    }
  }
}

// ---- PROTOCOL IMPLEMENTATION ----
static const char B64_TABLE[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

void EspProtocol::begin() {
  _lastMillis = millis();
  _uptimeMs = 0;
  _minHeapSeen = ESP.getFreeHeap();
}

void EspProtocol::tickUptime() {
  uint32_t now = millis();
  uint32_t delta = now - _lastMillis;
  _lastMillis = now;
  _uptimeMs += delta;
  uint32_t heap = ESP.getFreeHeap();
  if (heap < _minHeapSeen) _minHeapSeen = heap;
}

uint32_t EspProtocol::uptimeSeconds() {
  tickUptime();
  return (uint32_t)(_uptimeMs / 1000ULL);
}

void EspProtocol::servicePendingRestart() {
  if (_restartPending && (int32_t)(millis() - _restartAtMs) >= 0) {
    _restartPending = false;
    Serial.flush();
    _network.flushClient();
    delay(40);
    ESP.restart();
  }
}

void EspProtocol::emitLine(const char* via, const char* json) {
  if (strcmp(via, "wifi") == 0) {
    _network.sendLine(json);
  } else {
    Serial.write((const uint8_t*)json, strlen(json));
    Serial.write('\n');
  }
}

void EspProtocol::emitError(const char* via, uint32_t id, const char* code, const char* msg) {
  snprintf(_txBuf, sizeof(_txBuf),
    "{\"t\":\"res\",\"id\":%lu,\"ok\":false,\"e\":{\"code\":\"%s\",\"msg\":\"%s\"}}",
    (unsigned long)id, code, msg);
  emitLine(via, _txBuf);
}

bool EspProtocol::findStringField(const char* json, const char* key, char* out, size_t outCap) {
  char pattern[24];
  snprintf(pattern, sizeof(pattern), "\"%s\"", key);
  const char* pos = strstr(json, pattern);
  if (!pos) return false;
  pos += strlen(pattern);
  while (*pos == ' ' || *pos == '\t') pos++;
  if (*pos != ':') return false;
  pos++;
  while (*pos == ' ' || *pos == '\t') pos++;
  if (*pos != '"') return false;
  pos++;
  size_t i = 0;
  while (*pos && *pos != '"' && i + 1 < outCap) {
    if (*pos == '\\' && pos[1] != '\0') {
      pos++;
      if (*pos == 'n') out[i++] = '\n';
      else if (*pos == 'r') out[i++] = '\r';
      else if (*pos == 't') out[i++] = '\t';
      else out[i++] = *pos;
      pos++;
    } else {
      out[i++] = *pos++;
    }
  }
  if (*pos != '"') return false;
  out[i] = '\0';
  return true;
}

bool EspProtocol::findUintField(const char* json, const char* key, uint32_t& outVal) {
  char pattern[24];
  snprintf(pattern, sizeof(pattern), "\"%s\"", key);
  const char* pos = strstr(json, pattern);
  if (!pos) return false;
  pos += strlen(pattern);
  while (*pos == ' ' || *pos == '\t') pos++;
  if (*pos != ':') return false;
  pos++;
  while (*pos == ' ' || *pos == '\t') pos++;
  if (*pos < '0' || *pos > '9') return false;
  outVal = (uint32_t)strtoul(pos, nullptr, 10);
  return true;
}

size_t EspProtocol::base64Encode(const uint8_t* src, size_t len, char* out, size_t outCap) {
  size_t i = 0, j = 0;
  while (i < len) {
    uint32_t a = src[i++];
    uint32_t b = (i < len) ? src[i++] : 0;
    uint32_t c = (i < len) ? src[i++] : 0;
    uint32_t triple = (a << 16) | (b << 8) | c;
    if (j + 4 >= outCap) break;
    out[j++] = B64_TABLE[(triple >> 18) & 0x3F];
    out[j++] = B64_TABLE[(triple >> 12) & 0x3F];
    out[j++] = (i > len + 1) ? '=' : B64_TABLE[(triple >> 6) & 0x3F];
    out[j++] = (i > len) ? '=' : B64_TABLE[triple & 0x3F];
  }
  out[j] = '\0';
  return j;
}

static int b64Val(char c) {
  if (c >= 'A' && c <= 'Z') return c - 'A';
  if (c >= 'a' && c <= 'z') return c - 'a' + 26;
  if (c >= '0' && c <= '9') return c - '0' + 52;
  if (c == '+') return 62;
  if (c == '/') return 63;
  return -1;
}

bool EspProtocol::base64Decode(const char* src, uint8_t* out, size_t outCap, size_t& outLen) {
  size_t slen = strlen(src);
  if (slen == 0) {
    outLen = 0;
    return true;
  }
  if ((slen % 4) != 0) return false;
  size_t j = 0;
  for (size_t i = 0; i < slen; i += 4) {
    int v0 = b64Val(src[i]);
    int v1 = b64Val(src[i + 1]);
    int v2 = (src[i + 2] == '=') ? -2 : b64Val(src[i + 2]);
    int v3 = (src[i + 3] == '=') ? -2 : b64Val(src[i + 3]);
    if (v0 < 0 || v1 < 0 || v2 == -1 || v3 == -1) return false;
    uint32_t triple = ((uint32_t)v0 << 18) | ((uint32_t)v1 << 12) |
                      ((uint32_t)(v2 < 0 ? 0 : v2) << 6) | (uint32_t)(v3 < 0 ? 0 : v3);
    if (j >= outCap) return false;
    out[j++] = (uint8_t)((triple >> 16) & 0xFF);
    if (v2 >= 0) {
      if (j >= outCap) return false;
      out[j++] = (uint8_t)((triple >> 8) & 0xFF);
    }
    if (v3 >= 0) {
      if (j >= outCap) return false;
      out[j++] = (uint8_t)(triple & 0xFF);
    }
  }
  outLen = j;
  return true;
}

void EspProtocol::handleLine(const char* line, const char* via) {
  if (!line || line[0] != '{') {
    emitError(via, 0, "E_BAD_JSON", "Frame must start with '{'");
    return;
  }

  char typeBuf[12];
  char cmdBuf[20];
  uint32_t id = 0;

  if (!findStringField(line, "t", typeBuf, sizeof(typeBuf)) || strcmp(typeBuf, "cmd") != 0) {
    emitError(via, 0, "E_BAD_JSON", "Missing or invalid field t");
    return;
  }
  if (!findUintField(line, "id", id) || id == 0) {
    emitError(via, 0, "E_INVALID_PARAM", "Field id must be >= 1");
    return;
  }
  if (!findStringField(line, "c", cmdBuf, sizeof(cmdBuf))) {
    emitError(via, id, "E_BAD_JSON", "Missing command field c");
    return;
  }

  if (ESP.getFreeHeap() < ESP_OS_MIN_FREE_HEAP && strcmp(cmdBuf, "RESTART") != 0 && strcmp(cmdBuf, "MEMORY") != 0) {
    emitError(via, id, "E_LOW_MEMORY", "Free heap below safety floor");
    return;
  }

  if (strcmp(cmdBuf, "PING") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"pong\":true,\"up\":%lu,\"via\":\"%s\"}}",
      (unsigned long)id, (unsigned long)uptimeSeconds(), via);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "HELP") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"cmds\":[\"PING\",\"HELP\",\"INFO\",\"STATUS\",\"VERSION\",\"UPTIME\",\"MEMORY\",\"WIFI\",\"STORAGE\",\"FS_LIST\",\"FS_READ\",\"FS_WRITE\",\"FS_DELETE\",\"FS_RENAME\",\"FS_MKDIR\",\"RESTART\"]}}",
      (unsigned long)id);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "VERSION") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"fw\":\"%s\",\"proto\":\"%s\",\"board\":\"%s\",\"sdk\":\"%s\"}}",
      (unsigned long)id, ESP_OS_FW_VERSION, ESP_OS_PROTO_VERSION, ESP_OS_BOARD_NAME, ESP_OS_SDK_LABEL);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "INFO") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"chip\":\"0x%08X\",\"mhz\":%u,\"flash_kb\":%lu,\"fs_ready\":%s}}",
      (unsigned long)id,
      ESP.getChipId(),
      ESP.getCpuFreqMHz(),
      (unsigned long)(ESP.getFlashChipRealSize() / 1024UL),
      _storage.isReady() ? "true" : "false");
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "STATUS") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"fw\":\"%s\",\"up\":%lu,\"heap\":%lu,\"frag\":%u,\"clients\":%u,\"fs\":%s,\"via\":\"%s\"}}",
      (unsigned long)id,
      ESP_OS_FW_VERSION,
      (unsigned long)uptimeSeconds(),
      (unsigned long)ESP.getFreeHeap(),
      ESP.getHeapFragmentation(),
      _network.hasClient() ? 1 : 0,
      _storage.isReady() ? "true" : "false",
      via);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "UPTIME") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"up\":%lu}}",
      (unsigned long)id, (unsigned long)uptimeSeconds());
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "MEMORY") == 0) {
    tickUptime();
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"heap\":%lu,\"max_blk\":%lu,\"frag\":%u,\"min_heap\":%lu}}",
      (unsigned long)id,
      (unsigned long)ESP.getFreeHeap(),
      (unsigned long)ESP.getMaxFreeBlockSize(),
      ESP.getHeapFragmentation(),
      (unsigned long)_minHeapSeen);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "WIFI") == 0) {
    IPAddress ip = _network.localIp();
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"mode\":\"AP\",\"ssid\":\"%s\",\"ip\":\"%u.%u.%u.%u\",\"port\":%u,\"ch\":%u,\"sta\":%u,\"tcp\":%u}}",
      (unsigned long)id,
      _network.ssid(),
      ip[0], ip[1], ip[2], ip[3],
      _network.port(),
      _network.channel(),
      _network.stationCount(),
      _network.hasClient() ? 1 : 0);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "STORAGE") == 0) {
    FSInfo info;
    if (!_storage.getInfo(info)) {
      emitError(via, id, "E_FS_UNAVAILABLE", "LittleFS not mounted");
      return;
    }
    size_t freeBytes = (info.totalBytes > info.usedBytes) ? (info.totalBytes - info.usedBytes) : 0;
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"fs\":\"LittleFS\",\"ready\":true,\"total\":%lu,\"used\":%lu,\"free\":%lu,\"max_file\":%lu}}",
      (unsigned long)id,
      (unsigned long)info.totalBytes,
      (unsigned long)info.usedBytes,
      (unsigned long)freeBytes,
      (unsigned long)ESP_OS_MAX_FILE_SIZE);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_LIST") == 0) {
    char path[ESP_OS_MAX_PATH_LEN + 1];
    if (!findStringField(line, "path", path, sizeof(path))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing path");
      return;
    }
    uint32_t off = 0, lim = 5;
    findUintField(line, "off", off);
    findUintField(line, "lim", lim);
    char itemsJson[320];
    bool more = false;
    const char* err = _storage.listDirJson(path, off, lim, itemsJson, sizeof(itemsJson), more);
    if (err) {
      emitError(via, id, err, "List failed");
      return;
    }
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"path\":\"%s\",\"off\":%lu,\"more\":%s,\"items\":%s}}",
      (unsigned long)id, path, (unsigned long)off, more ? "true" : "false", itemsJson);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_READ") == 0) {
    char path[ESP_OS_MAX_PATH_LEN + 1];
    if (!findStringField(line, "path", path, sizeof(path))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing path");
      return;
    }
    uint32_t off = 0, len = 180;
    findUintField(line, "off", off);
    findUintField(line, "len", len);
    if (len == 0 || len > ESP_OS_MAX_CHUNK_RAW) {
      emitError(via, id, "E_INVALID_PARAM", "len must be 1..240");
      return;
    }
    uint8_t raw[ESP_OS_MAX_CHUNK_RAW];
    size_t got = 0;
    bool eof = true;
    const char* err = _storage.readChunk(path, off, len, raw, got, eof);
    if (err) {
      emitError(via, id, err, "Read failed");
      return;
    }
    char b64[328];
    base64Encode(raw, got, b64, sizeof(b64));
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"off\":%lu,\"size\":%lu,\"eof\":%s,\"b64\":\"%s\"}}",
      (unsigned long)id, (unsigned long)off, (unsigned long)got, eof ? "true" : "false", b64);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_WRITE") == 0) {
    char path[ESP_OS_MAX_PATH_LEN + 1];
    char modeBuf[4];
    char b64[328];
    if (!findStringField(line, "path", path, sizeof(path)) ||
        !findStringField(line, "m", modeBuf, sizeof(modeBuf)) ||
        !findStringField(line, "b64", b64, sizeof(b64))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing path, m, or b64");
      return;
    }
    if (strlen(b64) > 320) {
      emitError(via, id, "E_FRAME_TOO_LARGE", "b64 chunk > 320 chars");
      return;
    }
    uint8_t raw[ESP_OS_MAX_CHUNK_RAW];
    size_t decodedLen = 0;
    if (!base64Decode(b64, raw, sizeof(raw), decodedLen)) {
      emitError(via, id, "E_INVALID_PARAM", "Invalid Base64");
      return;
    }
    size_t totalSize = 0;
    const char* err = _storage.writeChunk(path, modeBuf[0], raw, decodedLen, totalSize);
    if (err) {
      emitError(via, id, err, "Write failed");
      return;
    }
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"path\":\"%s\",\"wrote\":%lu,\"size\":%lu}}",
      (unsigned long)id, path, (unsigned long)decodedLen, (unsigned long)totalSize);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_DELETE") == 0) {
    char path[ESP_OS_MAX_PATH_LEN + 1];
    if (!findStringField(line, "path", path, sizeof(path))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing path");
      return;
    }
    const char* err = _storage.removePath(path);
    if (err) {
      emitError(via, id, err, "Delete failed");
      return;
    }
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"deleted\":true}}",
      (unsigned long)id);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_RENAME") == 0) {
    char fromPath[ESP_OS_MAX_PATH_LEN + 1];
    char toPath[ESP_OS_MAX_PATH_LEN + 1];
    if (!findStringField(line, "from", fromPath, sizeof(fromPath)) ||
        !findStringField(line, "to", toPath, sizeof(toPath))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing from or to");
      return;
    }
    const char* err = _storage.renamePath(fromPath, toPath);
    if (err) {
      emitError(via, id, err, "Rename failed");
      return;
    }
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"renamed\":true}}",
      (unsigned long)id);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "FS_MKDIR") == 0) {
    char path[ESP_OS_MAX_PATH_LEN + 1];
    if (!findStringField(line, "path", path, sizeof(path))) {
      emitError(via, id, "E_INVALID_PARAM", "Missing path");
      return;
    }
    const char* err = _storage.makeDir(path);
    if (err) {
      emitError(via, id, err, "Mkdir failed");
      return;
    }
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"created\":true}}",
      (unsigned long)id);
    emitLine(via, _txBuf);
    return;
  }

  if (strcmp(cmdBuf, "RESTART") == 0) {
    snprintf(_txBuf, sizeof(_txBuf),
      "{\"t\":\"res\",\"id\":%lu,\"ok\":true,\"d\":{\"restarting\":true,\"delay_ms\":250}}",
      (unsigned long)id);
    emitLine(via, _txBuf);
    _restartPending = true;
    _restartAtMs = millis() + 250UL;
    return;
  }

  emitError(via, id, "E_UNKNOWN_CMD", "Command not in v1.0 whitelist");
}

// ---- MAIN SKETCH ----
// ESP OS 1.0 Core Firmware — NodeMCU V3 ESP8266 (CH340)
// Board: NodeMCU 1.0 (ESP-12E Module)
// Core:  ESP8266 Arduino Core 3.1.2
// Flash: 4MB (FS:1MB OTA:~1019KB) or 4MB (FS:2MB OTA:~1019KB)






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
