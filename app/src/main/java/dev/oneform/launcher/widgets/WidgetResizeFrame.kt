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
import dev.oneform.launcher.core.grid.WidgetInsets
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
 *
 * Fine-tune (owner request after rc2): a panel under the widget moves one edge (tap its handle, or a chip) or all of
 * them in 1 dp steps inside the cell area ([WidgetInsets]); the frame follows the widget's real edges. Changes apply at
 * once and are saved half a second after the last step, or when the frame closes.
 */
class WidgetResizeFrame(context: Context, private val dragLayer: DragLayer, private val host: Host) : View(context) {
    interface Host {
        fun cellOf(item: WidgetItem): CellLayout?
        /** Everything else on the widget's page. */
        fun others(item: WidgetItem): List<CellRect>
        val step: Int
        fun limits(item: WidgetItem): WidgetSpans.Spans?
        /** Live: re-lay out the widget at [r] with [insets] (no write). */
        fun preview(item: WidgetItem, r: CellRect, insets: WidgetInsets)
        fun commit(item: WidgetItem, r: CellRect)
        fun commitInsets(item: WidgetItem, insets: WidgetInsets)
        /** The cell area of [r] in dp. */
        fun areaDp(item: WidgetItem, r: CellRect): Pair<Int, Int>?
        val insetsTop: Int
        val insetsBottom: Int
        fun onClosed()
    }

    private enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

    private var item: WidgetItem? = null
    private var rect = CellRect(0, 0, 2, 2)
    private var start = rect
    private var insets = WidgetInsets.DEFAULT
    private var startInsets = insets
    /** The edge fine-tune moves; null: all of them. */
    private var selected: WidgetInsets.Edge? = null
    private var downX = 0f
    private var downY = 0f
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private val panel = WidgetFineTunePanel(context, object : WidgetFineTunePanel.Host {
        override fun selectEdge(edge: WidgetInsets.Edge?) { selected = edge; refresh() }
        override fun step(delta: Int) = changeInsets(insets.grow(selected, delta, areaW(), areaH()))
        override fun reset() = changeInsets(WidgetInsets.DEFAULT.clamp(areaW(), areaH()))
    })
    private val saveInsets = Runnable { item?.let { if (insets != startInsets) { host.commitInsets(it, insets); startInsets = insets } } }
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
        panel.applyPalette(p)
        invalidate()
    }

    fun open(w: WidgetItem) {
        item = w
        rect = w.rect
        start = rect
        insets = w.insets
        startInsets = insets
        selected = null
        visibility = VISIBLE
        bringToFront()
        if (panel.parent == null) dragLayer.addView(panel, android.widget.FrameLayout.LayoutParams(0, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT))
        panel.visibility = VISIBLE
        panel.bringToFront()
        refresh()
    }

    fun close() {
        val w = item ?: return
        removeCallbacks(saveInsets)
        saveInsets.run()
        item = null
        visibility = GONE
        panel.visibility = GONE
        if (rect != start) host.commit(w, rect)
        host.onClosed()
    }

    private fun areaW() = item?.let { host.areaDp(it, rect)?.first } ?: 0
    private fun areaH() = item?.let { host.areaDp(it, rect)?.second } ?: 0

    private fun changeInsets(next: WidgetInsets) {
        val w = item ?: return
        if (next == insets) return
        insets = next
        host.preview(w, rect, insets)
        removeCallbacks(saveInsets)
        postDelayed(saveInsets, 500)
        refresh()
    }

    /** Redraws the frame and the panel's numbers, and puts the panel under the widget (above it when there's no room). */
    private fun refresh() {
        invalidate()
        val w = item ?: return
        val i = insets.clamp(areaW(), areaH())
        panel.show(selected, i, areaW() - i.left - i.right, areaH() - i.top - i.bottom)
        post {
            if (item == null || !frameRect(frame)) return@post
            val width = minOf(dragLayer.width - context.dp(32f).toInt(), context.dp(400f).toInt())
            (panel.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                if (lp.width != width) { lp.width = width; panel.layoutParams = lp }
            }
            panel.translationX = (dragLayer.width - width) / 2f
            val h = panel.height.takeIf { it > 0 } ?: context.dp(150f).toInt()
            val below = frame.bottom + context.dp(16f)
            val above = frame.top - context.dp(28f) - h
            panel.translationY = when {
                below + h <= dragLayer.height - host.insetsBottom - context.dp(8f) -> below
                above >= host.insetsTop + context.dp(8f) -> above
                else -> dragLayer.height - host.insetsBottom - context.dp(8f) - h
            }
        }
    }

    private fun frameRect(out: RectF): Boolean {
        val w = item ?: return false
        val cell = host.cellOf(w) ?: return false
        cell.cellBounds(rect, out)
        // The widget's real edges: its fine-tuned margins.
        val i = insets.clamp(areaW(), areaH())
        out.left += context.dp(i.left.toFloat()); out.top += context.dp(i.top.toFloat())
        out.right -= context.dp(i.right.toFloat()); out.bottom -= context.dp(i.bottom.toFloat())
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
            val picked = selected == edgeOf(e)
            val radius = context.dp(if (big || picked) 13f else 10f)
            fill.color = if (big || picked) palette.accent else palette.surface
            canvas.drawCircle(cx, cy, radius, fill)
            stroke.color = if (big || picked) palette.surface else palette.accent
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

    private fun edgeOf(e: Edge) = when (e) {
        Edge.LEFT -> WidgetInsets.Edge.LEFT
        Edge.TOP -> WidgetInsets.Edge.TOP
        Edge.RIGHT -> WidgetInsets.Edge.RIGHT
        Edge.BOTTOM -> WidgetInsets.Edge.BOTTOM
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
                downX = ev.x
                downY = ev.y
                if (active == null) {
                    // The touch that closes the frame ends there: the same swipe must not open the drawer or the shade
                    // (owner report).
                    dragLayer.streamClaimed = true
                    close()
                } else invalidate()
            }
            MotionEvent.ACTION_MOVE -> active?.let { resizeTo(w, it, ev.x, ev.y) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // A tap on a handle (no drag) picks that edge for fine-tuning.
                val tapped = active
                if (ev.actionMasked == MotionEvent.ACTION_UP && tapped != null && abs(ev.x - downX) < slop && abs(ev.y - downY) < slop) {
                    selected = edgeOf(tapped)
                }
                active = null
                refresh()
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
        host.preview(w, next, insets)
        Haptics.tick(this)
        refresh()
    }
}
