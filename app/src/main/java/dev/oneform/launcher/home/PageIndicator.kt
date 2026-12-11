package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp
import kotlin.math.abs

/**
 * Page dots (DESIGN 2.3): 6 dp dots 6 dp apart, the current page a 16 x 6 pill. Not interactive. The pill follows the
 * scroll position: each dot's width is interpolated by its distance from [position].
 */
class PageIndicator(context: Context) : View(context) {
    var pageCount = 1
        set(value) {
            field = value
            invalidate()
        }
    var position = 0f
        set(value) {
            field = value
            invalidate()
        }
    private var darkText = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setDarkText(dark: Boolean) {
        darkText = dark
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (pageCount <= 1) return
        val dot = dp(Dimens.DOT)
        val gap = dp(Dimens.DOT_GAP)
        val extra = dp(Dimens.DOT_ACTIVE_W) - dot
        val total = pageCount * dot + (pageCount - 1) * gap + extra
        var x = (width - total) / 2f
        val cy = height / 2f
        val base = if (darkText) Color.BLACK else Color.WHITE
        for (i in 0 until pageCount) {
            val near = (1f - abs(position - i)).coerceIn(0f, 1f)
            val w = dot + extra * near
            paint.color = Palette.withAlpha(base, if (darkText) 0.35f + 0.45f * near else 0.55f + 0.45f * near)
            rect.set(x, cy - dot / 2f, x + w, cy + dot / 2f)
            canvas.drawRoundRect(rect, dot / 2f, dot / 2f, paint)
            x += w + gap
        }
    }
}
