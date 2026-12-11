package dev.oneform.launcher.core.grid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GridSolverTest {
    private fun p(id: Long, x: Int, y: Int, w: Int = 2, h: Int = 2) = GridSolver.Placed(id, CellRect(x, y, w, h))

    @Test fun freeAreaMovesNothing() {
        val s = GridSolver.solve(10, 12, listOf(p(1, 0, 0)), CellRect(2, 0, 2, 2), 1, 0)!!
        assertTrue(s.moves.isEmpty())
    }

    @Test fun singlePushAlongTheDragDirection() {
        val s = GridSolver.solve(10, 12, listOf(p(1, 2, 0)), CellRect(2, 0, 2, 2), 1, 0)!!
        assertEquals(listOf(p(1, 4, 0)), s.moves)
    }

    @Test fun pushCascadesThroughARow() {
        // Row: [A][B][C][ ][ ]; drop on A's cell moving right: A, B and C shift right by one cell.
        val items = listOf(p(1, 0, 0), p(2, 2, 0), p(3, 4, 0))
        val s = GridSolver.solve(10, 12, items, CellRect(0, 0, 2, 2), 1, 0)!!
        assertEquals(setOf(p(1, 2, 0), p(2, 4, 0), p(3, 6, 0)), s.moves.toSet())
    }

    @Test fun blockedByTheEdgePushesTheOtherWay() {
        // [ ][ ][ ][A][B] on a 5-wide row; drop on A moving right: B is at the edge, so push left.
        val items = listOf(p(1, 6, 0), p(2, 8, 0))
        val s = GridSolver.solve(10, 12, items, CellRect(6, 0, 2, 2), 1, 0)!!
        assertEquals(listOf(p(1, 4, 0)), s.moves)
    }

    @Test fun fullPageWithOneHoleRelocates() {
        // 2 x 2 cells, three occupied, the dragged item's origin (1,1) is the hole: drop on (0,0) swaps into it.
        val items = listOf(p(1, 0, 0), p(2, 2, 0), p(3, 0, 2))
        val s = GridSolver.solve(4, 4, items, CellRect(0, 0, 2, 2), 0, 0)
        assertNotNull(s)
        val all = items.associate { it.id to it.rect }.toMutableMap()
        s!!.moves.forEach { all[it.id] = it.rect }
        assertNoOverlap(all.values.toList() + s.target)
    }

    @Test fun fullPageIsInvalid() {
        val items = listOf(p(1, 0, 0), p(2, 2, 0), p(3, 0, 2), p(4, 2, 2))
        assertNull(GridSolver.solve(4, 4, items, CellRect(0, 0, 2, 2), 1, 0))
    }

    @Test fun outsideTheLatticeIsInvalid() {
        assertNull(GridSolver.solve(10, 12, emptyList(), CellRect(9, 0, 2, 2), 1, 0))
    }

    @Test fun halfCellStepsWithSubgrid() {
        val s = GridSolver.solve(10, 12, listOf(p(1, 2, 0)), CellRect(1, 0, 2, 2), 1, 0, step = 1)!!
        assertEquals(listOf(p(1, 3, 0)), s.moves)
    }

    @Test fun directionsPutTheDominantAxisFirst() {
        assertEquals(listOf(0 to -1, 0 to 1, 1 to 0, -1 to 0), GridSolver.directions(1, -3))
        assertEquals(listOf(-1 to 0, 1 to 0, 0 to 1, 0 to -1), GridSolver.directions(-2, 1))
    }

    /** Property checks: no overlap, in bounds, sizes kept, target as desired, deterministic. */
    @Test fun randomLayouts() {
        val rnd = Random(42)
        repeat(500) { round ->
            val cols = 2 * rnd.nextInt(3, 7)
            val rows = 2 * rnd.nextInt(3, 7)
            val items = layout(rnd, cols, rows)
            val desired = CellRect(2 * rnd.nextInt(0, cols / 2), 2 * rnd.nextInt(0, rows / 2), 2, 2)
            val dx = rnd.nextInt(-1, 2)
            val dy = rnd.nextInt(-1, 2)
            val s = GridSolver.solve(cols, rows, items, desired, dx, dy) ?: return@repeat
            val msg = "round $round"
            assertEquals(msg, desired, s.target)
            assertEquals(msg, s, GridSolver.solve(cols, rows, items, desired, dx, dy))
            val final = items.associate { it.id to it.rect }.toMutableMap()
            val before = HashMap(final)
            for (m in s.moves) {
                assertTrue(msg, m.rect.fitsIn(cols, rows))
                assertEquals(msg, before.getValue(m.id).w, m.rect.w)
                assertEquals(msg, before.getValue(m.id).h, m.rect.h)
                final[m.id] = m.rect
            }
            assertNoOverlap(final.values.toList() + s.target, msg)
        }
    }

    private fun layout(rnd: Random, cols: Int, rows: Int): List<GridSolver.Placed> {
        val occ = Occupancy(cols, rows)
        val out = ArrayList<GridSolver.Placed>()
        var id = 1L
        repeat(rnd.nextInt(0, cols * rows / 4)) {
            val w = 2 * rnd.nextInt(1, 3)
            val h = 2 * rnd.nextInt(1, 3)
            if (w > cols || h > rows) return@repeat
            val r = CellRect(2 * rnd.nextInt(0, (cols - w) / 2 + 1), 2 * rnd.nextInt(0, (rows - h) / 2 + 1), w, h)
            if (occ.isFree(r)) {
                occ.mark(r)
                out += GridSolver.Placed(id++, r)
            }
        }
        return out
    }

    private fun assertNoOverlap(rects: List<CellRect>, msg: String = "") {
        for (i in rects.indices) for (j in i + 1 until rects.size) {
            assertFalse("$msg overlap ${rects[i]} ${rects[j]}", rects[i].overlaps(rects[j]))
        }
    }
}
