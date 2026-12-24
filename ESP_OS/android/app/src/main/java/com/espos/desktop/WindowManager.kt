package com.espos.desktop

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.espos.core.EspAppId

class EspWindow(
    val appId: EspAppId,
    val container: FrameLayout,
    var minimized: Boolean = false
)

class EspWindowManager(
    private val context: Context,
    private val workspace: FrameLayout,
    private val isTabletLayout: () -> Boolean,
    private val onStateChanged: () -> Unit
) {
    private val windows = mutableListOf<EspWindow>()
    private var focusedId: EspAppId? = null

    fun openWindows(): List<EspWindow> = windows.toList()
    fun activeApp(): EspAppId? = focusedId

    fun openOrFocus(appId: EspAppId, contentFactory: () -> View, accent: Int) {
        val existing = windows.find { it.appId == appId }
        if (existing != null) {
            existing.minimized = false
            existing.container.visibility = View.VISIBLE
            existing.container.bringToFront()
            focusedId = appId
            onStateChanged()
            return
        }

        val frame = buildWindowFrame(appId, contentFactory(), accent)
        val tablet = isTabletLayout()
        val lp = if (tablet) {
            val offset = (windows.size % 4) * EspUi.dp(context, 20)
            FrameLayout.LayoutParams(
                (workspace.width * 0.72f).toInt().coerceAtLeast(EspUi.dp(context, 420)),
                (workspace.height * 0.80f).toInt().coerceAtLeast(EspUi.dp(context, 320))
            ).apply {
                leftMargin = EspUi.dp(context, 28) + offset
                topMargin = EspUi.dp(context, 20) + offset
            }
        } else {
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        val win = EspWindow(appId, frame, false)
        windows.add(win)
        workspace.addView(frame, lp)
        focusedId = appId
        onStateChanged()
    }

    fun minimize(appId: EspAppId) {
        val win = windows.find { it.appId == appId } ?: return
        win.minimized = true
        win.container.visibility = View.GONE
        focusedId = windows.lastOrNull { !it.minimized }?.appId
        onStateChanged()
    }

    fun close(appId: EspAppId) {
        val win = windows.find { it.appId == appId } ?: return
        workspace.removeView(win.container)
        windows.remove(win)
        focusedId = windows.lastOrNull { !it.minimized }?.appId
        onStateChanged()
    }

    fun handleBack(): Boolean {
        val current = focusedId ?: return false
        minimize(current)
        return true
    }

    fun applyLayoutMode() {
        val tablet = isTabletLayout()
        windows.forEachIndexed { idx, win ->
            val lp = win.container.layoutParams as? FrameLayout.LayoutParams ?: return@forEachIndexed
            if (tablet) {
                val offset = (idx % 4) * EspUi.dp(context, 20)
                lp.width = (workspace.width * 0.72f).toInt().coerceAtLeast(EspUi.dp(context, 420))
                lp.height = (workspace.height * 0.80f).toInt().coerceAtLeast(EspUi.dp(context, 320))
                lp.leftMargin = EspUi.dp(context, 28) + offset
                lp.topMargin = EspUi.dp(context, 20) + offset
            } else {
                lp.width = FrameLayout.LayoutParams.MATCH_PARENT
                lp.height = FrameLayout.LayoutParams.MATCH_PARENT
                lp.leftMargin = 0
                lp.topMargin = 0
            }
            win.container.layoutParams = lp
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildWindowFrame(appId: EspAppId, content: View, accent: Int): FrameLayout {
        val root = FrameLayout(context).apply {
            background = EspUi.panelBg(EspUi.SURFACE, EspUi.BORDER, 8, context)
            setOnClickListener {
                bringToFront()
                focusedId = appId
                onStateChanged()
            }
        }

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(EspUi.RAISED)
            setPadding(EspUi.dp(context, 12), EspUi.dp(context, 6), EspUi.dp(context, 6), EspUi.dp(context, 6))
        }

        val titleText = EspUi.makeLabel(context, appId.title, 13f, EspUi.INK, bold = true)
        titleBar.addView(titleText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val minBtn = TextView(context).apply {
            text = "  —  "
            textSize = 14f
            setTextColor(EspUi.MUTED)
            setPadding(EspUi.dp(context, 8), EspUi.dp(context, 6), EspUi.dp(context, 8), EspUi.dp(context, 6))
            setOnClickListener { minimize(appId) }
        }
        val closeBtn = TextView(context).apply {
            text = "  ✕  "
            textSize = 14f
            setTextColor(EspUi.ERR)
            setPadding(EspUi.dp(context, 8), EspUi.dp(context, 6), EspUi.dp(context, 8), EspUi.dp(context, 6))
            setOnClickListener { close(appId) }
        }
        titleBar.addView(minBtn)
        titleBar.addView(closeBtn)

        // Allow dragging floating windows on tablets
        var dX = 0f
        var dY = 0f
        titleBar.setOnTouchListener { _, event ->
            if (!isTabletLayout()) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    root.bringToFront()
                    focusedId = appId
                    dX = root.x - event.rawX
                    dY = root.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    root.x = (event.rawX + dX).coerceIn(0f, (workspace.width - root.width / 3).coerceAtLeast(0).toFloat())
                    root.y = (event.rawY + dY).coerceIn(0f, (workspace.height - EspUi.dp(context, 48)).coerceAtLeast(0).toFloat())
                    true
                }
                else -> false
            }
        }

        val divider = View(context).apply { setBackgroundColor(accent) }
        col.addView(titleBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        col.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, EspUi.dp(context, 1).coerceAtLeast(1)))
        col.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return root
    }
}
