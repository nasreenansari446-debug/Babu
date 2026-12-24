package com.espos.apps

import android.content.Context
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.espos.core.CalendarReminder
import com.espos.desktop.EspUi
import com.espos.storage.AndroidLocalStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class CalendarView(
    context: Context,
    private val store: AndroidLocalStore,
    private val accent: Int
) : LinearLayout(context) {
    private val shown = Calendar.getInstance()
    private val todayKey = keyFor(Calendar.getInstance())
    private var selectedKey = todayKey
    private val reminders = store.loadReminders()

    private val monthLabel: TextView
    private val grid: GridLayout
    private val remindersList: LinearLayout

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 12)
        setPadding(pad, pad, pad, pad)

        val nav = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nav.addView(EspUi.makeButton(context, "Prev") { shown.add(Calendar.MONTH, -1); render() })
        monthLabel = EspUi.makeLabel(context, "", 15f, EspUi.INK, bold = true).apply { gravity = Gravity.CENTER }
        nav.addView(monthLabel, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(EspUi.makeButton(context, "Next") { shown.add(Calendar.MONTH, 1); render() })
        addView(nav)

        grid = GridLayout(context).apply { columnCount = 7 }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = EspUi.dp(context, 8)
            bottomMargin = EspUi.dp(context, 10)
        })

        val inputRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        val input = EditText(context).apply {
            hint = "Add reminder for selected date..."
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 6), EspUi.dp(context, 10), EspUi.dp(context, 6))
        }
        inputRow.addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(EspUi.makeButton(context, "Save", primary = true, accent = accent) {
            val txt = input.text.toString().trim()
            if (txt.isNotEmpty()) {
                reminders.add(CalendarReminder(UUID.randomUUID().toString(), selectedKey, txt))
                store.saveReminders(reminders)
                input.setText("")
                renderReminders()
            }
        })
        addView(inputRow)

        val scroll = ScrollView(context)
        remindersList = LinearLayout(context).apply { orientation = VERTICAL }
        scroll.addView(remindersList)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = EspUi.dp(context, 8) })

        render()
    }

    private fun keyFor(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

    private fun render() {
        monthLabel.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(shown.time)
        grid.removeAllViews()
        listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
            val tv = EspUi.makeLabel(context, d, 11f, EspUi.MUTED, bold = true).apply { gravity = Gravity.CENTER }
            grid.addView(tv, GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }

        val c = shown.clone() as Calendar
        c.set(Calendar.DAY_OF_MONTH, 1)
        val startOffset = c.get(Calendar.DAY_OF_WEEK) - 1
        repeat(startOffset) {
            grid.addView(TextView(context), GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }

        val maxDay = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (day in 1..maxDay) {
            c.set(Calendar.DAY_OF_MONTH, day)
            val key = keyFor(c)
            val hasEvent = reminders.any { it.dateKey == key }
            val tv = TextView(context).apply {
                text = if (hasEvent) "$day•" else "$day"
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, EspUi.dp(context, 8), 0, EspUi.dp(context, 8))
                setTextColor(if (key == selectedKey) EspUi.CANVAS else if (key == todayKey) accent else EspUi.INK)
                if (key == selectedKey) background = EspUi.panelBg(accent, accent, 6, context)
                setOnClickListener { selectedKey = key; render() }
            }
            grid.addView(tv, GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }
        renderReminders()
    }

    private fun renderReminders() {
        remindersList.removeAllViews()
        remindersList.addView(EspUi.makeLabel(context, "Reminders for $selectedKey", 12f, accent, bold = true))
        val matching = reminders.filter { it.dateKey == selectedKey }
        if (matching.isEmpty()) {
            remindersList.addView(EspUi.makeLabel(context, "No local reminders saved for this date.", 12f, EspUi.MUTED))
            return
        }
        matching.forEach { rem ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(EspUi.makeLabel(context, rem.title, 12f, EspUi.INK), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(EspUi.makeButton(context, "Delete") {
                reminders.removeAll { it.id == rem.id }
                store.saveReminders(reminders)
                render()
            })
            remindersList.addView(row)
        }
    }
}
