package dev.oneform.launcher.core.grid

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSpansTest {
    // Reference phone 5 x 6: cells 79.2 x 113.8 dp, widget padding 8 dp.
    private fun spans(minW: Float, minH: Float, tc: Int = 0, tr: Int = 0, minRW: Float = 0f, minRH: Float = 0f,
                      maxRW: Float = 0f, maxRH: Float = 0f, rh: Boolean = true, rv: Boolean = true) =
        WidgetSpans.compute(5, 6, 79.2f, 113.8f, 8f, minW, minH, tc, tr, minRW, minRH, maxRW, maxRH, rh, rv)

    @Test fun targetCellsWin() {
        val s = spans(40f, 40f, tc = 4, tr = 2)
        assertEquals(8, s.w)
        assertEquals(4, s.h)
    }

    @Test fun minSizeRoundsUpToCells() {
        // 250 dp + 16 padding over 79.2 dp cells = 3.36 -> 4 cells; 110 + 16 over 113.8 = 1.1 -> 2 cells
        val s = spans(250f, 110f)
        assertEquals(8, s.w)
        assertEquals(4, s.h)
    }

    @Test fun clampedToTheGrid() {
        val s = spans(900f, 2000f)
        assertEquals(10, s.w)
        assertEquals(12, s.h)
    }

    @Test fun notResizableMeansFixedLimits() {
        val s = spans(150f, 100f, rh = false, rv = false)
        assertEquals(s.w, s.minW)
        assertEquals(s.w, s.maxW)
        assertEquals(s.h, s.maxH)
    }

    @Test fun resizeLimitsAreHalfCells() {
        val s = spans(150f, 100f, minRW = 60f, minRH = 40f, maxRW = 300f, maxRH = 220f)
        assertEquals(2, s.minW)     // (60 + 16) / 39.6 = 1.9 -> 2 units
        assertEquals(1, s.minH)     // (40 + 16) / 56.9 = 0.98 -> 1 unit
        assertEquals(7, s.maxW)     // (300 + 16) / 39.6 = 7.98 -> 7 units (the default is 3 cells = 6)
        assertEquals(4, s.maxH)     // (220 + 16) / 56.9 = 4.1 -> 4 units
    }

    @Test fun sizeAfterPadding() {
        assertEquals(79.2f * 2 - 16f, WidgetSpans.sizeDp(4, 79.2f, 8f), 0.01f)
    }
}
