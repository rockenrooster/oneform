package dev.oneform.launcher.widgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import dev.oneform.launcher.R
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.core.grid.Occupancy
import dev.oneform.launcher.core.grid.WidgetSpans
import dev.oneform.launcher.home.CellLayout
import dev.oneform.launcher.home.DragLayer
import dev.oneform.launcher.model.WidgetItem
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Haptics
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Widget resize (DESIGN 7, mockup F03): an `accent` frame with four round handles (20 visible, 48 touch) at the edge
 * midpoints and a size chip above ("3 x 2", "3.5 x 2" with subgrid). Handles snap to cells or half cells and stop at
 * the provider's limits and at neighbours; other items never move. The content re-lays out at each snap. A tap outside
 * (or Back) finishes.
 */
class WidgetResizeFrame(context: Context, private val dragLayer: DragLayer, private val host: Host) : View(context) {
    interface Host {
        fun cellOf(item: WidgetItem): CellLayout?
        /** Everything else on the widget's page. */
        fun others(item: WidgetItem): List<CellRect>
        val step: Int
        fun limits(item: WidgetItem): WidgetSpans.Spans?
        /** Live: re-lay out the widget at [r] (no write). */
        fun preview(item: WidgetItem, r: CellRect)
        fun commit(item: WidgetItem, r: CellRect)
        fun onClosed()
    }

    private enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

    private var item: WidgetItem? = null
    private var rect = CellRect(0, 0, 2, 2)
    private var start = rect
    private var active: Edge? = null
    private var palette = Palette.harbor(false)
    private val frame = RectF()
    private val tmp = RectF()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = context.dp(2f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(12f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    val isOpen: Boolean get() = item != null

    init {
        visibility = GONE
        contentDescription = context.getString(R.string.widget_resize)
    }

    fun applyPalette(p: Palette) {
        palette = p
        invalidate()
    }

    fun open(w: WidgetItem) {
        item = w
        rect = w.rect
        start = rect
        visibility = VISIBLE
        bringToFront()
        invalidate()
    }

    fun close() {
        val w = item ?: return
        item = null
        visibility = GONE
        if (rect != start) host.commit(w, rect)
        host.onClosed()
    }

    private fun frameRect(out: RectF): Boolean {
        val w = item ?: return false
        val cell = host.cellOf(w) ?: return false
        cell.cellBounds(rect, out)
        val inset = context.dp(8f)
        out.inset(inset, inset)
        dragLayer.mapFromDescendant(cell, out)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (!frameRect(frame)) return
        val r = context.dp(Dimens.R_LG)
        stroke.color = palette.accent
        canvas.drawRoundRect(frame, r, r, stroke)
        for (e in Edge.values()) {
            val (cx, cy) = handle(e)
            val big = e == active
            val radius = context.dp(if (big) 13f else 10f)
            fill.color = if (big) palette.accent else palette.surface
            canvas.drawCircle(cx, cy, radius, fill)
            stroke.color = if (big) palette.surface else palette.accent
            canvas.drawCircle(cx, cy, radius, stroke)
        }
        val step = host.step
        fun fmt(units: Int) = if (units % 2 == 0 || step == 2) (units / 2).toString() else "${units / 2}.5"
        val label = context.getString(R.string.widget_size_text, fmt(rect.w), fmt(rect.h))
        val tw = text.measureText(label)
        val ch = context.dp(24f)
        tmp.set(frame.left + context.dp(10f), frame.top - ch / 2f, frame.left + context.dp(10f) + tw + context.dp(20f), frame.top + ch / 2f)
        fill.color = palette.accent
        canvas.drawRoundRect(tmp, ch / 2f, ch / 2f, fill)
        text.color = palette.onAccent
        val fm = text.fontMetrics
        canvas.drawText(label, tmp.left + context.dp(10f), tmp.centerY() - (fm.ascent + fm.descent) / 2f, text)
    }

    private fun handle(e: Edge): Pair<Float, Float> = when (e) {
        Edge.LEFT -> frame.left to frame.centerY()
        Edge.RIGHT -> frame.right to frame.centerY()
        Edge.TOP -> frame.centerX() to frame.top
        Edge.BOTTOM -> frame.centerX() to frame.bottom
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val w = item ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                frameRect(frame)
                val target = context.dp(24f)
                active = Edge.values().firstOrNull { e -> handle(e).let { (x, y) -> abs(ev.x - x) <= target && abs(ev.y - y) <= target } }
                if (active == null) close() else invalidate()
            }
            MotionEvent.ACTION_MOVE -> active?.let { resizeTo(w, it, ev.x, ev.y) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = null
                invalidate()
            }
        }
        return true
    }

    private fun resizeTo(w: WidgetItem, edge: Edge, x: Float, y: Float) {
        val cell = host.cellOf(w) ?: return
        val pt = floatArrayOf(x, y)
        dragLayer.mapToDescendant(cell, pt)
        val step = host.step
        val ux = (((pt[0] - cell.paddingLeft) / cell.unitWidth) / step).roundToInt() * step
        val uy = (((pt[1] - cell.paddingTop) / cell.unitHeight) / step).roundToInt() * step
        val lim = host.limits(w) ?: return
        var l = rect.x
        var t = rect.y
        var r = rect.right
        var b = rect.bottom
        when (edge) {
            Edge.LEFT -> l = ux.coerceIn(maxOf(0, r - lim.maxW), r - lim.minW)
            Edge.RIGHT -> r = ux.coerceIn(l + lim.minW, minOf(cell.cols * 2, l + lim.maxW))
            Edge.TOP -> t = uy.coerceIn(maxOf(0, b - lim.maxH), b - lim.minH)
            Edge.BOTTOM -> b = uy.coerceIn(t + lim.minH, minOf(cell.rows * 2, t + lim.maxH))
        }
        val next = CellRect(l, t, r - l, b - t)
        if (next == rect) return
        val occ = Occupancy.of(cell.cols * 2, cell.rows * 2, host.others(w))
        if (!occ.isFree(next)) return   // stops at neighbours
        rect = next
        host.preview(w, next)
        Haptics.tick(this)
        invalidate()
    }
}
