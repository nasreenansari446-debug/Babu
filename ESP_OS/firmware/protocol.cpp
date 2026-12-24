#include "protocol.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>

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
