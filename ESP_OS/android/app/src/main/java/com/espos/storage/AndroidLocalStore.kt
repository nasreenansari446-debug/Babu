package com.espos.storage

import android.content.Context
import com.espos.core.CalendarReminder
import com.espos.core.EspFileEntry
import com.espos.core.NoteRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class AndroidLocalStore(context: Context) {
    private val notesFile = File(context.filesDir, "espos_notes.json")
    private val remindersFile = File(context.filesDir, "espos_reminders.json")
    val userFilesDir: File = File(context.filesDir, "user_files").apply { if (!exists()) mkdirs() }

    fun loadNotes(): MutableList<NoteRecord> {
        if (!notesFile.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(notesFile.readText(Charsets.UTF_8))
            MutableList(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                NoteRecord(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    body = obj.getString("body"),
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun saveNotes(notes: List<NoteRecord>) {
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("body", n.body)
                put("updatedAtMs", n.updatedAtMs)
            })
        }
        notesFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    fun createNote(title: String = "Untitled note", body: String = ""): NoteRecord {
        val note = NoteRecord(UUID.randomUUID().toString(), title, body, System.currentTimeMillis())
        val all = loadNotes()
        all.add(0, note)
        saveNotes(all)
        return note
    }

    fun loadReminders(): MutableList<CalendarReminder> {
        if (!remindersFile.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(remindersFile.readText(Charsets.UTF_8))
            MutableList(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                CalendarReminder(obj.getString("id"), obj.getString("dateKey"), obj.getString("title"))
            }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun saveReminders(list: List<CalendarReminder>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("dateKey", r.dateKey)
                put("title", r.title)
            })
        }
        remindersFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    fun listLocalFiles(): List<EspFileEntry> {
        return (userFilesDir.listFiles() ?: emptyArray())
            .sortedBy { it.name.lowercase() }
            .map { EspFileEntry(it.name, it.length(), it.isDirectory) }
    }

    fun writeLocalFile(name: String, content: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(userFilesDir, safe)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    fun readLocalFile(name: String): String {
        val file = File(userFilesDir, name)
        if (!file.canonicalPath.startsWith(userFilesDir.canonicalPath)) throw SecurityException("Invalid path")
        return file.readText(Charsets.UTF_8)
    }

    fun deleteLocalFile(name: String): Boolean {
        val file = File(userFilesDir, name)
        if (!file.canonicalPath.startsWith(userFilesDir.canonicalPath)) return false
        return file.delete()
    }

    fun usableSpaceBytes(): Long = userFilesDir.usableSpace
    fun totalSpaceBytes(): Long = userFilesDir.totalSpace
}
