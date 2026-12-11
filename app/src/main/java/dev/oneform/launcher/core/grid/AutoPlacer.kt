package dev.oneform.launcher.core.grid

/**
 * Where a newly installed app (or a widget added without a position) goes: the first free area in reading order
 * from [startPage] on, else a new page at the end.
 */
object AutoPlacer {
    data class Placement(val page: Int, val rect: CellRect, val newPage: Boolean)

    fun place(pages: List<Occupancy>, w: Int, h: Int, startPage: Int, step: Int = 2): Placement {
        for (p in startPage.coerceAtLeast(0) until pages.size) {
            val r = pages[p].firstFree(w, h, step) ?: continue
            return Placement(p, r, newPage = false)
        }
        return Placement(pages.size, CellRect(0, 0, w, h), newPage = true)
    }
}
