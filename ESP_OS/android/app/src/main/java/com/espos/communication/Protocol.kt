package com.espos.communication

import android.util.Base64
import org.json.JSONObject

object EspProtocol {
    const val MAX_FRAME_BYTES = 512
    const val MAX_PATH_LEN = 63
    const val MAX_FILE_BYTES = 32768
    const val MAX_CHUNK_RAW = 240
    const val DEFAULT_BAUD = 115200
    const val DEFAULT_WIFI_IP = "192.168.4.1"
    const val DEFAULT_WIFI_PORT = 5000
    const val REQUEST_TIMEOUT_MS = 3000L
    const val FILE_TIMEOUT_MS = 5000L

    private val ALLOWED_ROOTS = listOf("/system", "/data", "/logs")

    val ALLOWED_COMMANDS = setOf(
        "PING", "HELP", "INFO", "STATUS", "VERSION",
        "UPTIME", "MEMORY", "WIFI", "STORAGE",
        "FS_LIST", "FS_READ", "FS_WRITE", "FS_DELETE",
        "FS_RENAME", "FS_MKDIR", "RESTART"
    )

    fun isPathValid(path: String): Boolean {
        if (!path.startsWith("/") || path.length > MAX_PATH_LEN) return false
        if (path.contains("..") || path.contains("\\") || path.contains("//")) return false
        return ALLOWED_ROOTS.any { path == it || path.startsWith("$it/") }
    }

    fun buildRequest(id: Long, command: String, params: JSONObject? = null): String {
        val obj = JSONObject()
        obj.put("t", "cmd")
        obj.put("id", id)
        obj.put("c", command)
        if (params != null) obj.put("p", params)
        val line = obj.toString()
        val byteLen = line.toByteArray(Charsets.UTF_8).size
        require(byteLen <= MAX_FRAME_BYTES) { "Frame exceeds $MAX_FRAME_BYTES bytes ($byteLen)" }
        return "$line\n"
    }

    fun encodeChunkBase64(bytes: ByteArray): String {
        require(bytes.size <= MAX_CHUNK_RAW) { "Chunk exceeds $MAX_CHUNK_RAW raw bytes" }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun decodeChunkBase64(encoded: String): ByteArray {
        return Base64.decode(encoded, Base64.DEFAULT)
    }

    fun parseResponse(line: String): ParsedFrame? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val type = obj.optString("t", "")
            when (type) {
                "res" -> ParsedFrame.Response(
                    id = obj.optLong("id", 0L),
                    ok = obj.optBoolean("ok", false),
                    data = obj.optJSONObject("d"),
                    errorCode = obj.optJSONObject("e")?.optString("code", "E_UNKNOWN"),
                    errorMessage = obj.optJSONObject("e")?.optString("msg", "Request failed")
                )
                "evt" -> ParsedFrame.Event(
                    name = obj.optString("ev", ""),
                    data = obj.optJSONObject("d")
                )
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    sealed class ParsedFrame {
        data class Response(
            val id: Long,
            val ok: Boolean,
            val data: JSONObject?,
            val errorCode: String?,
            val errorMessage: String?
        ) : ParsedFrame()

        data class Event(val name: String, val data: JSONObject?) : ParsedFrame()
    }
}
