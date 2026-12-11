package dev.oneform.launcher.core.install

/**
 * "Add new apps to home" (PLAN 10 T3, R7): which installs get an icon. Plain Kotlin (`InstallTrackerTest`).
 *
 * Android sends `PackageInstaller.ACTION_SESSION_COMMITTED` to the default launcher for **new** installs only, with
 * the session's install reason. Only `INSTALL_REASON_USER` counts: `adb install` (unknown), device setup, restore and
 * an admin's bulk provisioning of a work profile never add icons. The commit and the package becoming launchable can
 * arrive in either order, so commits are remembered for [windowMs] and matched against the launchable apps after each
 * refresh. Because the broadcast can be sent by any app, a match also needs a package that was first installed within
 * the window and never updated since ([PackageFacts]), and that is not already on home.
 */
class InstallTracker<U>(private val clock: () -> Long, private val windowMs: Long = 10 * 60_000L) {
    data class App<U>(val packageName: String, val user: U)

    /** What the package manager says about an installed package. */
    class PackageFacts(val firstInstallTime: Long, val lastUpdateTime: Long, val launchable: Boolean)

    private val pending = LinkedHashMap<App<U>, Long>()

    /** A session commit; true when it is remembered (a user-initiated install). */
    fun onCommitted(app: App<U>, installReason: Int): Boolean {
        expire()
        if (installReason != INSTALL_REASON_USER) return false
        pending[app] = clock()
        return true
    }

    /**
     * After the apps were refreshed: the remembered installs that should get an icon now. [facts] is null while the
     * package is not installed yet (it stays remembered); [onHome] says whether its main activity is already placed.
     * [enabled] is the setting: when off, matches are dropped without placing.
     */
    fun ready(enabled: Boolean, facts: (App<U>) -> PackageFacts?, onHome: (App<U>) -> Boolean): List<App<U>> {
        expire()
        val now = clock()
        val out = ArrayList<App<U>>()
        val it = pending.entries.iterator()
        while (it.hasNext()) {
            val (app, _) = it.next()
            val f = facts(app) ?: continue
            it.remove()
            val fresh = now - f.firstInstallTime in 0..windowMs && f.lastUpdateTime == f.firstInstallTime
            if (enabled && fresh && f.launchable && !onHome(app)) out += app
        }
        return out
    }

    val pendingCount: Int get() = pending.size

    private fun expire() {
        val now = clock()
        pending.entries.removeAll { now - it.value > windowMs }
    }

    companion object {
        /** `PackageManager.INSTALL_REASON_USER`. */
        const val INSTALL_REASON_USER = 4
    }
}
