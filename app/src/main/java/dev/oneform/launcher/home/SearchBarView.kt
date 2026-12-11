package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import dev.oneform.launcher.R
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.dp

/**
 * "Search apps" bar, drawn in code. [Style.PILL]: the dock search pill on the wallpaper (DESIGN 3: 48 high, full
 * radius, `surface` at 80%). [Style.FIELD]: the drawer's search field (`surface-container-high`, with an overflow
 * button). Phase 06 turns the field into a real text input.
 */
class SearchBarView(context: Context, private val barStyle: Style) : View(context) {
    enum class Style { PILL, FIELD }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textSize = dp(if (barStyle == Style.PILL) 15f else 16f)
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hint = context.getString(R.string.search_apps)
    private var stateBackground: StateLayerDrawable? = null

    init {
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false   // StateLayerDrawable draws the focus ring
        contentDescription = hint
    }

    fun applyPalette(palette: Palette) {
        val fill = when (barStyle) {
            Style.PILL -> Palette.withAlpha(palette.surface, 0.80f)
            Style.FIELD -> palette.surfaceContainerHigh
        }
        val bg = StateLayerDrawable(
            radius = dp(Dimens.R_XL * 2), fill = fill, stateColor = palette.onSurface,
            ringColor = palette.accent, ringWidth = dp(Dimens.RING),
        )
        stateBackground = bg
        setBackground(bg)
        textPaint.color = palette.onSurfaceVariant
        glyphPaint.color = palette.onSurfaceVariant
        dotPaint.color = palette.onSurfaceVariant
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val glyph = dp(24f)
        val left = dp(16f)
        val top = (height - glyph) / 2f
        // Magnifier: a 24 dp glyph, stroke 1.8 (mockup svg.u).
        val s = glyph / 24f
        canvas.drawCircle(left + 10.5f * s, top + 10.5f * s, 6.5f * s, glyphPaint)
        canvas.drawLine(left + 15.5f * s, top + 15.5f * s, left + 20f * s, top + 20f * s, glyphPaint)

        val fm = textPaint.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(hint, left + glyph + dp(12f), baseline, textPaint)

        if (barStyle == Style.FIELD) {
            // Overflow button glyph (three dots) at the end; the menu itself comes in phase 06.
            val cx = width - dp(12f) - glyph / 2f
            val r = dp(1.8f)
            for (i in -1..1) canvas.drawCircle(cx, height / 2f + i * dp(6f), r, dotPaint)
        }
    }
}
