package dev.oneform.launcher.model

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle

/** One launchable activity of one user profile. */
data class ComponentKey(val component: ComponentName, val user: UserHandle) {
    val packageName: String get() = component.packageName
    override fun toString() = "${component.flattenToShortString()}#${user.hashCode()}"
}

/** An app as the drawer and search see it. [info] is kept for icon loading and launching. */
class AppEntry(
    val key: ComponentKey,
    val label: String,
    val info: LauncherActivityInfo,
) {
    val packageName: String get() = key.packageName
}
