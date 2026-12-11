package dev.oneform.launcher.model

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.UserHandle

/**
 * App shortcuts through `LauncherApps` (R6). Only the default home app may query them
 * (`hasShortcutHostPermission`). `pinShortcuts` replaces the whole pinned set of a package for this launcher, so
 * callers always pass every shortcut id of that package still on the home screen. Model thread, except [start].
 */
class ShortcutRepository(context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val densityDpi = context.resources.displayMetrics.densityDpi

    fun hasPermission(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    /** Up to four shortcuts for the long-press menu: manifest ones first, then dynamic, each by rank. */
    fun forActivity(component: ComponentName, user: UserHandle): List<ShortcutInfo> {
        if (!hasPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(component.packageName)
            .setActivity(component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        return runCatching { launcherApps.getShortcuts(q, user) }.getOrNull().orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy<ShortcutInfo>({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .take(MAX_IN_MENU)
    }

    /** The current state of [ids] of [packageName] (pinned, dynamic or manifest). */
    fun find(packageName: String, ids: List<String>, user: UserHandle): List<ShortcutInfo> {
        if (!hasPermission() || ids.isEmpty()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(packageName)
            .setShortcutIds(ids)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
        return runCatching { launcherApps.getShortcuts(q, user) }.getOrNull().orEmpty()
    }

    fun pin(packageName: String, ids: List<String>, user: UserHandle) {
        if (!hasPermission()) return
        runCatching { launcherApps.pinShortcuts(packageName, ids, user) }
    }

    /** The shortcut's icon rendered at [sizePx] (software bitmap: it is also stored in `items.icon`). */
    fun icon(info: ShortcutInfo, sizePx: Int): Bitmap? {
        val d = runCatching { launcherApps.getShortcutIconDrawable(info, densityDpi) }.getOrNull() ?: return null
        val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(Canvas(b))
        return b
    }

    /** Main thread: starts a shortcut from the home screen. */
    fun start(packageName: String, id: String, user: UserHandle, bounds: Rect?, options: ActivityOptions?): Boolean =
        runCatching {
            launcherApps.startShortcut(packageName, id, bounds, options?.toBundle(), user)
            true
        }.getOrDefault(false)

    companion object {
        const val MAX_IN_MENU = 4
    }
}
