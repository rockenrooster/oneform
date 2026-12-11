package dev.oneform.launcher.model

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.util.Log
import dev.oneform.launcher.icons.IconLoader
import java.lang.ref.WeakReference

/**
 * The single writer of launcher state, on the model thread (PLAN 6.3). Phase 01: the layout is generated from the app
 * list (dock from [DefaultApps], pages in label order); phase 02 stores it in `oneform.db`.
 *
 * Load order: apps -> layout -> icons of the dock and the first page -> bind (the first frame is a complete page)
 * -> drawer list -> remaining icons.
 */
class LauncherModel(
    private val context: Context,
    private val handler: Handler,
    private val repo: AppsRepository,
    private val icons: IconLoader,
) {
    /** Main-thread callbacks. */
    interface Callbacks {
        fun bindHome(layout: HomeLayout)
        fun bindApps(apps: List<AppEntry>)
        fun iconsUpdated()
    }

    data class Grid(val cols: Int, val rows: Int, val dockCount: Int)

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var callbacks: WeakReference<Callbacks>? = null
    @Volatile var grid = Grid(5, 6, 5)
    private val reloadTask = Runnable { reload() }

    /** Main thread. Starts (or restarts) a load for [cb]. */
    fun start(cb: Callbacks) {
        Log.d(TAG, "start ${cb.hashCode()}")
        callbacks = WeakReference(cb)
        handler.removeCallbacks(reloadTask)
        handler.post(reloadTask)
    }

    fun stop(cb: Callbacks) {
        if (callbacks?.get() === cb) callbacks = null
    }

    private fun post(action: (Callbacks) -> Unit) {
        main.post { callbacks?.get()?.let(action) }
    }

    private fun reload() {
        Trace.beginSection("of.loadApps")
        val apps = repo.loadAll()
        Trace.endSection()
        val byKey = apps.associateBy { it.key }
        val layout = buildLayout(apps)

        Trace.beginSection("of.firstIcons")
        val first = layout.items.filter { it.container == ItemInfo.CONTAINER_DOCK || it.page == 0 }
        for (item in first) if (item is AppItem) byKey[item.key]?.let { runCatching { icons.loadSync(it) } }
        Trace.endSection()
        Log.d(TAG, "loaded ${apps.size} apps, ${layout.items.size} items; binding ${callbacks?.get()?.hashCode()}")
        post { it.bindHome(layout) }
        post { it.bindApps(apps) }

        // Everything else: remaining pages, then the drawer.
        for (item in layout.items) if (item is AppItem) byKey[item.key]?.let { runCatching { icons.loadSync(it) } }
        for (entry in apps) runCatching { icons.loadSync(entry) }
        post { it.iconsUpdated() }

        repo.listen { scheduleReload() }
    }

    private fun scheduleReload() {
        // Coalesce bursts of package events (an update sends several).
        handler.removeCallbacks(reloadTask)
        handler.postDelayed(reloadTask, 150)
    }

    private companion object {
        const val TAG = "OFModel"
    }

    private fun buildLayout(apps: List<AppEntry>): HomeLayout {
        val (cols, rows, dockCount) = grid
        val items = ArrayList<ItemInfo>()
        var id = 1L
        val docked = HashSet<ComponentKey>()
        val dockPackages = DefaultApps.dockPackages(context)
        for (pkg in dockPackages) {
            if (docked.size >= dockCount) break
            val entry = apps.firstOrNull { it.packageName == pkg && it.key !in docked } ?: continue
            items += AppItem(id++, ItemInfo.CONTAINER_DOCK, 0, docked.size * 2, 0, key = entry.key, title = entry.label)
            docked += entry.key
        }
        val perPage = cols * rows
        var index = 0
        for (entry in apps) {
            if (entry.key in docked) continue
            val page = index / perPage
            val cell = index % perPage
            items += AppItem(
                id++, ItemInfo.CONTAINER_WORKSPACE, page, (cell % cols) * 2, (cell / cols) * 2,
                key = entry.key, title = entry.label,
            )
            index++
        }
        val pages = maxOf(1, (index + perPage - 1) / perPage)
        return HomeLayout(pages, items)
    }
}
