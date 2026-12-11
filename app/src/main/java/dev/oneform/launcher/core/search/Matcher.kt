package dev.oneform.launcher.core.search

/**
 * Match classes in rank order (PLAN 6.5): exact, prefix, word prefix, initials ("gm" -> Google Maps), contiguous
 * substring, in-order subsequence with a gap penalty. [match] fills [positions] (indices into the label) and returns
 * the score, or -1 for no match. No allocation.
 */
object Matcher {
    const val EXACT = 6
    const val PREFIX = 5
    const val WORD_PREFIX = 4
    const val INITIALS = 3
    const val SUBSTRING = 2
    const val SUBSEQUENCE = 1

    /** Score = class * 1000 - a penalty (later start, gaps), so a better class always wins. */
    fun match(q: String, p: Prepared, positions: IntArray): Int {
        if (q.isEmpty() || q.length > p.text.length + 8) return -1
        val t = p.text
        val n = q.length
        if (t == q) return fill(p, 0, n, positions).let { EXACT * 1000 }
        if (t.startsWith(q)) return fill(p, 0, n, positions).let { PREFIX * 1000 - (t.length - n).coerceAtMost(99) }
        for (k in 1 until p.wordStarts.size) {
            val s = p.wordStarts[k]
            if (t.regionMatches(s, q, 0, n)) return fill(p, s, n, positions).let { WORD_PREFIX * 1000 - k * 10 }
        }
        if (n >= 2 && p.initials.startsWith(q)) {
            for (i in 0 until n) positions[i] = p.origin[p.wordStarts[i]]
            return INITIALS * 1000 - (p.initials.length - n)
        }
        val at = t.indexOf(q)
        if (at >= 0) return fill(p, at, n, positions).let { SUBSTRING * 1000 - at.coerceAtMost(99) }
        // Subsequence: greedy, penalised by the gaps.
        var j = 0
        var gaps = 0
        var last = -1
        for (i in t.indices) {
            if (j < n && t[i] == q[j]) {
                if (last >= 0) gaps += i - last - 1
                positions[j] = p.origin[i]
                last = i
                j++
            }
        }
        if (j < n) return -1
        return SUBSEQUENCE * 1000 - gaps.coerceAtMost(999)
    }

    private fun fill(p: Prepared, start: Int, n: Int, positions: IntArray) {
        for (i in 0 until n) positions[i] = p.origin[start + i]
    }
}
