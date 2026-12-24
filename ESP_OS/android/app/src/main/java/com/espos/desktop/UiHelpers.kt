package com.espos.desktop

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.TextView

object EspUi {
    val CANVAS = Color.parseColor("#060E1A")
    val SURFACE = Color.parseColor("#0B1626")
    val RAISED = Color.parseColor("#102035")
    val BORDER = Color.parseColor("#24344D")
    val CYAN = Color.parseColor("#22D3EE")
    val BLUE = Color.parseColor("#38BDF8")
    val INK = Color.parseColor("#E2E8F0")
    val MUTED = Color.parseColor("#94A3B8")
    val OK = Color.parseColor("#34D399")
    val WARN = Color.parseColor("#FBBF24")
    val ERR = Color.parseColor("#F87171")

    fun accentFor(name: String): Int = when (name) {
        "Sky Blue" -> BLUE
        "Emerald" -> OK
        else -> CYAN
    }

    fun dp(ctx: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), ctx.resources.displayMetrics).toInt()

    fun panelBg(fill: Int, stroke: Int = BORDER, radiusDp: Int = 8, ctx: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setStroke(dp(ctx, 1).coerceAtLeast(1), stroke)
        }

    fun makeButton(ctx: Context, label: String, primary: Boolean = false, accent: Int = CYAN, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            setTextColor(if (primary) CANVAS else INK)
            background = panelBg(if (primary) accent else RAISED, if (primary) accent else BORDER, 6, ctx)
            setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
            minimumHeight = dp(ctx, 40)
            setOnClickListener { onClick() }
        }

    fun makeLabel(ctx: Context, textStr: String, sizeSp: Float = 13f, color: Int = INK, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = textStr
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
}
