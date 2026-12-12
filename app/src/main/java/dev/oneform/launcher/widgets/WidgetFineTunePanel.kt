package dev.oneform.launcher.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.oneform.launcher.R
import dev.oneform.launcher.core.grid.WidgetInsets
import dev.oneform.launcher.core.grid.WidgetInsets.Edge
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.GlyphDrawable.Glyph
import dev.oneform.launcher.ui.Haptics
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import dev.oneform.launcher.ui.dpi

/**
 * The resize frame's fine-tune panel (owner request after rc2): one edge or all of them, then 1 dp steps with
 * "-" and "+" (hold to repeat), the widget's exact size, Reset. "+" makes the widget bigger on that side, up to filling
 * its cell area; "-" smaller, down to 32 dp of content. Rows follow the edit tray's controls (DESIGN 2.7 states,
 * 48 dp targets).
 */
@SuppressLint("ViewConstructor")
class WidgetFineTunePanel(context: Context, private val host: Host) : LinearLayout(context) {
    interface Host {
        fun selectEdge(edge: Edge?)
        fun step(delta: Int)
        fun reset()
    }

    private var palette = Palette.harbor(false)
    private val title = TextView(context)
    private val reset = TextView(context)
    private val chips = LinkedHashMap<Edge?, TextView>()
    private val value = TextView(context)
    private val size = TextView(context)
    private val minus: ImageView
    private val plus: ImageView
    private var selected: Edge? = null

    init {
        orientation = VERTICAL
        isClickable = true   // taps on the panel never reach the frame behind it (which closes on outside taps)
        setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f))
        elevation = dp(6f)

        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        title.apply {
            setText(R.string.fine_tune)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        header.addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        reset.apply {
            setText(R.string.fine_tune_reset)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            minHeight = dpi(Dimens.MIN_TOUCH)
            minWidth = dpi(64f)
            setPadding(dpi(16f), 0, dpi(16f), 0)
            isFocusable = true
            setOnClickListener { host.reset(); Haptics.tick(this) }
        }
        header.addView(reset)
        addView(header)

        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        for ((edge, label) in listOf(null to R.string.fine_tune_all, Edge.LEFT to R.string.fine_tune_left,
            Edge.TOP to R.string.fine_tune_top, Edge.RIGHT to R.string.fine_tune_right, Edge.BOTTOM to R.string.fine_tune_bottom)) {
            val chip = TextView(context).apply {
                setText(label)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL + 1f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                minHeight = dpi(40f)
                isFocusable = true
                setOnClickListener { host.selectEdge(edge) }
            }
            chips[edge] = chip
            row.addView(chip, LayoutParams(0, dpi(40f), 1f).apply { setMargins(dpi(2f), dpi(4f), dpi(2f), dpi(4f)) })
        }
        addView(row)

        val steps = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        minus = repeatButton(Glyph.MINUS, R.string.fine_tune_smaller, -1)
        plus = repeatButton(Glyph.PLUS, R.string.fine_tune_larger, 1)
        value.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.TITLE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        size.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL + 1f)
            fontFeatureSettings = "tnum"
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        steps.addView(minus)
        steps.addView(value, LayoutParams(dpi(72f), LayoutParams.WRAP_CONTENT))
        steps.addView(plus)
        steps.addView(size, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(steps)
        applyPalette(palette)
    }

    /** "-" and "+": a tap is one step; held, steps repeat after 400 ms every 50 ms (one tick of haptics each). */
    @SuppressLint("ClickableViewAccessibility")
    private fun repeatButton(glyph: Glyph, description: Int, delta: Int) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = context.getString(description)
        isFocusable = true
        layoutParams = LayoutParams(dpi(Dimens.MIN_TOUCH), dpi(Dimens.MIN_TOUCH))
        setOnClickListener { host.step(delta); Haptics.tick(this) }
        var repeating = false
        val tick = object : Runnable {
            override fun run() {
                repeating = true
                host.step(delta)
                Haptics.tick(this@apply)
                postDelayed(this, 50)
            }
        }
        setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { repeating = false; v.postDelayed(tick, 400) }
                MotionEvent.ACTION_MOVE -> if (ev.x < 0 || ev.y < 0 || ev.x > v.width || ev.y > v.height) v.removeCallbacks(tick)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(tick)
                    if (repeating) {
                        repeating = false
                        v.isPressed = false
                        return@setOnTouchListener true   // the hold already stepped: no extra click
                    }
                }
            }
            false
        }
    }

    fun applyPalette(p: Palette) {
        palette = p
        background = GradientDrawable().apply { setColor(p.surfaceContainerHigh); cornerRadius = dp(Dimens.R_LG) }
        title.setTextColor(p.onSurface)
        reset.setTextColor(p.accent)
        reset.background = StateLayerDrawable(dp(20f), 0, p.accent, p.onSurface, dp(Dimens.RING), pressedAlpha = 0.16f)
        value.setTextColor(p.onSurface)
        size.setTextColor(p.onSurfaceVariant)
        for (b in listOf(minus, plus)) {
            b.setImageDrawable(GlyphDrawable(if (b === minus) Glyph.MINUS else Glyph.PLUS, dpi(20f), p.onSurface))
            b.background = StateLayerDrawable(dp(24f), p.surfaceContainer, p.onSurface, p.accent, dp(Dimens.RING), pressedAlpha = 0.16f)
        }
        styleChips()
    }

    private fun styleChips() {
        for ((edge, chip) in chips) {
            val on = edge == selected
            chip.isSelected = on
            chip.setTextColor(if (on) palette.onAccentContainer else palette.onSurfaceVariant)
            chip.background = StateLayerDrawable(
                dp(Dimens.R_SM), if (on) palette.accentContainer else palette.surfaceContainer,
                if (on) palette.onAccentContainer else palette.onSurface, palette.accent, dp(Dimens.RING), pressedAlpha = 0.16f,
            )
        }
    }

    /** The state to show: which edge, the margins, the widget's visible size in dp. */
    fun show(edge: Edge?, insets: WidgetInsets, widthDp: Int, heightDp: Int) {
        if (edge != selected) {
            selected = edge
            styleChips()
        }
        val growth = if (edge != null) insets.growth(edge) else Edge.values().map { insets.growth(it) }.distinct().singleOrNull()
        value.text = when {
            growth == null -> context.getString(R.string.fine_tune_mixed)
            growth > 0 -> "+$growth dp"
            growth < 0 -> "−${-growth} dp"
            else -> "0 dp"
        }
        size.text = context.getString(R.string.fine_tune_size, widthDp, heightDp)
        reset.isEnabled = !insets.isDefault
        reset.alpha = if (insets.isDefault) 0.38f else 1f
    }
}
