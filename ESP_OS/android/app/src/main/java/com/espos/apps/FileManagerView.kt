package com.espos.apps

import android.content.Context
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.espos.communication.ConnectionManager
import com.espos.communication.EspProtocol
import com.espos.core.EspResult
import com.espos.desktop.EspUi
import com.espos.storage.AndroidLocalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

class FileManagerView(
    context: Context,
    private val conn: ConnectionManager,
    private val localStore: AndroidLocalStore,
    private val scope: CoroutineScope,
    private val accent: Int
) : LinearLayout(context) {
    private var mode = "esp" // "esp" or "local"
    private var espDir = "/data/notes"
    private val infoLabel = EspUi.makeLabel(context, "", 12f, EspUi.MUTED)
    private val listContainer = LinearLayout(context).apply { orientation = VERTICAL }
    private val editor = EditText(context)
    private val fileNameEdit = EditText(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 12)
        setPadding(pad, pad, pad, pad)

        val tabs = LinearLayout(context).apply { orientation = HORIZONTAL }
        tabs.addView(EspUi.makeButton(context, "ESP8266 LittleFS", primary = true, accent = accent) { mode = "esp"; refresh() })
        tabs.addView(EspUi.makeButton(context, "Android Local") { mode = "local"; refresh() })
        tabs.addView(EspUi.makeButton(context, "Refresh") { refresh() })
        addView(tabs)

        addView(infoLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = EspUi.dp(context, 8)
            bottomMargin = EspUi.dp(context, 6)
        })

        val scroll = ScrollView(context)
        scroll.addView(listContainer)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, EspUi.dp(context, 130)))

        fileNameEdit.apply {
            hint = "Filename (e.g. demo.txt)"
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 6), EspUi.dp(context, 10), EspUi.dp(context, 6))
        }
        editor.apply {
            hint = "File contents (max 32 KB on ESP8266)"
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            gravity = Gravity.TOP or Gravity.START
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        val actRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        actRow.addView(EspUi.makeButton(context, "Save file", primary = true, accent = accent) { saveFile() })
        actRow.addView(EspUi.makeButton(context, "Delete") { deleteCurrent() })
        addView(fileNameEdit, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 8) })
        addView(editor, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = EspUi.dp(context, 6) })
        addView(actRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 6) })

        refresh()
    }

    private fun refresh() {
        listContainer.removeAllViews()
        if (mode == "local") {
            val freeMb = localStore.usableSpaceBytes() / (1024L * 1024L)
            infoLabel.text = "Android app-private storage · ${freeMb} MB free"
            val files = localStore.listLocalFiles()
            if (files.isEmpty()) {
                listContainer.addView(EspUi.makeLabel(context, "No local files yet. Enter a name below and tap Save file.", 12f, EspUi.MUTED))
                return
            }
            files.forEach { f ->
                val row = EspUi.makeLabel(context, "${f.name} (${f.sizeBytes} B)", 12f, EspUi.INK).apply {
                    setPadding(EspUi.dp(context, 6), EspUi.dp(context, 6), EspUi.dp(context, 6), EspUi.dp(context, 6))
                    setOnClickListener {
                        fileNameEdit.setText(f.name)
                        editor.setText(localStore.readLocalFile(f.name))
                    }
                }
                listContainer.addView(row)
            }
            return
        }

        if (!conn.isConnected()) {
            infoLabel.text = "ESP8266 not connected — open Network Manager to connect over USB or Wi-Fi."
            return
        }

        scope.launch {
            val storageRes = conn.sendCommand("STORAGE")
            val storageSummary = if (storageRes is EspResult.Ok) {
                val freeKb = storageRes.value.optLong("free", 0L) / 1024L
                val totalKb = storageRes.value.optLong("total", 0L) / 1024L
                "LittleFS $espDir · $freeKb KB free of $totalKb KB"
            } else {
                "LittleFS $espDir"
            }
            infoLabel.text = storageSummary

            val res = conn.sendCommand("FS_LIST", JSONObject().put("path", espDir).put("off", 0).put("lim", 6))
            if (res is EspResult.Err) {
                listContainer.addView(EspUi.makeLabel(context, "Error (${res.code}): ${res.message}", 12f, EspUi.ERR))
                return@launch
            }
            val arr = (res as EspResult.Ok).value.optJSONArray("items")
            if (arr == null || arr.length() == 0) {
                listContainer.addView(EspUi.makeLabel(context, "Folder is empty.", 12f, EspUi.MUTED))
                return@launch
            }
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val n = item.optString("n")
                val s = item.optLong("s")
                val full = "$espDir/$n"
                val tv = EspUi.makeLabel(context, "$n ($s B)", 12f, EspUi.INK).apply {
                    setPadding(EspUi.dp(context, 6), EspUi.dp(context, 6), EspUi.dp(context, 6), EspUi.dp(context, 6))
                    setOnClickListener { readEspFile(full, n) }
                }
                listContainer.addView(tv)
            }
        }
    }

    private fun readEspFile(fullPath: String, displayName: String) {
        scope.launch {
            conn.withTransferLock {
                val sb = StringBuilder()
                var offset = 0
                while (true) {
                    val res = conn.sendCommand(
                        "FS_READ",
                        JSONObject().put("path", fullPath).put("off", offset).put("len", 180),
                        EspProtocol.FILE_TIMEOUT_MS
                    )
                    if (res is EspResult.Err) {
                        infoLabel.text = "Read error: ${res.message}"
                        break
                    }
                    val d = (res as EspResult.Ok).value
                    val raw = EspProtocol.decodeChunkBase64(d.optString("b64", ""))
                    sb.append(String(raw, Charsets.UTF_8))
                    offset += d.optInt("size", 0)
                    if (d.optBoolean("eof", true) || d.optInt("size", 0) == 0) break
                }
                fileNameEdit.setText(displayName)
                editor.setText(sb.toString())
            }
        }
    }

    private fun saveFile() {
        val name = fileNameEdit.text.toString().trim()
        if (name.isEmpty()) { infoLabel.text = "Enter a filename first."; return }
        val bytes = editor.text.toString().toByteArray(Charsets.UTF_8)
        if (mode == "local") {
            localStore.writeLocalFile(name, editor.text.toString())
            infoLabel.text = "Saved locally: $name"
            refresh()
            return
        }
        if (bytes.size > EspProtocol.MAX_FILE_BYTES) {
            infoLabel.text = "File exceeds ESP8266 32 KB limit."
            return
        }
        val path = "$espDir/$name"
        scope.launch {
            conn.withTransferLock {
                var offset = 0
                while (offset < bytes.size || offset == 0) {
                    val end = (offset + EspProtocol.MAX_CHUNK_RAW).coerceAtMost(bytes.size)
                    val chunk = bytes.copyOfRange(offset, end)
                    val modeFlag = if (offset == 0) "w" else "a"
                    val res = conn.sendCommand(
                        "FS_WRITE",
                        JSONObject().put("path", path).put("m", modeFlag).put("b64", EspProtocol.encodeChunkBase64(chunk)),
                        EspProtocol.FILE_TIMEOUT_MS
                    )
                    if (res is EspResult.Err) {
                        infoLabel.text = "Write error (${res.code}): ${res.message}"
                        return@withTransferLock
                    }
                    offset = end
                    if (bytes.isEmpty()) break
                }
                infoLabel.text = "Saved to ESP8266: $path (${bytes.size} B)"
            }
            refresh()
        }
    }

    private fun deleteCurrent() {
        val name = fileNameEdit.text.toString().trim()
        if (name.isEmpty()) return
        if (mode == "local") {
            localStore.deleteLocalFile(name)
            editor.setText("")
            refresh()
            return
        }
        val path = "$espDir/$name"
        scope.launch {
            val res = conn.sendCommand("FS_DELETE", JSONObject().put("path", path))
            infoLabel.text = if (res is EspResult.Ok) "Deleted $path" else "Delete error: ${(res as EspResult.Err).message}"
            refresh()
        }
    }
}
