package com.espos.apps

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.espos.core.NoteRecord
import com.espos.desktop.EspUi
import com.espos.storage.AndroidLocalStore

class NotepadView(
    context: Context,
    private val store: AndroidLocalStore,
    private val accent: Int
) : LinearLayout(context) {
    private var notes = store.loadNotes()
    private var activeNote: NoteRecord? = notes.firstOrNull()
    private val listBox = LinearLayout(context).apply { orientation = VERTICAL }
    private val titleEdit = EditText(context)
    private val bodyEdit = EditText(context)
    private val statusLabel = EspUi.makeLabel(context, "Offline autosave ready", 11f, EspUi.MUTED)
    private var suppressWatch = false

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 12)
        setPadding(pad, pad, pad, pad)

        val toolbar = LinearLayout(context).apply { orientation = HORIZONTAL }
        val search = EditText(context).apply {
            hint = "Search notes..."
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 6), EspUi.dp(context, 10), EspUi.dp(context, 6))
        }
        toolbar.addView(search, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        toolbar.addView(EspUi.makeButton(context, "New", primary = true, accent = accent) {
            val n = store.createNote("Note ${notes.size + 1}", "")
            notes = store.loadNotes()
            activeNote = n
            loadActive()
            renderList(search.text.toString())
        })
        toolbar.addView(EspUi.makeButton(context, "Delete") {
            val id = activeNote?.id ?: return@makeButton
            notes = notes.filter { it.id != id }.toMutableList()
            store.saveNotes(notes)
            activeNote = notes.firstOrNull()
            loadActive()
            renderList(search.text.toString())
        })
        addView(toolbar)

        val listScroll = ScrollView(context)
        listScroll.addView(listBox)
        addView(listScroll, LayoutParams(LayoutParams.MATCH_PARENT, EspUi.dp(context, 92)).apply { topMargin = EspUi.dp(context, 8) })

        titleEdit.apply {
            hint = "Note title"
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            textSize = 15f
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        bodyEdit.apply {
            hint = "Write your note (saved locally in app storage)..."
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            gravity = Gravity.TOP or Gravity.START
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        addView(titleEdit, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 8) })
        addView(bodyEdit, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = EspUi.dp(context, 6) })
        addView(statusLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 6) })

        val autosave = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressWatch) return
                val target = activeNote ?: return
                target.title = titleEdit.text.toString().ifBlank { "Untitled note" }
                target.body = bodyEdit.text.toString()
                target.updatedAtMs = System.currentTimeMillis()
                notes = notes.map { if (it.id == target.id) target else it }.toMutableList()
                store.saveNotes(notes)
                statusLabel.text = "Saved locally"
                renderList(search.text.toString())
            }
        }
        titleEdit.addTextChangedListener(autosave)
        bodyEdit.addTextChangedListener(autosave)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderList(s?.toString() ?: "")
            override fun afterTextChanged(s: Editable?) = Unit
        })

        if (activeNote == null) {
            activeNote = store.createNote("Welcome", "Notes are stored privately on your Android device.")
            notes = store.loadNotes()
        }
        loadActive()
        renderList("")
    }

    private fun loadActive() {
        suppressWatch = true
        titleEdit.setText(activeNote?.title ?: "")
        bodyEdit.setText(activeNote?.body ?: "")
        suppressWatch = false
    }

    private fun renderList(q: String) {
        listBox.removeAllViews()
        val filter = q.trim().lowercase()
        notes.filter { filter.isEmpty() || it.title.lowercase().contains(filter) || it.body.lowercase().contains(filter) }
            .forEach { n ->
                val selected = n.id == activeNote?.id
                val tv = EspUi.makeLabel(context, n.title, 12f, if (selected) accent else EspUi.INK, bold = selected).apply {
                    setPadding(EspUi.dp(context, 8), EspUi.dp(context, 6), EspUi.dp(context, 8), EspUi.dp(context, 6))
                    setOnClickListener { activeNote = n; loadActive(); renderList(q) }
                }
                listBox.addView(tv)
            }
    }
}
