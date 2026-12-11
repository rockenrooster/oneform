package dev.oneform.launcher.model

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Process
import android.os.UserHandle
import java.text.Collator

/**
 * Launchable apps from `LauncherApps`, on the model thread only. Phase 01: the main profile; work profile and private
 * space come in phase 10.
 */
class AppsRepository(context: Context, private val handler: Handler) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val mainUser: UserHandle = Process.myUserHandle()
    private var callback: LauncherApps.Callback? = null

    fun loadAll(): List<AppEntry> {
        val collator = Collator.getInstance()
        return launcherApps.getActivityList(null, mainUser)
            .map { AppEntry(ComponentKey(it.componentName, it.user), it.label.toString().trim(), it) }
            .sortedWith { a, b -> collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.key.toString().compareTo(b.key.toString()) }
    }

    /** [onChanged] runs on the model thread with the package that changed (null: several or unknown). */
    fun listen(onChanged: (String?) -> Unit, onShortcuts: (String, UserHandle) -> Unit = { _, _ -> }) {
        if (callback != null) return
        val cb = object : LauncherApps.Callback() {
            override fun onShortcutsChanged(
                packageName: String, shortcuts: MutableList<android.content.pm.ShortcutInfo>, user: UserHandle,
            ) = onShortcuts(packageName, user)
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChanged(null)
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChanged(null)
            override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = onChanged(null)
            override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = onChanged(null)
        }
        callback = cb
        launcherApps.registerCallback(cb, handler)
    }
}
