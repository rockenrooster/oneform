package dev.oneform.launcher.boot

/**
 * The default-home watchdog's decision (PLAN 5.3 M2), plain Kotlin for `DefaultHomeMonitorTest`. One loss gives one
 * notification (only when opted in) and clears the memory, so a deliberate change of home app is reported once and
 * never again until OneForm is home again.
 */
object WatchdogRules {
    data class Decision(val notify: Boolean, val log: Boolean, val wasHeldAfter: Boolean)

    fun decide(wasHeld: Boolean, heldNow: Boolean, optedIn: Boolean): Decision = when {
        heldNow -> Decision(notify = false, log = !wasHeld, wasHeldAfter = true)
        wasHeld -> Decision(notify = optedIn, log = true, wasHeldAfter = false)
        else -> Decision(notify = false, log = false, wasHeldAfter = false)
    }
}
