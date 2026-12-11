package dev.oneform.launcher.core.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PLAN 10 T3: session and package event sequences -> placement decision. */
class InstallTrackerTest {
    private var now = 1_000_000_000L
    private val tracker = InstallTracker<Int>({ now })
    private val maps = InstallTracker.App("maps", 0)
    private val USER = InstallTracker.INSTALL_REASON_USER

    private val installed = HashMap<InstallTracker.App<Int>, InstallTracker.PackageFacts>()
    private val home = HashSet<InstallTracker.App<Int>>()
    private fun ready(enabled: Boolean = true) = tracker.ready(enabled, { installed[it] }, { it in home })
    private fun install(app: InstallTracker.App<Int>, at: Long = now, updatedAt: Long = at, launchable: Boolean = true) {
        installed[app] = InstallTracker.PackageFacts(at, updatedAt, launchable)
    }

    @Test
    fun commitThenPackage() {
        assertTrue(tracker.onCommitted(maps, USER))
        assertEquals("not installed yet: stays remembered", emptyList<Any>(), ready())
        assertEquals(1, tracker.pendingCount)
        install(maps)
        assertEquals(listOf(maps), ready())
        assertEquals("placed once", emptyList<Any>(), ready())
    }

    @Test
    fun packageThenCommit() {
        install(maps)
        tracker.onCommitted(maps, USER)
        assertEquals(listOf(maps), ready())
    }

    @Test
    fun notUserInitiated() {
        install(maps)
        for (reason in listOf(0, 1, 2, 3)) assertFalse("reason $reason", tracker.onCommitted(maps, reason))
        assertEquals("adb, policy, restore, setup: nothing", emptyList<Any>(), ready())
    }

    @Test
    fun updatesAndOldPackages() {
        install(maps, at = now - 60_000, updatedAt = now)
        tracker.onCommitted(maps, USER)
        assertEquals("an update (or a forged broadcast for an updated app) adds nothing", emptyList<Any>(), ready())

        val old = InstallTracker.App("old", 0)
        install(old, at = now - 3_600_000)
        tracker.onCommitted(old, USER)
        assertEquals("installed an hour ago: a forged broadcast", emptyList<Any>(), ready())
    }

    @Test
    fun settingOffAlreadyOnHomeNotLaunchable() {
        install(maps)
        tracker.onCommitted(maps, USER)
        assertEquals("setting off: dropped", emptyList<Any>(), ready(enabled = false))
        assertEquals("and not placed later either", emptyList<Any>(), ready())

        home += maps
        tracker.onCommitted(maps, USER)
        assertEquals("already on home", emptyList<Any>(), ready())

        val service = InstallTracker.App("service", 0)
        install(service, launchable = false)
        tracker.onCommitted(service, USER)
        assertEquals("no launcher activity", emptyList<Any>(), ready())
    }

    @Test
    fun profilesAndExpiry() {
        val work = InstallTracker.App("maps", 10)
        install(work)
        tracker.onCommitted(work, USER)
        assertEquals("a user-initiated install in a profile counts", listOf(work), ready())

        tracker.onCommitted(maps, USER)
        now += 11 * 60_000L
        install(maps)
        assertEquals("forgotten after ten minutes", emptyList<Any>(), ready())
        assertEquals(0, tracker.pendingCount)
    }
}
