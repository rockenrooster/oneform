package dev.oneform.launcher.boot

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultHomeMonitorTest {
    private fun d(was: Boolean, now: Boolean, opt: Boolean) = WatchdogRules.decide(was, now, opt)

    @Test fun table() {
        assertEquals(WatchdogRules.Decision(false, false, true), d(was = true, now = true, opt = true))
        assertEquals(WatchdogRules.Decision(false, true, true), d(was = false, now = true, opt = false))   // became home
        assertEquals(WatchdogRules.Decision(true, true, false), d(was = true, now = false, opt = true))   // lost, opted in
        assertEquals(WatchdogRules.Decision(false, true, false), d(was = true, now = false, opt = false)) // lost, log only
        assertEquals(WatchdogRules.Decision(false, false, false), d(was = false, now = false, opt = true))
    }

    @Test fun oneLossOneNotification() {
        val first = d(was = true, now = false, opt = true)
        val second = d(was = first.wasHeldAfter, now = false, opt = true)
        assertEquals(true, first.notify)
        assertEquals(false, second.notify)
    }
}
