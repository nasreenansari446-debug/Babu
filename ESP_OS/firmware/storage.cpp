#include "storage.h"
#include <string.h>
#include <stdio.h>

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
