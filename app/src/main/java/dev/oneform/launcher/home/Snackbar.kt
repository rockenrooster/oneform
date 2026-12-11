package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import dev.oneform.launcher.ui.dpi

/**
 * One snackbar (DESIGN 3): inverse colours, an optional action, 5 s or the accessibility timeout if longer. Slides
 * up 16 dp with a fade (in 180 ms `ease-out`, out 120 ms). Placed by its parent above the navigation inset + 16.
 */
class Snackbar(context: Context) : LinearLayout(context) {
    private val message = TextView(context)
    private val action = TextView(context)
    private var onAction: (() -> Unit)? = null
    private val hideTask = Runnable { dismiss() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dpi(48f)
        setPadding(dpi(16f), dpi(6f), dpi(8f), dpi(6f))
        visibility = View.GONE
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
        addView(message, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
        action.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        action.gravity = Gravity.CENTER
        action.minHeight = dpi(Dimens.MIN_TOUCH)
        action.minWidth = dpi(Dimens.MIN_TOUCH)
        action.setPadding(dpi(12f), 0, dpi(12f), 0)
        action.isFocusable = true
        action.setOnClickListener {
            val a = onAction
            dismiss()
            a?.invoke()
        }
        addView(action, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun applyPalette(p: Palette) {
        background = GradientDrawable().apply {
            setColor(p.onSurface)
            cornerRadius = dp(Dimens.R_MD)
        }
        message.setTextColor(p.surface)
        // The action uses the accent-container tone, readable on the inverse surface.
        action.setTextColor(if (p.dark) p.accent else p.accentContainer)
        action.background = StateLayerDrawable(
            dp(Dimens.R_SM), 0, p.surface, p.accentContainer, dp(Dimens.RING),
        )
    }

    fun show(text: CharSequence, actionText: CharSequence? = null, onAction: (() -> Unit)? = null) {
        removeCallbacks(hideTask)
        message.text = text
        this.onAction = onAction
        action.text = actionText ?: ""
        action.visibility = if (actionText != null) View.VISIBLE else View.GONE
        visibility = View.VISIBLE
        bringToFront()   // above edit mode's tray and the drop-target bar
        alpha = 0f
        translationY = dp(16f)
        animate().alpha(1f).translationY(0f).setDuration(Motion.SNACKBAR_IN_MS).setInterpolator(Motion.EASE_OUT)
            .withEndAction(null).start()
        announceForAccessibility(text)
        val am = context.getSystemService(AccessibilityManager::class.java)
        val timeout = am.getRecommendedTimeoutMillis(
            Motion.SNACKBAR_MS.toInt(),
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS,
        ).toLong()
        postDelayed(hideTask, maxOf(timeout, Motion.SNACKBAR_MS))
    }

    fun dismiss() {
        removeCallbacks(hideTask)
        if (visibility != View.VISIBLE) return
        animate().alpha(0f).translationY(dp(16f)).setDuration(Motion.SNACKBAR_OUT_MS)
            .withEndAction { visibility = View.GONE }.start()
    }
}
