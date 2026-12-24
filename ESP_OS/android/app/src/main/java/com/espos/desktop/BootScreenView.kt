package com.espos.desktop

import android.content.Context
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.espos.app.R

class BootScreenView(context: Context, statusMessage: String) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(EspUi.CANVAS)
        val pad = EspUi.dp(context, 32)
        setPadding(pad, pad, pad, pad)

        val logo = ImageView(context).apply {
            setImageResource(R.drawable.ic_esp_logo)
            contentDescription = "ESP OS logo"
        }
        addView(logo, LayoutParams(EspUi.dp(context, 88), EspUi.dp(context, 88)))

        val title = EspUi.makeLabel(context, "ESP OS 1.0", 24f, EspUi.INK, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, EspUi.dp(context, 18), 0, EspUi.dp(context, 6))
        }
        addView(title, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        val sub = EspUi.makeLabel(context, statusMessage, 13f, EspUi.MUTED).apply {
            gravity = Gravity.CENTER
        }
        addView(sub, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        val bar = ProgressBar(context).apply {
            isIndeterminate = true
            setPadding(0, EspUi.dp(context, 24), 0, 0)
        }
        addView(bar, LayoutParams(EspUi.dp(context, 36), EspUi.dp(context, 60)))
    }
}
