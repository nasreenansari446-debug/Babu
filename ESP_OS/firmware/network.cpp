#include "network.h"
#include <string.h>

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
