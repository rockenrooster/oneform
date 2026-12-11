package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/**
 * One page (or the dock): children are placed on the half-cell lattice from their [LayoutParams] (PLAN 6.2). The
 * lattice is `2 * cols` by `2 * rows` units inside the padding. Also draws, behind the items, the drag's landing
 * outline (DESIGN 6) and edit mode's page outline and grid dots.
 */
class CellLayout(context: Context, cols: Int, rows: Int) : ViewGroup(context) {
    var cols = cols
        private set
    var rows = rows
        private set

    class LayoutParams(var x: Int, var y: Int, var w: Int, var h: Int) :
        ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    /** Where the dragged item will land, in units; [outlineInvalid] draws it in the danger colour. */
    var landingOutline: CellRect? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var outlineInvalid = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var dangerColor = 0xFFB3261E.toInt()

    /** Folder ring (DESIGN 4): a plate that scales in behind the target icon, bounds in this view's coordinates. */
    var folderRing: RectF? = null
        set(value) {
            field = value
            if (value == null) ringAnim?.cancel()
            invalidate()
        }
    var ringColor = Palette.withAlpha(Color.WHITE, 0.35f)
    private var ringProgress = 0f
    private var ringAnim: android.animation.ValueAnimator? = null

    fun showFolderRing(iconBounds: RectF) {
        folderRing = RectF(iconBounds)
        ringAnim?.cancel()
        ringAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dev.oneform.launcher.ui.Motion.FOLDER_RING_MS
            interpolator = dev.oneform.launcher.ui.Motion.EASE_OUT
            addUpdateListener { ringProgress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** Edit mode visuals, 0 to 1 (faded in and out with the transition). */
    var editProgress = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var halfCellDots = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    fun setGrid(cols: Int, rows: Int) {
        if (cols == this.cols && rows == this.rows) return
        this.cols = cols
        this.rows = rows
        requestLayout()
        invalidate()
    }

    val unitWidth: Float get() = (width - paddingLeft - paddingRight).toFloat() / (cols * 2)
    val unitHeight: Float get() = (height - paddingTop - paddingBottom).toFloat() / (rows * 2)

    fun addItem(view: View, x: Int, y: Int, w: Int, h: Int) {
        addView(view, LayoutParams(x, y, w, h))
    }

    /** The bounds of a unit rectangle in this view's coordinates. */
    fun cellBounds(r: CellRect, out: RectF) {
        val uw = unitWidth
        val uh = unitHeight
        out.set(
            paddingLeft + (r.x * uw).roundToInt().toFloat(), paddingTop + (r.y * uh).roundToInt().toFloat(),
            paddingLeft + ((r.x + r.w) * uw).roundToInt().toFloat(), paddingTop + ((r.y + r.h) * uh).roundToInt().toFloat(),
        )
    }

    override fun checkLayoutParams(p: ViewGroup.LayoutParams?) = p is LayoutParams
    override fun generateDefaultLayoutParams() = LayoutParams(0, 0, 2, 2)
    override fun shouldDelayChildPressedState() = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val uw = (w - paddingLeft - paddingRight).toFloat() / (cols * 2)
        val uh = (h - paddingTop - paddingBottom).toFloat() / (rows * 2)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val lp = child.layoutParams as LayoutParams
            child.measure(
                MeasureSpec.makeMeasureSpec(((lp.x + lp.w) * uw).roundToInt() - (lp.x * uw).roundToInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(((lp.y + lp.h) * uh).roundToInt() - (lp.y * uh).roundToInt(), MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val uw = unitWidth
        val uh = unitHeight
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val lp = child.layoutParams as LayoutParams
            val left = paddingLeft + (lp.x * uw).roundToInt()
            val top = paddingTop + (lp.y * uh).roundToInt()
            child.layout(left, top, left + child.measuredWidth, top + child.measuredHeight)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (editProgress > 0f) drawEditGrid(canvas)
        landingOutline?.let { drawLanding(canvas, it) }
        folderRing?.let { r ->
            val grow = 1.0f + 0.25f * ringProgress
            val half = r.width() * grow / 2f
            rect.set(r.centerX() - half, r.centerY() - half, r.centerX() + half, r.centerY() + half)
            fillPaint.color = Palette.withAlpha(ringColor, (ringColor ushr 24) / 255f * ringProgress)
            val rr = half * 2f * Dimens.ICON_CORNER_FRACTION
            canvas.drawRoundRect(rect, rr, rr, fillPaint)
        }
        super.dispatchDraw(canvas)
    }

    /** Page outline (mockup .pageout) and grid dots: cell corners 3 dp at 55%, half-cell points 2 dp at 28%. */
    private fun drawEditGrid(canvas: Canvas) {
        val a = editProgress
        val inset = -dp(6f)
        rect.set(paddingLeft + inset, paddingTop + inset, width - paddingRight - inset, height - paddingBottom - inset)
        fillPaint.color = Palette.withAlpha(Color.WHITE, 0.06f * a)
        canvas.drawRoundRect(rect, dp(24f), dp(24f), fillPaint)
        strokePaint.strokeWidth = dp(1.5f)
        strokePaint.color = Palette.withAlpha(Color.WHITE, 0.42f * a)
        canvas.drawRoundRect(rect, dp(24f), dp(24f), strokePaint)
        val uw = unitWidth
        val uh = unitHeight
        for (y in 0..rows * 2) for (x in 0..cols * 2) {
            val corner = x % 2 == 0 && y % 2 == 0
            if (!corner && !halfCellDots) continue
            fillPaint.color = Palette.withAlpha(Color.WHITE, (if (corner) 0.55f else 0.28f) * a)
            canvas.drawCircle(paddingLeft + x * uw, paddingTop + y * uh, dp(if (corner) 1.5f else 1f), fillPaint)
        }
    }

    /** DESIGN 6: white 40% stroke 2, fill white 12%, r-lg; inset like a widget (8 dp). */
    private fun drawLanding(canvas: Canvas, r: CellRect) {
        cellBounds(r, rect)
        val inset = dp(4f)
        rect.inset(inset, inset)
        val radius = dp(Dimens.R_LG)
        fillPaint.color = Palette.withAlpha(Color.WHITE, 0.12f)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.strokeWidth = dp(2f)
        strokePaint.color = if (outlineInvalid) dangerColor else Palette.withAlpha(Color.WHITE, 0.40f)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }
}
