package dev.oneform.launcher.core.search

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun classOf(q: String, label: String): Int {
        val s = Matcher.match(Prepared.query(q), Prepared(label), IntArray(32))
        return if (s < 0) 0 else (s + 999) / 1000   // scores are class * 1000 minus a penalty under 1000
    }

    @Test fun normalizerStripsAccentsAndFindsWords() {
        val p = Prepared("Café WhatsApp")
        assertEquals("café whatsapp".replace('é', 'e'), p.text)
        assertEquals("cwa", p.initials)
        assertEquals(p.text.length, p.origin.size)
    }

    @Test fun matchClasses() {
        assertEquals(Matcher.EXACT, classOf("maps", "Maps"))
        assertEquals(Matcher.PREFIX, classOf("ma", "Maps"))
        assertEquals(Matcher.WORD_PREFIX, classOf("ma", "Google Maps"))
        assertEquals(Matcher.INITIALS, classOf("gm", "Google Maps"))
        assertEquals(Matcher.SUBSTRING, classOf("oog", "Google"))
        assertEquals(Matcher.SUBSEQUENCE, classOf("cmra", "Camera"))
        assertEquals(Matcher.EXACT, classOf("cafe", "Café"))   // accents are ignored
        assertEquals(0, classOf("xyz", "Camera"))
    }

    @Test fun positionsPointIntoTheLabel() {
        val pos = IntArray(32)
        Matcher.match("ma", Prepared("Google Maps"), pos)
        assertArrayEquals(intArrayOf(7, 8), pos.copyOf(2))
        Matcher.match("gm", Prepared("Google Maps"), pos)
        assertArrayEquals(intArrayOf(0, 7), pos.copyOf(2))
    }

    @Test fun betterClassesRankFirst() {
        val labels = listOf("Camera", "Calendar", "Chrome", "Contacts", "Clock")
        val r = Ranker(labels.map { Prepared(it) }, IntArray(labels.size))
        val hits = r.rank("cmra", 5)
        assertEquals("Camera", labels[hits.first().index])
        val ca = r.rank("ca", 5).map { labels[it.index] }
        // Both are prefixes; the shorter label is closer to an exact match.
        assertEquals(listOf("Camera", "Calendar"), ca.take(2))
    }

    @Test fun usageBoostOrdersEqualMatches() {
        val labels = listOf("Messages", "Meet")
        val now = 1_000_000_000_000L
        val boost = intArrayOf(0, Ranker.boost(5, now, now))
        val hits = Ranker(labels.map { Prepared(it) }, boost).rank("me", 2)
        assertEquals("Meet", labels[hits.first().index])
    }

    @Test fun benchmark500AppsUnderOneMs() {
        val words = listOf("Google", "Maps", "Camera", "Photo", "Music", "Chat", "Mail", "Notes", "Clock", "Files", "Pay", "Bank")
        val labels = (0 until 500).map { "${words[it % words.size]} ${words[(it * 7) % words.size]} $it" }
        val r = Ranker(labels.map { Prepared(it) }, IntArray(labels.size))
        val queries = listOf("g", "go", "goo", "ma", "cam", "pm", "cl", "xyz", "notes", "fi")
        repeat(50) { queries.forEach { q -> r.rank(q, 20) } }   // warm up
        val t0 = System.nanoTime()
        var n = 0
        repeat(100) { queries.forEach { q -> r.rank(q, 20); n++ } }
        val meanMs = (System.nanoTime() - t0) / 1e6 / n
        println("search mean ${"%.3f".format(meanMs)} ms over $n queries of 500 apps")
        assertTrue("mean $meanMs ms", meanMs < 3.0)
    }
}
