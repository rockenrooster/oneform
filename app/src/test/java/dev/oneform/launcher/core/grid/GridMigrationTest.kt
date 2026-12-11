package dev.oneform.launcher.core.grid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GridMigrationTest {
    private fun item(id: Long, page: Int, x: Int, y: Int, w: Int = 2, h: Int = 2) =
        GridMigration.Item(id, page, CellRect(x, y, w, h))

    @Test fun shrinkingKeepsItemsThatFitAndMovesTheRest() {
        // 5 x 6 (10 x 12 units) to 4 x 5 (8 x 10 units)
        val items = listOf(item(1, 0, 0, 0), item(2, 0, 8, 0), item(3, 0, 0, 10), item(4, 0, 6, 8))
        val r = GridMigration.resize(items, 8, 10, pageCount = 1)
        val byId = r.items.associateBy { it.id }
        assertEquals(CellRect(0, 0, 2, 2), byId.getValue(1).rect)
        assertEquals(CellRect(6, 8, 2, 2), byId.getValue(4).rect)
        assertEquals(2, r.moved)
        assertEquals(0, r.addedPages)
    }

    @Test fun overflowGoesToNewPages() {
        // A full 2 x 2 page shrunk to 1 x 1: three items need new pages.
        val items = listOf(item(1, 0, 0, 0), item(2, 0, 2, 0), item(3, 0, 0, 2), item(4, 0, 2, 2))
        val r = GridMigration.resize(items, 2, 2, pageCount = 1)
        assertEquals(4, r.items.size)
        assertEquals(3, r.addedPages)
        assertEquals(4, r.pageCount)
        assertEquals(setOf(0, 1, 2, 3), r.items.map { it.page }.toSet())
    }

    @Test fun oversizedItemsAreClamped() {
        val r = GridMigration.resize(listOf(item(1, 0, 0, 0, w = 10, h = 4)), 8, 10, pageCount = 1)
        assertEquals(CellRect(0, 0, 8, 4), r.items.single().rect)
    }

    /** Property checks over random valid layouts (phase 02 "How to test"). */
    @Test fun randomLayoutsKeepTheInvariants() {
        val rnd = Random(20261210)
        repeat(300) { round ->
            val fromCols = 2 * rnd.nextInt(3, 9)
            val fromRows = 2 * rnd.nextInt(3, 9)
            val toCols = 2 * rnd.nextInt(3, 9)
            val toRows = 2 * rnd.nextInt(3, 9)
            val pages = rnd.nextInt(1, 4)
            val items = randomLayout(rnd, fromCols, fromRows, pages, maxW = minOf(fromCols, toCols), maxH = minOf(fromRows, toRows))
            val r = GridMigration.resize(items, toCols, toRows, pages)
            val msg = "round $round ${fromCols}x$fromRows -> ${toCols}x$toRows"

            assertEquals(msg, items.size, r.items.size)
            assertEquals(msg, items.map { it.id }.toSet(), r.items.map { it.id }.toSet())
            val before = items.associateBy { it.id }
            for (it in r.items) {
                assertTrue("$msg in bounds $it", it.rect.fitsIn(toCols, toRows))
                assertEquals("$msg size kept", before.getValue(it.id).rect.w, it.rect.w)
                assertEquals("$msg size kept", before.getValue(it.id).rect.h, it.rect.h)
                val old = before.getValue(it.id)
                if (old.rect.fitsIn(toCols, toRows)) {
                    assertEquals("$msg fitting item kept its place", old.rect, it.rect)
                    assertEquals(msg, old.page, it.page)
                }
            }
            for ((_, onPage) in r.items.groupBy { it.page }) {
                for (i in onPage.indices) for (j in i + 1 until onPage.size) {
                    assertFalse("$msg overlap ${onPage[i]} ${onPage[j]}", onPage[i].rect.overlaps(onPage[j].rect))
                }
            }
        }
    }

    @Test fun roundTripBackToTheOriginalSizeLosesNothing() {
        val rnd = Random(7)
        repeat(100) {
            val items = randomLayout(rnd, 10, 12, 2, maxW = 4, maxH = 4)
            val small = GridMigration.resize(items, 8, 10, 2)
            val back = GridMigration.resize(small.items, 10, 12, small.pageCount)
            assertEquals(items.size, back.items.size)
        }
    }

    private fun randomLayout(rnd: Random, cols: Int, rows: Int, pages: Int, maxW: Int, maxH: Int): List<GridMigration.Item> {
        val out = ArrayList<GridMigration.Item>()
        var id = 1L
        for (p in 0 until pages) {
            val occ = Occupancy(cols, rows)
            repeat(rnd.nextInt(0, 30)) {
                val w = 2 * rnd.nextInt(1, maxOf(2, maxW / 2 + 1)).coerceAtMost(maxW / 2).coerceAtLeast(1)
                val h = 2 * rnd.nextInt(1, maxOf(2, maxH / 2 + 1)).coerceAtMost(maxH / 2).coerceAtLeast(1)
                val x = 2 * rnd.nextInt(0, maxOf(1, (cols - w) / 2 + 1))
                val y = 2 * rnd.nextInt(0, maxOf(1, (rows - h) / 2 + 1))
                val r = CellRect(x, y, w, h)
                if (occ.isFree(r)) {
                    occ.mark(r)
                    out += GridMigration.Item(id++, p, r)
                }
            }
        }
        return out
    }
}
