package dev.oneform.launcher.gestures

import dev.oneform.launcher.data.Prefs
import dev.oneform.launcher.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PLAN 10 T2: stored values <-> actions, defaults (DESIGN 5), and settings that reject bad values. */
class GestureMappingTest {
    @Test
    fun roundTrip() {
        val all = GestureAction.FIXED + listOf(
            GestureAction.App("com.android.chrome/com.google.android.apps.chrome.Main", 0),
            GestureAction.App("com.example/.Main", 10),
            GestureAction.Shortcut("com.google.android.gm", "compose:with/odd#chars", 0),
        )
        for (a in all) {
            val back = GestureAction.parse(a.value)
            assertEquals(a.value, a, back)
        }
        val s = GestureAction.parse("shortcut:0:com.google.android.gm:compose:with/odd#chars") as GestureAction.Shortcut
        assertEquals("compose:with/odd#chars", s.id)
        assertEquals("com.google.android.gm", s.packageName)
    }

    @Test
    fun rejects() {
        for (bad in listOf("", "Drawer", "app:", "app:x:com.a/.B", "app:0:noslash", "app:0:/.B", "shortcut:0:pkg",
                "shortcut:x:pkg:id", "shortcut:0::id", "shortcut:0:pkg:", "launch")) {
            assertNull(bad, GestureAction.parse(bad))
        }
    }

    @Test
    fun defaultsMatchDesign() {
        val d = Settings()
        assertEquals(GestureAction.Drawer, GestureAction.parse(d.gestureUp))
        assertEquals(GestureAction.Notifications, GestureAction.parse(d.gestureDown))
        assertEquals(GestureAction.None, GestureAction.parse(d.gestureDoubleTap))
        assertEquals(GestureAction.Edit, GestureAction.parse(d.gesturePinch))
        assertEquals(GestureAction.None, GestureAction.parse(d.gestureHome))
        for (g in GestureAction.Gesture.values()) {
            val v = d.entries().first { it.first == g.key }.second as String
            assertEquals(g.name, g.default, GestureAction.parse(v))
        }
    }

    @Test
    fun settingsValidate() {
        val s = Settings()
        assertEquals("search", Prefs.applyValue(s, "gestureDown", "search")!!.gestureDown)
        assertNull(Prefs.applyValue(s, "gestureDown", "fly"))
        val app = "app:0:com.android.chrome/.Main"
        assertEquals(app, Prefs.applyValue(s, "gestureDoubleTap", app)!!.gestureDoubleTap)
        assertTrue(Prefs.applyValue(s, "badges", "counts")!!.badges == "counts")
        assertNull(Prefs.applyValue(s, "badges", "numbers"))
    }
}
