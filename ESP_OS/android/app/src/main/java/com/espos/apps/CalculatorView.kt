package com.espos.apps

import android.content.Context
import android.view.Gravity
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.espos.desktop.EspUi
import java.text.DecimalFormat

class CalculatorView(context: Context, accent: Int) : LinearLayout(context) {
    private val display: TextView
    private val historyText: TextView
    private var current = "0"
    private var pendingOp: String? = null
    private var accumulator: Double? = null
    private var resetNext = false
    private val history = mutableListOf<String>()
    private val fmt = DecimalFormat("0.########")

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 12)
        setPadding(pad, pad, pad, pad)

        val histScroll = ScrollView(context)
        historyText = EspUi.makeLabel(context, "History (offline)", 11f, EspUi.MUTED)
        histScroll.addView(historyText)
        addView(histScroll, LayoutParams(LayoutParams.MATCH_PARENT, EspUi.dp(context, 52)))

        display = TextView(context).apply {
            text = current
            textSize = 28f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 8, context)
            setPadding(EspUi.dp(context, 14), EspUi.dp(context, 14), EspUi.dp(context, 14), EspUi.dp(context, 14))
        }
        addView(display, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = EspUi.dp(context, 8)
            bottomMargin = EspUi.dp(context, 10)
        })

        val keys = listOf(
            "C", "⌫", "%", "÷",
            "7", "8", "9", "×",
            "4", "5", "6", "−",
            "1", "2", "3", "+",
            "±", "0", ".", "="
        )

        val grid = GridLayout(context).apply {
            columnCount = 4
            rowCount = 5
        }
        keys.forEach { key ->
            val isAccent = key == "="
            val btn = EspUi.makeButton(context, key, primary = isAccent, accent = accent) { onKey(key) }
            val glp = GridLayout.LayoutParams().apply {
                width = 0
                height = EspUi.dp(context, 50)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(EspUi.dp(context, 3), EspUi.dp(context, 3), EspUi.dp(context, 3), EspUi.dp(context, 3))
            }
            grid.addView(btn, glp)
        }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun onKey(key: String) {
        when (key) {
            "C" -> { current = "0"; accumulator = null; pendingOp = null; resetNext = false }
            "⌫" -> current = if (current.length > 1) current.dropLast(1) else "0"
            "±" -> current = if (current.startsWith("-")) current.drop(1) else if (current != "0") "-$current" else "0"
            "%" -> {
                val v = current.toDoubleOrNull() ?: 0.0
                current = fmt.format(v / 100.0)
            }
            "." -> {
                if (resetNext) { current = "0."; resetNext = false }
                else if (!current.contains(".")) current += "."
            }
            "+", "−", "×", "÷" -> {
                applyPending()
                pendingOp = key
                accumulator = current.toDoubleOrNull() ?: 0.0
                resetNext = true
            }
            "=" -> {
                applyPending()
                pendingOp = null
                accumulator = null
                resetNext = true
            }
            else -> {
                if (resetNext || current == "0") { current = key; resetNext = false }
                else current += key
            }
        }
        display.text = current
    }

    private fun applyPending() {
        val op = pendingOp ?: return
        val a = accumulator ?: return
        val b = current.toDoubleOrNull() ?: return
        val result = when (op) {
            "+" -> a + b
            "−" -> a - b
            "×" -> a * b
            "÷" -> if (b == 0.0) { current = "Err: ÷0"; return } else a / b
            else -> return
        }
        val formatted = fmt.format(result)
        history.add(0, "${fmt.format(a)} $op ${fmt.format(b)} = $formatted")
        if (history.size > 6) history.removeLast()
        historyText.text = history.joinToString("\n")
        current = formatted
    }
}
