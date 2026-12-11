package dev.oneform.launcher.drag

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import dev.oneform.launcher.R
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp

/**
 * Drop targets during a drag (DESIGN 6): a panel that slides down from the top (status inset + 72 high,
 * `surface-container` at 97%, bottom radius 24) with Remove and, for user apps, Uninstall; each 60 high with icon and
 * label. The hovered target fills (`danger` for Uninstall).
 */
class DropTargetBar(context: Context) : View(context) {
    enum class Target { REMOVE, UNINSTALL }

    private var palette = Palette.harbor(false)
    private var topInset = 0
    var showRemove = true
    var showUninstall = false
    var hovered: Target? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = dp(TypeScale.BODY)
    }
    private val path = Path()
    private val rect = RectF()
    private val removeRect = RectF()
    private val uninstallRect = RectF()
    private val removeLabel = context.getString(R.string.drop_remove)
    private val uninstallLabel = context.getString(R.string.drop_uninstall)

    init {
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(p: Palette) {
        palette = p
        invalidate()
    }

    fun setTopInset(inset: Int) {
        topInset = inset
        requestLayout()
    }

    val barHeight: Int get() = topInset + dp(72f).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), barHeight)
    }

    fun show() {
        if (visibility == VISIBLE && translationY == 0f) return
        visibility = VISIBLE
        translationY = -barHeight.toFloat()
        animate().translationY(0f).setDuration(Motion.TARGET_BAR_MS).setInterpolator(Motion.EASE_OUT).start()
    }

    fun hide() {
        hovered = null
        animate().translationY(-barHeight.toFloat()).setDuration(Motion.TARGET_BAR_MS)
            .setInterpolator(Motion.EASE_IN).withEndAction { visibility = INVISIBLE }.start()
    }

    /** The target under ([x], [y]) in this view's parent coordinates, or null. */
    fun hit(x: Float, y: Float): Target? {
        // The workspace shrinks below the panel during a drag (HomeContent.setDragShrink), so the whole panel is hot.
        if (visibility != VISIBLE || y > barHeight) return null
        return when {
            showRemove && showUninstall -> if (x < width / 2f) Target.REMOVE else Target.UNINSTALL
            showRemove -> Target.REMOVE
            showUninstall -> Target.UNINSTALL
            else -> null
        }
    }

    private fun layoutTargets() {
        val side = dp(16f)
        val gap = dp(8f)
        val h = dp(60f)
        val top = topInset + (dp(72f) - h) / 2f
        val both = showRemove && showUninstall
        if (both) {
            val w = (width - 2 * side - gap) / 2f
            removeRect.set(side, top, side + w, top + h)
            uninstallRect.set(side + w + gap, top, width - side, top + h)
        } else {
            val w = width / 2f
            val r = RectF((width - w) / 2f, top, (width + w) / 2f, top + h)
            if (showRemove) removeRect.set(r) else uninstallRect.set(r)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val r = dp(24f)
        panelPaint.color = Palette.withAlpha(palette.surfaceContainer, 0.97f)
        rect.set(0f, -r, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, panelPaint)
        layoutTargets()
        if (showRemove) drawTarget(canvas, removeRect, removeLabel, hovered == Target.REMOVE, danger = false)
        if (showUninstall) drawTarget(canvas, uninstallRect, uninstallLabel, hovered == Target.UNINSTALL, danger = true)
    }

    private fun drawTarget(canvas: Canvas, box: RectF, label: String, hot: Boolean, danger: Boolean) {
        val fg = when {
            hot && danger -> palette.onDanger
            hot -> palette.onAccentContainer
            else -> palette.onSurface
        }
        if (hot) {
            fillPaint.color = if (danger) palette.danger else palette.accentContainer
            val rr = dp(Dimens.R_LG)
            canvas.drawRoundRect(box, rr, rr, fillPaint)
        }
        strokePaint.color = fg
        textPaint.color = fg
        val glyph = dp(24f)
        val textW = textPaint.measureText(label)
        val total = glyph + dp(8f) + textW
        val gx = box.centerX() - total / 2f
        val gy = box.centerY() - glyph / 2f
        val s = glyph / 24f
        path.reset()
        if (danger) {
            // Trash can: lid, handle, body.
            path.moveTo(gx + 4 * s, gy + 7 * s); path.lineTo(gx + 20 * s, gy + 7 * s)
            path.moveTo(gx + 9 * s, gy + 7 * s); path.lineTo(gx + 9 * s, gy + 4 * s)
            path.lineTo(gx + 15 * s, gy + 4 * s); path.lineTo(gx + 15 * s, gy + 7 * s)
            path.moveTo(gx + 6 * s, gy + 7 * s); path.lineTo(gx + 7 * s, gy + 20 * s)
            path.lineTo(gx + 17 * s, gy + 20 * s); path.lineTo(gx + 18 * s, gy + 7 * s)
        } else {
            // Cross.
            path.moveTo(gx + 6 * s, gy + 6 * s); path.lineTo(gx + 18 * s, gy + 18 * s)
            path.moveTo(gx + 18 * s, gy + 6 * s); path.lineTo(gx + 6 * s, gy + 18 * s)
        }
        canvas.drawPath(path, strokePaint)
        val fm = textPaint.fontMetrics
        canvas.drawText(label, gx + glyph + dp(8f), box.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
    }
}
