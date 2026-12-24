package com.espos.apps

import android.content.Context
import android.graphics.Typeface
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.espos.communication.ConnectionManager
import com.espos.core.EspResult
import com.espos.desktop.EspUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class TerminalView(
    context: Context,
    private val conn: ConnectionManager,
    private val scope: CoroutineScope,
    accent: Int
) : LinearLayout(context) {
    private val allowed = setOf("HELP", "INFO", "STATUS", "VERSION", "UPTIME", "MEMORY", "WIFI", "STORAGE", "PING", "RESTART", "CLEAR")
    private val output: TextView
    private val scroll: ScrollView

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.CANVAS)
        val pad = EspUi.dp(context, 12)
        setPadding(pad, pad, pad, pad)

        scroll = ScrollView(context)
        output = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(EspUi.INK)
            text = "ESP OS 1.0 Validated Terminal\nAllowed: HELP INFO STATUS VERSION UPTIME MEMORY WIFI STORAGE PING RESTART CLEAR\n"
        }
        scroll.addView(output)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        val input = EditText(context).apply {
            hint = "Enter command..."
            typeface = Typeface.MONOSPACE
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.SURFACE, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 8), EspUi.dp(context, 10), EspUi.dp(context, 8))
        }
        row.addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        row.addView(EspUi.makeButton(context, "Run", primary = true, accent = accent) {
            val cmd = input.text.toString().trim().uppercase()
            input.setText("")
            runCommand(cmd)
        })
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = EspUi.dp(context, 8) })
    }

    private fun appendLine(line: String) {
        output.append("$line\n")
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun runCommand(cmd: String) {
        if (cmd.isEmpty()) return
        appendLine("> $cmd")
        if (cmd == "CLEAR") {
            output.text = ""
            return
        }
        if (cmd !in allowed) {
            appendLine("Blocked: '$cmd' is not in the safe v1.0 command whitelist.")
            return
        }
        scope.launch {
            val res = conn.sendCommand(cmd)
            when (res) {
                is EspResult.Ok -> appendLine(res.value.toString(2))
                is EspResult.Err -> appendLine("[${res.code}] ${res.message}")
            }
        }
    }
}
