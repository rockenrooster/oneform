package dev.oneform.launcher.home

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/**
 * One page (or the dock): children are placed on the half-cell lattice from their [LayoutParams] (PLAN 6.2). The
 * lattice is `2 * cols` by `2 * rows` units inside the padding.
 */
class CellLayout(context: Context, cols: Int, rows: Int) : ViewGroup(context) {
    var cols = cols
        private set
    var rows = rows
        private set

    class LayoutParams(var x: Int, var y: Int, var w: Int, var h: Int) :
        ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    fun setGrid(cols: Int, rows: Int) {
        if (cols == this.cols && rows == this.rows) return
        this.cols = cols
        this.rows = rows
        requestLayout()
    }

    val unitWidth: Float get() = (width - paddingLeft - paddingRight).toFloat() / (cols * 2)
    val unitHeight: Float get() = (height - paddingTop - paddingBottom).toFloat() / (rows * 2)

    fun addItem(view: View, x: Int, y: Int, w: Int, h: Int) {
        addView(view, LayoutParams(x, y, w, h))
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
}
