package dev.oneform.launcher.ui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt

/**
 * Background with the interaction states of DESIGN 2.7 for rows, pills, fields and buttons: an optional base fill,
 * a state overlay (pressed [pressedAlpha], hover [hoverAlpha]) and a focus ring inside the bounds. Pressed shows
 * at once and fades out in 150 ms.
 *
 * [radius] is in px; use a large value for a pill.
 */
class StateLayerDrawable(
    private val radius: Float,
    @ColorInt fill: Int,
    @ColorInt stateColor: Int,
    @ColorInt ringColor: Int,
    private val ringWidth: Float,
    private val pressedAlpha: Float = 0.12f,
    private val hoverAlpha: Float = 0.08f,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val statePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ringWidth
        color = ringColor
    }
    private var stateColor = stateColor
    private val rect = RectF()
    private var pressedLevel = 0f
    private var hovered = false
    private var focused = false
    private var pressed = false
    private var fade: ValueAnimator? = null

    fun setColors(@ColorInt fill: Int, @ColorInt stateColor: Int, @ColorInt ringColor: Int) {
        fillPaint.color = fill
        this.stateColor = stateColor
        ringPaint.color = ringColor
        invalidateSelf()
    }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val nowPressed = android.R.attr.state_pressed in state
        val nowHovered = android.R.attr.state_hovered in state
        val nowFocused = android.R.attr.state_focused in state
        val changed = nowPressed != pressed || nowHovered != hovered || nowFocused != focused
        if (nowPressed != pressed) {
            fade?.cancel()
            if (nowPressed) {
                pressedLevel = 1f
            } else {
                fade = ValueAnimator.ofFloat(pressedLevel, 0f).apply {
                    duration = Motion.PRESS_OUT_MS
                    addUpdateListener { pressedLevel = it.animatedValue as Float; invalidateSelf() }
                    start()
                }
            }
        }
        pressed = nowPressed
        hovered = nowHovered
        focused = nowFocused
        if (changed) invalidateSelf()
        return changed
    }

    override fun draw(canvas: Canvas) {
        rect.set(bounds)
        val r = minOf(radius, rect.height() / 2f, rect.width() / 2f)
        if (fillPaint.alpha != 0) canvas.drawRoundRect(rect, r, r, fillPaint)
        val overlay = maxOf(pressedLevel * pressedAlpha, if (hovered) hoverAlpha else 0f)
        if (overlay > 0f) {
            statePaint.color = Palette.withAlpha(stateColor, overlay * (stateColor ushr 24) / 255f)
            canvas.drawRoundRect(rect, r, r, statePaint)
        }
        if (focused) {
            val inset = ringWidth / 2f
            rect.inset(inset, inset)
            val rr = (r - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, rr, rr, ringPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
