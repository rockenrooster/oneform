package dev.oneform.launcher.core.grid

/**
 * A widget's margins inside its cell area, in dp, per edge (owner request after rc2: "+1 / -1" resizing). The grid
 * area stays the item's occupancy; only the widget inside it grows or shrinks. Default 8 dp each side (DESIGN 2.3);
 * 0 fills the area; the content keeps at least [MIN_CONTENT_DP] each way.
 *
 * Stored in the item's `options` text as `inset=l,t,r,b` among `;`-separated `key=value` pairs, so the database and
 * the backup format stay as they are; the default is not stored.
 */
data class WidgetInsets(val left: Int = DEFAULT_DP, val top: Int = DEFAULT_DP, val right: Int = DEFAULT_DP, val bottom: Int = DEFAULT_DP) {
    enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

    val isDefault: Boolean get() = this == DEFAULT

    fun margin(edge: Edge): Int = when (edge) {
        Edge.LEFT -> left
        Edge.TOP -> top
        Edge.RIGHT -> right
        Edge.BOTTOM -> bottom
    }

    /** How far [edge] reaches past the default, in dp: +3 means 3 dp bigger on that side ("+1 / -1" as shown). */
    fun growth(edge: Edge): Int = DEFAULT_DP - margin(edge)

    /**
     * [delta] dp more widget at [edge], or at every edge when [edge] is null; then [clamp]ed to an area of
     * [areaWdp] x [areaHdp].
     */
    fun grow(edge: Edge?, delta: Int, areaWdp: Int, areaHdp: Int): WidgetInsets {
        fun m(e: Edge) = if (edge == null || edge == e) margin(e) - delta else margin(e)
        return WidgetInsets(m(Edge.LEFT), m(Edge.TOP), m(Edge.RIGHT), m(Edge.BOTTOM)).clamp(areaWdp, areaHdp)
    }

    /** No negative margins (the widget never leaves its area) and at least [MIN_CONTENT_DP] of content each way. */
    fun clamp(areaWdp: Int, areaHdp: Int): WidgetInsets {
        val (l, r) = fit(left, right, areaWdp - MIN_CONTENT_DP)
        val (t, b) = fit(top, bottom, areaHdp - MIN_CONTENT_DP)
        return WidgetInsets(l, t, r, b)
    }

    /** Two opposite margins within [room]; when they don't fit both give way in proportion, so the widget stays put. */
    private fun fit(a: Int, b: Int, room: Int): Pair<Int, Int> {
        val x = a.coerceAtLeast(0)
        val y = b.coerceAtLeast(0)
        val max = room.coerceAtLeast(0)
        if (x + y <= max) return x to y
        val nx = (x.toLong() * max / (x + y)).toInt()
        return nx to (max - nx)
    }

    companion object {
        const val DEFAULT_DP = 8
        const val MIN_CONTENT_DP = 32
        val DEFAULT = WidgetInsets()
        private const val KEY = "inset"

        fun parse(options: String?): WidgetInsets {
            val v = pairs(options)[KEY] ?: return DEFAULT
            val n = v.split(',').map { it.trim().toIntOrNull() ?: return DEFAULT }
            if (n.size != 4 || n.any { it !in 0..1000 }) return DEFAULT
            return WidgetInsets(n[0], n[1], n[2], n[3])
        }

        /** [options] with these insets in it (other keys kept; the default removes the key). Null when empty. */
        fun write(options: String?, insets: WidgetInsets): String? {
            val p = LinkedHashMap(pairs(options))
            if (insets.isDefault) p.remove(KEY) else p[KEY] = "${insets.left},${insets.top},${insets.right},${insets.bottom}"
            return p.entries.joinToString(";") { "${it.key}=${it.value}" }.ifEmpty { null }
        }

        private fun pairs(options: String?): Map<String, String> = options.orEmpty().split(';').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim() to part.substring(eq + 1).trim()
        }.toMap()
    }
}
