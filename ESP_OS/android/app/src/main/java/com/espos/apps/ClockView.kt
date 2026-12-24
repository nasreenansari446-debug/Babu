package com.espos.apps

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.espos.desktop.EspUi
import com.espos.settings.SettingsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ClockView(
    context: Context,
    private val settings: SettingsManager,
    accent: Int
) : LinearLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var timeView: TextView
    private lateinit var dateView: TextView
    private lateinit var swView: TextView
    private lateinit var timerView: TextView
    private lateinit var alarmStatus: TextView

    private var swRunning = false
    private var swSeconds = 0
    private var timerRunning = false
    private var timerSeconds = 60
    private var alarmTime: String? = null

    private val ticker = object : Runnable {
        override fun run() {
            val now = Date()
            val fmt = if (settings.use24HourClock) "HH:mm:ss" else "h:mm:ss a"
            timeView.text = SimpleDateFormat(fmt, Locale.getDefault()).format(now)
            dateView.text = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)

            if (swRunning) {
                swSeconds++
                swView.text = formatSec(swSeconds)
            }
            if (timerRunning && timerSeconds > 0) {
                timerSeconds--
                timerView.text = formatSec(timerSeconds)
                if (timerSeconds == 0) {
                    timerRunning = false
                    timerView.text = "00:00 (Done)"
                }
            }
            val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            if (alarmTime != null && alarmTime == hhmm) {
                alarmStatus.text = "Alarm ringing: $alarmTime"
            }
            handler.postDelayed(this, 1000L)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(EspUi.SURFACE)
        val pad = EspUi.dp(context, 14)
        setPadding(pad, pad, pad, pad)

        timeView = EspUi.makeLabel(context, "--:--:--", 32f, EspUi.INK, bold = true).apply { gravity = Gravity.CENTER }
        dateView = EspUi.makeLabel(context, "", 13f, EspUi.MUTED).apply { gravity = Gravity.CENTER }
        addView(timeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(dateView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = EspUi.dp(context, 16) })

        // Stopwatch
        addView(EspUi.makeLabel(context, "Stopwatch", 13f, accent, bold = true))
        swView = EspUi.makeLabel(context, "00:00", 20f, EspUi.INK, bold = true)
        addView(swView)
        val swRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        swRow.addView(EspUi.makeButton(context, "Start / Pause", accent = accent) { swRunning = !swRunning })
        swRow.addView(EspUi.makeButton(context, "Reset") { swRunning = false; swSeconds = 0; swView.text = "00:00" })
        addView(swRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = EspUi.dp(context, 14) })

        // Countdown timer
        addView(EspUi.makeLabel(context, "Countdown Timer (seconds)", 13f, accent, bold = true))
        val timerInput = EditText(context).apply {
            setText("60")
            setTextColor(EspUi.INK)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 6), EspUi.dp(context, 10), EspUi.dp(context, 6))
        }
        timerView = EspUi.makeLabel(context, formatSec(timerSeconds), 20f, EspUi.INK, bold = true)
        addView(timerInput)
        addView(timerView)
        val tRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        tRow.addView(EspUi.makeButton(context, "Start", primary = true, accent = accent) {
            if (!timerRunning) timerSeconds = timerInput.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 60
            timerRunning = true
        })
        tRow.addView(EspUi.makeButton(context, "Stop") { timerRunning = false })
        addView(tRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = EspUi.dp(context, 14) })

        // Alarm interface
        addView(EspUi.makeLabel(context, "Alarm (24h HH:mm)", 13f, accent, bold = true))
        val alarmInput = EditText(context).apply {
            hint = "07:30"
            setHintTextColor(EspUi.MUTED)
            setTextColor(EspUi.INK)
            background = EspUi.panelBg(EspUi.CANVAS, EspUi.BORDER, 6, context)
            setPadding(EspUi.dp(context, 10), EspUi.dp(context, 6), EspUi.dp(context, 10), EspUi.dp(context, 6))
        }
        alarmStatus = EspUi.makeLabel(context, "No alarm set", 12f, EspUi.MUTED)
        val aRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        aRow.addView(EspUi.makeButton(context, "Set") {
            val v = alarmInput.text.toString().trim()
            if (Regex("^\\d{2}:\\d{2}$").matches(v)) {
                alarmTime = v
                alarmStatus.text = "Alarm armed for $v"
            } else {
                alarmStatus.text = "Use HH:mm format (e.g. 07:30)"
            }
        })
        aRow.addView(EspUi.makeButton(context, "Clear") { alarmTime = null; alarmStatus.text = "No alarm set" })
        addView(alarmInput)
        addView(aRow)
        addView(alarmStatus)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(ticker)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    private fun formatSec(total: Int): String = String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}
