package dev.oneform.launcher.core.grid

/**
 * Which units of one page are taken: a bitset over a [cols] x [rows] unit lattice (at most 24 x 24 for a 12 x 12
 * grid). Searches go in reading order and only try positions that are multiples of `step` (2 = whole cells,
 * 1 = half cells with subgrid positioning).
 */
class Occupancy(val cols: Int, val rows: Int) {
    private val bits = LongArray((cols * rows + 63) / 64)

    private fun bit(x: Int, y: Int) = y * cols + x
    private fun get(i: Int) = (bits[i ushr 6] ushr (i and 63)) and 1L != 0L

    fun isFree(r: CellRect): Boolean = isFree(r.x, r.y, r.w, r.h)

    fun isFree(x: Int, y: Int, w: Int, h: Int): Boolean {
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > cols || y + h > rows) return false
        for (yy in y until y + h) for (xx in x until x + w) if (get(bit(xx, yy))) return false
        return true
    }

    fun isTaken(x: Int, y: Int): Boolean = x in 0 until cols && y in 0 until rows && get(bit(x, y))

    fun mark(r: CellRect) = set(r, true)
    fun clear(r: CellRect) = set(r, false)

    private fun set(r: CellRect, value: Boolean) {
        for (yy in maxOf(0, r.y) until minOf(rows, r.bottom)) for (xx in maxOf(0, r.x) until minOf(cols, r.right)) {
            val i = bit(xx, yy)
            bits[i ushr 6] = if (value) bits[i ushr 6] or (1L shl (i and 63)) else bits[i ushr 6] and (1L shl (i and 63)).inv()
        }
    }

    /** The first free [w] x [h] area in reading order, or null. */
    fun firstFree(w: Int, h: Int, step: Int = 2): CellRect? {
        var y = 0
        while (y + h <= rows) {
            var x = 0
            while (x + w <= cols) {
                if (isFree(x, y, w, h)) return CellRect(x, y, w, h)
                x += step
            }
            y += step
        }
        return null
    }

    /** The free [w] x [h] area whose origin is closest to ([nearX], [nearY]); ties go to reading order. */
    fun nearestFree(w: Int, h: Int, nearX: Int, nearY: Int, step: Int = 2): CellRect? {
        var best: CellRect? = null
        var bestDist = Int.MAX_VALUE
        var y = 0
        while (y + h <= rows) {
            var x = 0
            while (x + w <= cols) {
                if (isFree(x, y, w, h)) {
                    val dx = x - nearX
                    val dy = y - nearY
                    val d = dx * dx + dy * dy
                    if (d < bestDist) {
                        bestDist = d
                        best = CellRect(x, y, w, h)
                    }
                }
                x += step
            }
            y += step
        }
        return best
    }

    fun copy(): Occupancy = Occupancy(cols, rows).also { bits.copyInto(it.bits) }

    companion object {
        fun of(cols: Int, rows: Int, rects: Iterable<CellRect>) = Occupancy(cols, rows).apply { rects.forEach(::mark) }
    }
}
