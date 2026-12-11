package dev.oneform.launcher.model

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle

/** One launchable activity of one user profile. */
data class ComponentKey(val component: ComponentName, val user: UserHandle) {
    val packageName: String get() = component.packageName
    override fun toString() = "${component.flattenToShortString()}#${user.hashCode()}"
}

/** Which profile an app belongs to (PLAN 10 T4): the main user, a work profile, or the private space (API 35+). */
enum class Profile { MAIN, WORK, PRIVATE }

/**
 * An app as the drawer and search see it. [info] is kept for icon loading and launching. [suspended]: paused by the
 * system or a wellbeing app (DESIGN 11).
 */
class AppEntry(
    val key: ComponentKey,
    val label: String,
    val info: LauncherActivityInfo,
    val profile: Profile = Profile.MAIN,
    val suspended: Boolean = false,
) {
    val packageName: String get() = key.packageName

    fun withLabel(label: String) = AppEntry(key, label, info, profile, suspended)
}
