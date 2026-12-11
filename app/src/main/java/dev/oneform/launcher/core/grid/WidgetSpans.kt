package dev.oneform.launcher.core.grid

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Widget spans in units (2 per cell) from provider sizes in dp (PLAN 6.7, R5). Pure maths so it is JVM-tested; the
 * Android side (`widgets/WidgetSizes`) reads `AppWidgetProviderInfo` and passes plain numbers.
 */
object WidgetSpans {
    data class Spans(val w: Int, val h: Int, val minW: Int, val minH: Int, val maxW: Int, val maxH: Int)

    /**
     * [cellW], [cellH]: cell size in dp; [padding]: the widget inset on each side (8 dp). [targetCols]/[targetRows]:
     * `targetCellWidth/Height` (API 31+, 0 if unset). Sizes of 0 mean unset. [resizeH]/[resizeV]: resize modes.
     * Results are clamped to the [cols] x [rows] grid; spans are whole cells, limits may be half cells.
     */
    fun compute(
        cols: Int, rows: Int, cellW: Float, cellH: Float, padding: Float,
        minWdp: Float, minHdp: Float, targetCols: Int, targetRows: Int,
        minResizeWdp: Float, minResizeHdp: Float, maxResizeWdp: Float, maxResizeHdp: Float,
        resizeH: Boolean, resizeV: Boolean,
    ): Spans {
        fun cellsFor(dp: Float, cell: Float) = if (dp <= 0f) 1 else maxOf(1, ceil((dp + 2 * padding) / cell - 0.01f).toInt())
        val wCells = (if (targetCols > 0) targetCols else cellsFor(minWdp, cellW)).coerceIn(1, cols)
        val hCells = (if (targetRows > 0) targetRows else cellsFor(minHdp, cellH)).coerceIn(1, rows)
        val w = wCells * 2
        val h = hCells * 2
        // Limits in units (half cells), never larger than the default when not resizable.
        fun unitsFor(dp: Float, cell: Float) = maxOf(1, ceil((dp + 2 * padding) / (cell / 2f) - 0.01f).toInt())
        val minW = if (resizeH && minResizeWdp > 0f) unitsFor(minResizeWdp, cellW).coerceAtMost(w) else w
        val minH = if (resizeV && minResizeHdp > 0f) unitsFor(minResizeHdp, cellH).coerceAtMost(h) else h
        val maxW = when {
            !resizeH -> w
            maxResizeWdp > 0f -> maxOf(w, floor((maxResizeWdp + 2 * padding) / (cellW / 2f)).toInt()).coerceAtMost(cols * 2)
            else -> cols * 2
        }
        val maxH = when {
            !resizeV -> h
            maxResizeHdp > 0f -> maxOf(h, floor((maxResizeHdp + 2 * padding) / (cellH / 2f)).toInt()).coerceAtMost(rows * 2)
            else -> rows * 2
        }
        return Spans(w, h, minW, minH, maxW, maxH)
    }

    /** The size a widget spanning [units] gets, in dp, after the padding on both sides. */
    fun sizeDp(units: Int, cell: Float, padding: Float): Float = units * cell / 2f - 2 * padding
}
