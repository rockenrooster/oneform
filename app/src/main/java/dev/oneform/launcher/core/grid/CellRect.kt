package dev.oneform.launcher.core.grid

/** A rectangle on the half-cell unit lattice (PLAN 6.2). Pure Kotlin: no android.* imports in `core/`. */
data class CellRect(val x: Int, val y: Int, val w: Int, val h: Int) {
    val right: Int get() = x + w
    val bottom: Int get() = y + h

    fun overlaps(o: CellRect): Boolean = x < o.right && o.x < right && y < o.bottom && o.y < bottom

    fun fitsIn(cols: Int, rows: Int): Boolean = x >= 0 && y >= 0 && right <= cols && bottom <= rows

    fun moveTo(nx: Int, ny: Int) = CellRect(nx, ny, w, h)
}
