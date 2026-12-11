package dev.oneform.launcher.core.grid

/**
 * Grid-size changes (PLAN 6.6). Items that still fit keep their position; the rest go to the nearest free area on
 * their page, in reading order of their old positions (largest first); what does not fit anywhere goes to new pages
 * at the end. Items larger than the new lattice are clamped to it. Coordinates are units (2 per cell).
 */
object GridMigration {
    data class Item(val id: Long, val page: Int, val rect: CellRect)
    data class Result(val items: List<Item>, val moved: Int, val addedPages: Int, val pageCount: Int)

    fun resize(items: List<Item>, cols: Int, rows: Int, pageCount: Int, step: Int = 2): Result {
        val out = ArrayList<Item>(items.size)
        val pages = ArrayList<Occupancy>()
        repeat(maxOf(pageCount, 1)) { pages += Occupancy(cols, rows) }
        val overflow = ArrayList<Item>()
        var moved = 0

        for ((page, onPage) in items.groupBy { it.page }.toSortedMap()) {
            while (pages.size <= page) pages += Occupancy(cols, rows)
            val occ = pages[page]
            val pending = ArrayList<Item>()
            // Pass 1: keep everything that still fits, in reading order.
            for (item in onPage.sortedWith(compareBy({ it.rect.y }, { it.rect.x }))) {
                val r = clamp(item.rect, cols, rows)
                if (r == item.rect && occ.isFree(r)) {
                    occ.mark(r)
                    out += item
                } else {
                    pending += item.copy(rect = r)
                }
            }
            // Pass 2: the rest go to the nearest free area on the same page, largest first.
            for (item in pending.sortedWith(compareByDescending<Item> { it.rect.w * it.rect.h }
                .thenBy { it.rect.y }.thenBy { it.rect.x })) {
                val near = occ.nearestFree(item.rect.w, item.rect.h, item.rect.x, item.rect.y, step)
                if (near != null) {
                    occ.mark(near)
                    out += item.copy(rect = near)
                    moved++
                } else {
                    overflow += item
                }
            }
        }

        // Pass 3: overflow fills pages appended at the end.
        val firstAdded = pages.size
        for (item in overflow) {
            var placed = false
            for (p in firstAdded until pages.size) {
                val r = pages[p].firstFree(item.rect.w, item.rect.h, step) ?: continue
                pages[p].mark(r)
                out += item.copy(page = p, rect = r)
                placed = true
                break
            }
            if (!placed) {
                val occ = Occupancy(cols, rows)
                pages += occ
                val r = occ.firstFree(item.rect.w, item.rect.h, step) ?: CellRect(0, 0, item.rect.w, item.rect.h)
                occ.mark(r)
                out += item.copy(page = pages.size - 1, rect = r)
            }
            moved++
        }
        return Result(out, moved, pages.size - firstAdded, pages.size)
    }

    private fun clamp(r: CellRect, cols: Int, rows: Int): CellRect {
        val w = minOf(r.w, cols)
        val h = minOf(r.h, rows)
        return if (w == r.w && h == r.h) r else CellRect(minOf(r.x, cols - w), minOf(r.y, rows - h), w, h)
    }
}
