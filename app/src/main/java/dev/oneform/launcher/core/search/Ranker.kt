package dev.oneform.launcher.core.search

/**
 * Ranks candidates for a query (PLAN 6.5): match score + a usage boost (launches with recency decay, at most 200, so it
 * reorders within a class but never lifts a worse class over a better one), ties by label. The arrays are reused
 * across queries; [rank] allocates only its result.
 */
class Ranker(private val items: List<Prepared>, private val boost: IntArray) {
    private val scores = IntArray(items.size)
    private val order = arrayOfNulls<Int>(items.size)
    private val positions = Array(items.size) { IntArray(MAX_QUERY) }

    class Hit(val index: Int, val score: Int, val positions: IntArray, val count: Int)

    fun rank(rawQuery: String, limit: Int): List<Hit> {
        val q = Prepared.query(rawQuery).take(MAX_QUERY)
        if (q.isEmpty()) return emptyList()
        var found = 0
        for (i in items.indices) {
            val s = Matcher.match(q, items[i], positions[i])
            if (s < 0) continue
            scores[i] = s + boost[i]
            order[found++] = i
        }
        val sorted = order.copyOfRange(0, found).requireNoNulls()
        sorted.sortWith { a, b ->
            val d = scores[b] - scores[a]
            if (d != 0) d else items[a].text.compareTo(items[b].text)
        }
        val out = ArrayList<Hit>(minOf(limit, found))
        for (k in 0 until minOf(limit, found)) {
            val i = sorted[k]
            out += Hit(i, scores[i], positions[i].copyOf(q.length), q.length)
        }
        return out
    }

    companion object {
        const val MAX_QUERY = 32

        /** Usage boost: up to 200 for frequent, recent launches (half-life 14 days). */
        fun boost(launches: Int, lastUsed: Long, now: Long): Int {
            if (launches <= 0) return 0
            val days = ((now - lastUsed).coerceAtLeast(0L) / 86_400_000.0)
            val decay = Math.pow(0.5, days / 14.0)
            return (minOf(launches, 50) * 4 * decay).toInt().coerceIn(0, 200)
        }
    }
}
