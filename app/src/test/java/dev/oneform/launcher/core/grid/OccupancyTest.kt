package dev.oneform.launcher.core.grid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OccupancyTest {
    @Test fun markAndClear() {
        val o = Occupancy(10, 12)
        val r = CellRect(2, 4, 2, 2)
        assertTrue(o.isFree(r))
        o.mark(r)
        assertFalse(o.isFree(r))
        assertFalse(o.isFree(CellRect(3, 5, 2, 2)))
        assertTrue(o.isFree(CellRect(4, 4, 2, 2)))
        o.clear(r)
        assertTrue(o.isFree(r))
    }

    @Test fun outOfBoundsIsNeverFree() {
        val o = Occupancy(10, 12)
        assertFalse(o.isFree(CellRect(9, 0, 2, 2)))
        assertFalse(o.isFree(CellRect(-1, 0, 2, 2)))
        assertFalse(o.isFree(CellRect(0, 11, 2, 2)))
    }

    @Test fun firstFreeIsReadingOrderOnWholeCells() {
        val o = Occupancy(10, 12)
        o.mark(CellRect(0, 0, 2, 2))
        o.mark(CellRect(2, 0, 2, 2))
        assertEquals(CellRect(4, 0, 2, 2), o.firstFree(2, 2))
        // With half-cell steps an odd position can be found.
        o.mark(CellRect(5, 0, 5, 2))
        assertEquals(CellRect(0, 2, 2, 2), o.firstFree(2, 2, step = 2))
    }

    @Test fun nearestFreePrefersTheClosestOrigin() {
        val o = Occupancy(10, 12)
        o.mark(CellRect(4, 4, 2, 2))
        // Four candidates at the same distance; reading order picks the one above.
        assertEquals(CellRect(4, 2, 2, 2), o.nearestFree(2, 2, 4, 4))
        val full = Occupancy(4, 4).apply { mark(CellRect(0, 0, 4, 4)) }
        assertNull(full.nearestFree(2, 2, 0, 0))
    }

    @Test fun bitsetSpansWords() {
        val o = Occupancy(24, 24)   // 576 bits: nine longs
        o.mark(CellRect(22, 22, 2, 2))
        assertTrue(o.isTaken(23, 23))
        assertFalse(o.isTaken(21, 23))
        assertEquals(CellRect(0, 0, 2, 2), o.firstFree(2, 2))
    }
}
