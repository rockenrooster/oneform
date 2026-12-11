package dev.oneform.launcher.core.grid

/**
 * Where a dragged item lands and what moves out of its way (PLAN 6.6, R12). Strategy order:
 * 1. the desired area is free: nothing moves;
 * 2. push: the blocking items move as a cluster along the drag direction, then the other three directions; any item
 *    the cluster would run into joins it, so nothing passes through anything (Launcher3's push mechanic);
 * 3. relocate: each blocker (largest first) goes to the free area nearest its origin;
 * 4. otherwise null (invalid drop).
 * Deterministic: items are processed in reading order. Coordinates are units; positions move in multiples of `step`.
 */
object GridSolver {
    data class Placed(val id: Long, val rect: CellRect)
    data class Solution(val target: CellRect, val moves: List<Placed>)

    /**
     * [items]: everything on the page except the dragged item. [dirX], [dirY]: the drag direction (-1, 0, 1); the
     * dominant axis is tried first.
     */
    fun solve(
        cols: Int, rows: Int, items: List<Placed>, desired: CellRect, dirX: Int, dirY: Int, step: Int = 2,
    ): Solution? {
        if (!desired.fitsIn(cols, rows)) return null
        val sorted = items.sortedWith(compareBy({ it.rect.y }, { it.rect.x }))
        val blockers = sorted.filter { it.rect.overlaps(desired) }
        if (blockers.isEmpty()) return Solution(desired, emptyList())

        for ((dx, dy) in directions(dirX, dirY)) {
            push(cols, rows, sorted, desired, dx, dy, step)?.let { return Solution(desired, it) }
        }
        relocate(cols, rows, sorted, blockers, desired, step)?.let { return Solution(desired, it) }
        return null
    }

    /** The dominant drag axis first (its sign, or positive when still), then its opposite, then the other axis. */
    internal fun directions(dirX: Int, dirY: Int): List<Pair<Int, Int>> {
        val horizontalFirst = kotlin.math.abs(dirX) >= kotlin.math.abs(dirY)
        val sx = if (dirX < 0) -1 else 1
        val sy = if (dirY < 0) -1 else 1
        val h = listOf(sx to 0, -sx to 0)
        val v = listOf(0 to sy, 0 to -sy)
        return if (horizontalFirst) h + v else v + h
    }

    private fun push(
        cols: Int, rows: Int, items: List<Placed>, desired: CellRect, dx: Int, dy: Int, step: Int,
    ): List<Placed>? {
        val pos = HashMap<Long, CellRect>(items.size)
        for (it in items) pos[it.id] = it.rect
        val cluster = LinkedHashSet<Long>()
        items.filter { it.rect.overlaps(desired) }.forEach { cluster += it.id }
        val maxSteps = (cols + rows) / step + 1
        repeat(maxSteps) {
            if (cluster.none { pos.getValue(it).overlaps(desired) }) {
                return items.mapNotNull { p -> pos.getValue(p.id).takeIf { it != p.rect }?.let { Placed(p.id, it) } }
            }
            // Grow the cluster with everything the next shift would run into (transitively).
            var grew = true
            while (grew) {
                grew = false
                for (other in items) {
                    if (other.id in cluster) continue
                    val r = pos.getValue(other.id)
                    if (cluster.any { shifted(pos.getValue(it), dx, dy, step).overlaps(r) }) {
                        cluster += other.id
                        grew = true
                    }
                }
            }
            for (id in cluster) {
                val next = shifted(pos.getValue(id), dx, dy, step)
                if (!next.fitsIn(cols, rows)) return null
                pos[id] = next
            }
        }
        return null
    }

    private fun shifted(r: CellRect, dx: Int, dy: Int, step: Int) = CellRect(r.x + dx * step, r.y + dy * step, r.w, r.h)

    private fun relocate(
        cols: Int, rows: Int, items: List<Placed>, blockers: List<Placed>, desired: CellRect, step: Int,
    ): List<Placed>? {
        val blockerIds = blockers.map { it.id }.toSet()
        val occ = Occupancy.of(cols, rows, items.filter { it.id !in blockerIds }.map { it.rect })
        occ.mark(desired)
        val moves = ArrayList<Placed>(blockers.size)
        for (b in blockers.sortedWith(compareByDescending<Placed> { it.rect.w * it.rect.h }
            .thenBy { it.rect.y }.thenBy { it.rect.x })) {
            val r = occ.nearestFree(b.rect.w, b.rect.h, b.rect.x, b.rect.y, step) ?: return null
            occ.mark(r)
            moves += Placed(b.id, r)
        }
        return moves
    }
}
