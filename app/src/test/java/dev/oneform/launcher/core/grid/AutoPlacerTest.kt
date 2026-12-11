package dev.oneform.launcher.core.grid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlacerTest {
    @Test fun firstFreeFromTheStartPage() {
        val pages = listOf(Occupancy(10, 12), Occupancy(10, 12).apply { mark(CellRect(0, 0, 2, 2)) })
        val p = AutoPlacer.place(pages, 2, 2, startPage = 1)
        assertEquals(1, p.page)
        assertEquals(CellRect(2, 0, 2, 2), p.rect)
        assertFalse(p.newPage)
    }

    @Test fun fullPagesGiveANewPage() {
        val full = Occupancy(4, 4).apply { mark(CellRect(0, 0, 4, 4)) }
        val p = AutoPlacer.place(listOf(full, full.copy()), 2, 2, startPage = 0)
        assertTrue(p.newPage)
        assertEquals(2, p.page)
        assertEquals(CellRect(0, 0, 2, 2), p.rect)
    }

    @Test fun startPageBeyondTheEndGivesANewPage() {
        val p = AutoPlacer.place(listOf(Occupancy(10, 12)), 2, 2, startPage = 1)
        assertTrue(p.newPage)
        assertEquals(1, p.page)
    }
}
