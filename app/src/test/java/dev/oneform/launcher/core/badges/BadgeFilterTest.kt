package dev.oneform.launcher.core.badges

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** PLAN 10 T1: notification flags -> counted or not; per-app totals and the newest notification. */
class BadgeFilterTest {
    private fun f(badge: Boolean = true, summary: Boolean = false, ongoing: Boolean = false, title: Boolean = true, text: Boolean = true) =
        BadgeFilter.Flags(badge, summary, ongoing, title, text)

    @Test
    fun filterTable() {
        val table = listOf(
            "plain message" to (f() to true),
            "title only" to (f(text = false) to true),
            "text only" to (f(title = false) to true),
            "no title, no text" to (f(title = false, text = false) to false),
            "badge not allowed by the ranking" to (f(badge = false) to false),
            "group summary" to (f(summary = true) to false),
            "ongoing (media, navigation, service)" to (f(ongoing = true) to false),
            "ongoing summary" to (f(summary = true, ongoing = true) to false),
        )
        for ((name, case) in table) assertEquals(name, case.second, BadgeFilter.counts(case.first))
    }

    @Test
    fun weightsAndText() {
        assertEquals(1, BadgeFilter.weight(0))
        assertEquals(1, BadgeFilter.weight(-3))
        assertEquals(7, BadgeFilter.weight(7))
        assertEquals(999, BadgeFilter.weight(5000))
        assertEquals("5", BadgeFilter.countText(5))
        assertEquals("99", BadgeFilter.countText(99))
        assertEquals("99+", BadgeFilter.countText(100))
    }

    @Test
    fun totals() {
        val t = BadgeTable<Int>()
        val gmail = BadgeTable.App("gmail", 0)
        val gmailWork = BadgeTable.App("gmail", 10)
        fun e(key: String, app: BadgeTable.App<Int>, number: Int = 0, time: Long = 0, counted: Boolean = true) =
            BadgeTable.Entry(key, app, number, time, "t$key", null, counted)
        t.put(e("a", gmail, time = 1))
        t.put(e("b", gmail, number = 4, time = 3))
        t.put(e("c", gmail, time = 2))
        t.put(e("s", gmail, time = 9, counted = false))   // a summary: no count, never the newest
        t.put(e("w", gmailWork, time = 5))
        val b = t.badges()
        assertEquals(6, b[gmail]!!.count)
        assertEquals(3, b[gmail]!!.notifications)
        assertEquals("b", b[gmail]!!.newest.key)
        assertEquals("users are separate", 1, b[gmailWork]!!.count)

        t.put(e("b", gmail, number = 1, time = 3))   // updated in place
        assertEquals(3, t.badges()[gmail]!!.count)
        t.remove("a"); t.remove("b"); t.remove("c")
        assertNull("cancelled: no badge", t.badges()[gmail])
    }
}
