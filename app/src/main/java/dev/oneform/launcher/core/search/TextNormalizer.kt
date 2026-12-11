package dev.oneform.launcher.core.search

import java.text.Normalizer

/**
 * Search text (PLAN 6.5): lower case without diacritics ("Café" -> "cafe"), with a map from each normalised char back
 * to the original label's index (so matches can be emphasised), word starts (after spaces and punctuation, and at
 * camel-case humps: "WhatsApp" -> W, A) and the initials made of them.
 */
class Prepared(val label: String) {
    val text: String
    /** For each char of [text], its index in [label]. */
    val origin: IntArray
    /** Indices into [text] where a word starts. */
    val wordStarts: IntArray
    val initials: String

    init {
        val out = StringBuilder(label.length)
        val map = ArrayList<Int>(label.length)
        for (i in label.indices) {
            val decomposed = Normalizer.normalize(label[i].toString(), Normalizer.Form.NFD)
            for (c in decomposed) {
                if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
                out.append(c.lowercaseChar())
                map += i
            }
        }
        text = out.toString()
        origin = map.toIntArray()
        val starts = ArrayList<Int>()
        for (j in text.indices) {
            val c = text[j]
            if (!c.isLetterOrDigit()) continue
            val o = origin[j]
            val prevOriginal = if (o > 0) label[o - 1] else ' '
            val start = j == 0 || !text[j - 1].isLetterOrDigit() ||
                (label[o].isUpperCase() && prevOriginal.isLowerCase()) ||
                (label[o].isDigit() && !prevOriginal.isDigit())
            if (start) starts += j
        }
        wordStarts = starts.toIntArray()
        initials = String(CharArray(wordStarts.size) { text[wordStarts[it]] })
    }

    companion object {
        /** A query is normalised the same way (and trimmed). */
        fun query(q: String): String {
            val sb = StringBuilder(q.length)
            for (c in Normalizer.normalize(q.trim(), Normalizer.Form.NFD)) {
                if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c.lowercaseChar())
            }
            return sb.toString()
        }
    }
}
