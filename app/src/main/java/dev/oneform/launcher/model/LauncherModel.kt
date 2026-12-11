package dev.oneform.launcher.model

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.util.Log
import dev.oneform.launcher.UnlockGate
import dev.oneform.launcher.core.grid.GridMigration
import dev.oneform.launcher.data.IconDb
import dev.oneform.launcher.data.ItemDao
import dev.oneform.launcher.data.ItemRow
import dev.oneform.launcher.data.LauncherDb
import dev.oneform.launcher.data.Prefs
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.data.UserSerials
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.ui.Dimens
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * The single writer of launcher state, on the model thread (PLAN 6.3). Load order: preferences -> all items (one
 * query) -> cached icons of the dock and the default page -> **bind** (the first frame is a complete page) -> the other
 * pages -> `LauncherApps` -> reconcile (removed apps, new labels, stale icons) -> drawer.
 *
 * The UI gets immutable snapshots; every write goes through this class.
 */
class LauncherModel(
    private val context: Context,
    private val handler: Handler,
    private val gate: UnlockGate,
    private val icons: IconLoader,
    private val serials: UserSerials,
    private val repo: () -> AppsRepository,
) {
    /** Main-thread callbacks. */
    interface Callbacks {
        fun bindSettings(settings: Settings)
        fun bindLayout(layout: HomeLayout, complete: Boolean)
        fun bindApps(apps: List<AppEntry>)
        fun iconsUpdated()
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var callbacks: WeakReference<Callbacks>? = null

    // ---- model-thread state ------------------------------------------------------------------------------------
    private lateinit var prefs: Prefs
    private lateinit var itemDao: ItemDao
    private lateinit var iconDb: IconDb
    private var settings = Settings()
    private val items = ArrayList<ItemInfo>()
    private var pageCount = 1
    private var apps: List<AppEntry> = emptyList()
    private var launchable: Set<ComponentKey> = emptySet()
    private var loaded = false
    private val refreshTask = Runnable { refreshApps() }

    /** The last settings snapshot, readable from any thread. */
    @Volatile var currentSettings = Settings()
        private set

    // ---- lifecycle ---------------------------------------------------------------------------------------------

    /** Main thread. Binds [cb]: loads on the first call, rebinds from memory afterwards. */
    fun start(cb: Callbacks) {
        Log.d(TAG, "start ${cb.hashCode()}")
        callbacks = WeakReference(cb)
        handler.post { if (loaded) rebind() else load() }
    }

    fun stop(cb: Callbacks) {
        if (callbacks?.get() === cb) callbacks = null
    }

    private fun post(action: (Callbacks) -> Unit) {
        main.post { callbacks?.get()?.let(action) }
    }

    // ---- loading -----------------------------------------------------------------------------------------------

    private fun load() {
        gate.assertUnlocked("LauncherDb")
        Trace.beginSection("of.loadPrefs")
        prefs = Prefs(context)
        settings = prefs.load()
        currentSettings = settings
        Trace.endSection()
        val db = LauncherDb(context)
        itemDao = ItemDao(db)
        iconDb = IconDb(context)
        icons.iconDb = iconDb
        icons.sizePx = iconSizePx(settings)
        post { it.bindSettings(settings) }

        if (!prefs.layoutInitialized) {
            apps = repo().loadAll()
            createFreshLayout()
        }

        Trace.beginSection("of.loadItems")
        loadItems()
        Trace.endSection()

        Trace.beginSection("of.bindFirst")
        val current = settings.defaultPage.coerceIn(0, pageCount - 1)
        val first = items.filter { it.inDock || it.page == current }
        val firstKeys = first.mapNotNull { (it as? AppItem)?.key }.distinct()
        val found = icons.preload(firstKeys, hardware = false)
        if (found.size < firstKeys.size) {
            // Cold icon cache (first run, size change): render what the first page needs now.
            if (apps.isEmpty()) apps = repo().loadAll()
            val byKey = apps.associateBy { it.key }
            for (k in firstKeys) if (k !in found) byKey[k]?.let { runCatching { icons.loadSync(it) } }
        }
        val firstLayout = HomeLayout(pageCount, first)
        Trace.endSection()
        post { it.bindLayout(firstLayout, complete = false) }
        Log.d(TAG, "bindFirst posted: ${first.size} items, ${found.size}/${firstKeys.size} icons cached")

        icons.preload(items.mapNotNull { (it as? AppItem)?.key })
        val all = HomeLayout(pageCount, items.toList())
        post { it.bindLayout(all, complete = true) }

        Trace.beginSection("of.loadApps")
        if (apps.isEmpty()) apps = repo().loadAll()
        Trace.endSection()
        Log.d(TAG, "loadApps: ${apps.size} apps")
        reconcile()
        loaded = true
        repo().listen { scheduleRefresh() }
    }

    private fun rebind() {
        post { it.bindSettings(settings) }
        post { it.bindLayout(visibleLayout(), complete = true) }
        post { it.bindApps(apps) }
    }

    private fun loadItems() {
        items.clear()
        for (row in itemDao.loadAll()) toItem(row)?.let { items += it }
        updatePageCount()
    }

    private fun updatePageCount() {
        val maxPage = items.filter { !it.inDock }.maxOfOrNull { it.page } ?: 0
        pageCount = maxOf(1, maxPage + 1, settings.defaultPage + 1)
    }

    private fun toItem(row: ItemRow): ItemInfo? = when (row.type) {
        ItemRow.TYPE_APP -> {
            val cn = row.component?.let { ComponentName.unflattenFromString(it) }
            val user = serials.user(row.user)
            if (cn == null || user == null) null
            else AppItem(row.id, row.container, row.page, row.x, row.y, row.w, row.h, ComponentKey(cn, user), row.title ?: cn.packageName)
        }
        else -> null   // shortcuts, folders, widgets: later phases
    }

    private fun appRow(key: ComponentKey, title: String, container: Int, page: Int, x: Int, y: Int) = ItemRow(
        type = ItemRow.TYPE_APP, container = container, page = page, x = x, y = y, w = 2, h = 2,
        user = serials.serial(key.user), component = key.component.flattenToString(),
        packageName = key.packageName, title = title,
    )

    /** First run (DESIGN 9 "A fresh layout"): the dock gets the default apps; page 0 stays empty. */
    private fun createFreshLayout() {
        val dock = DefaultApps.dockPackages(context)
        var slot = 0
        itemDao.inTransaction {
            for (pkg in dock) {
                if (slot >= settings.dockCount) break
                val entry = apps.firstOrNull { it.packageName == pkg } ?: continue
                itemDao.insert(appRow(entry.key, entry.label, ItemInfo.CONTAINER_DOCK, 0, slot * 2, 0))
                slot++
            }
        }
        prefs.layoutInitialized = true
    }

    /**
     * After `LauncherApps` answers: remove items whose package is gone, keep items of installed but not launchable
     * apps hidden (disabled, being updated), refresh labels and stale icons, publish the drawer.
     */
    private fun reconcile() {
        Trace.beginSection("of.reconcile")
        val pm = context.packageManager
        val installed = HashMap<String, Long>()
        @Suppress("DEPRECATION")
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
        for (p in pm.getInstalledPackages(flags)) installed[p.packageName] = p.lastUpdateTime
        val byKey = apps.associateBy { it.key }
        launchable = byKey.keys

        var layoutChanged = false
        val gone = items.filter { it is AppItem && it.key.packageName !in installed }
        if (gone.isNotEmpty()) {
            itemDao.delete(gone.map { it.id })
            items.removeAll(gone.toSet())
            layoutChanged = true
        }
        for (i in items.indices) {
            val item = items[i] as? AppItem ?: continue
            val label = byKey[item.key]?.label ?: continue
            if (label != item.title) {
                itemDao.updateTitle(item.id, label)
                items[i] = item.copy(title = label)
                layoutChanged = true
            }
        }
        if (layoutChanged) updatePageCount()
        post { it.bindLayout(visibleLayout(), complete = true) }
        post { it.bindApps(apps) }
        Trace.endSection()

        // Icons: re-render what is stale, store it, drop what no longer exists.
        val versions = iconDb.versions()
        var iconsChanged = false
        val keep = HashSet<IconDb.Key>(apps.size)
        for (entry in apps) {
            val dbKey = icons.dbKey(entry.key)
            keep += dbKey
            val version = "${installed[entry.packageName] ?: 0}:${icons.sizePx}"
            if (versions[dbKey] == version) continue   // cached and current; decoded on demand
            val bitmap = runCatching { icons.render(entry) }.getOrNull() ?: continue
            iconDb.put(dbKey, version, entry.label, bitmap)
            icons.put(entry.key, bitmap)
            iconsChanged = true
        }
        iconDb.deleteMissing(keep)
        if (iconsChanged) post { it.iconsUpdated() }
    }

    private fun visibleLayout(): HomeLayout =
        HomeLayout(pageCount, items.filter { it !is AppItem || launchable.isEmpty() || it.key in launchable })

    private fun scheduleRefresh() {
        // Coalesce bursts of package events (an update sends several).
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 150)
    }

    private fun refreshApps() {
        apps = repo().loadAll()
        reconcile()
    }

    // ---- settings and edits ------------------------------------------------------------------------------------

    /** Changes the grid size, moving items with [GridMigration]. */
    fun setGrid(cols: Int, rows: Int) = handler.post {
        if (!loaded) return@post
        applySettings(settings.copy(
            cols = cols.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
            rows = rows.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
        ))
    }

    /** Sets one preference from text (debug `set`, later the settings screen). */
    fun setValue(key: String, value: String) = handler.post {
        if (!loaded) return@post
        val next = runCatching { prefs.withValue(settings, key, value) }.getOrNull() ?: return@post
        applySettings(next)
    }

    private fun applySettings(next: Settings) {
        val prev = settings
        if (next == prev) return
        if (next.cols != prev.cols || next.rows != prev.rows) migrateGrid(next)
        settings = next
        currentSettings = next
        prefs.save(next)
        post { it.bindSettings(next) }
        post { it.bindLayout(visibleLayout(), complete = true) }
        if (iconSizePx(next) != iconSizePx(prev)) {
            icons.sizePx = iconSizePx(next)
            reconcile()
            post { it.iconsUpdated() }
        }
    }

    private fun migrateGrid(next: Settings) {
        val workspace = items.filter { !it.inDock }
        val result = GridMigration.resize(
            workspace.map { GridMigration.Item(it.id, it.page, it.rect) },
            next.cols * 2, next.rows * 2, pageCount, next.step,
        )
        val byId = items.associateBy { it.id }
        itemDao.inTransaction {
            for (m in result.items) {
                val old = byId.getValue(m.id)
                if (old.page == m.page && old.rect == m.rect) continue
                itemDao.updatePosition(m.id, old.container, m.page, m.rect.x, m.rect.y, m.rect.w, m.rect.h, 0)
                items[items.indexOf(old)] = old.moved(old.container, m.page, m.rect.x, m.rect.y, m.rect.w, m.rect.h)
            }
        }
        updatePageCount()
        Log.d(TAG, "grid ${next.cols}x${next.rows}: ${result.moved} moved, ${result.addedPages} pages added")
    }

    private fun iconSizePx(s: Settings) = (context.resources.displayMetrics.density * Dimens.ICON * s.iconScale).roundToInt()

    // ---- layout edits (phase 03) -------------------------------------------------------------------------------

    /** A new position for an existing item. */
    data class ItemMove(val id: Long, val container: Int, val page: Int, val x: Int, val y: Int)

    /** The state before the last destructive edit: the whole layout and the settings (one level of undo). */
    private class UndoEntry(val token: Long, val rows: List<ItemRow>, val settings: Settings)
    private var undoEntry: UndoEntry? = null
    private var undoCounter = 0L

    private fun snapshot(): Long {
        val token = ++undoCounter
        undoEntry = UndoEntry(token, itemDao.loadAll(), settings)
        return token
    }

    /** Moves items in one transaction (a drop with its displaced neighbours). */
    fun moveItems(moves: List<ItemMove>) = handler.post {
        if (!loaded || moves.isEmpty()) return@post
        itemDao.inTransaction {
            for (m in moves) {
                val i = items.indexOfFirst { it.id == m.id }
                if (i < 0) continue
                val old = items[i]
                itemDao.updatePosition(m.id, m.container, m.page, m.x, m.y, old.w, old.h, 0)
                items[i] = old.moved(m.container, m.page, m.x, m.y)
            }
        }
        updatePageCount()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    /** Adds an app (dropped from the drawer) and applies the moves it caused. */
    fun addApp(key: ComponentKey, title: String, container: Int, page: Int, x: Int, y: Int, displaced: List<ItemMove>) =
        handler.post {
            if (!loaded) return@post
            itemDao.inTransaction {
                for (m in displaced) {
                    val old = items.firstOrNull { it.id == m.id } ?: continue
                    itemDao.updatePosition(m.id, m.container, m.page, m.x, m.y, old.w, old.h, 0)
                }
                itemDao.insert(appRow(key, title, container, page, x, y))
            }
            loadItems()
            post { it.bindLayout(visibleLayout(), complete = true) }
        }

    /** Removes an item; [onUndoable] gets the undo token on the main thread. */
    fun removeItem(id: Long, onUndoable: (Long) -> Unit) = handler.post {
        if (!loaded) return@post
        val token = snapshot()
        itemDao.delete(listOf(id))
        items.removeAll { it.id == id }
        updatePageCount()
        post { it.bindLayout(visibleLayout(), complete = true) }
        main.post { onUndoable(token) }
    }

    /** Deletes a page and its items; later pages move up. */
    fun deletePage(page: Int, onUndoable: (Long) -> Unit) = handler.post {
        if (!loaded) return@post
        val token = snapshot()
        itemDao.inTransaction {
            val doomed = items.filter { !it.inDock && it.page == page }.map { it.id }
            itemDao.delete(doomed)
            for (it in items) if (!it.inDock && it.page > page) {
                itemDao.updatePosition(it.id, it.container, it.page - 1, it.x, it.y, it.w, it.h, 0)
            }
        }
        // The default page keeps pointing at the same page, or the one that took the deleted page's place.
        val lastPage = (items.filter { !it.inDock && it.page != page }.maxOfOrNull { if (it.page > page) it.page - 1 else it.page } ?: 0)
        val newDefault = (if (settings.defaultPage > page) settings.defaultPage - 1 else settings.defaultPage)
            .coerceIn(0, lastPage)
        if (newDefault != settings.defaultPage) {
            val next = settings.copy(defaultPage = newDefault)
            settings = next
            currentSettings = next
            prefs.save(next)
            post { it.bindSettings(next) }
        }
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
        main.post { onUndoable(token) }
    }

    fun setDefaultPage(page: Int) = setValue("defaultPage", page.toString())

    /** Grid, icon size and subgrid from edit mode's grid panel, with undo. */
    fun applyGrid(cols: Int, rows: Int, iconScale: Float, subgrid: Boolean, onUndoable: (Long) -> Unit) = handler.post {
        if (!loaded) return@post
        val token = snapshot()
        applySettings(settings.copy(
            cols = cols.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
            rows = rows.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
            iconScale = iconScale.coerceIn(0.6f, 1.3f), subgrid = subgrid,
        ))
        main.post { onUndoable(token) }
    }

    /** Restores the state before the edit that returned [token], if it is still the last one. */
    fun undo(token: Long) = handler.post {
        val u = undoEntry?.takeIf { it.token == token } ?: return@post
        undoEntry = null
        itemDao.inTransaction {
            itemDao.deleteAll()
            for (row in u.rows) itemDao.insert(row)
        }
        if (u.settings != settings) {
            val prevSize = iconSizePx(settings)
            settings = u.settings
            currentSettings = u.settings
            prefs.save(u.settings)
            post { it.bindSettings(u.settings) }
            if (iconSizePx(u.settings) != prevSize) {
                icons.sizePx = iconSizePx(u.settings)
                reconcile()
            }
        }
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
        post { it.iconsUpdated() }
    }

    // ---- debug commands (scripts\device.ps1) -------------------------------------------------------------------

    /** Replaces the workspace with [pages] pages of apps (repeating), for tests and performance runs. */
    fun debugSeed(pages: Int) = handler.post {
        if (!loaded || apps.isEmpty()) return@post
        val perPage = settings.cols * settings.rows
        val docked = items.filter { it.inDock }.mapNotNull { (it as? AppItem)?.key }.toSet()
        val pool = apps.filter { it.key !in docked }.ifEmpty { apps }
        itemDao.inTransaction {
            itemDao.delete(items.filter { !it.inDock }.map { it.id })
            var n = 0
            for (p in 0 until pages) for (c in 0 until perPage) {
                val e = pool[n++ % pool.size]
                itemDao.insert(appRow(e.key, e.label, ItemInfo.CONTAINER_WORKSPACE, p, (c % settings.cols) * 2, (c / settings.cols) * 2))
            }
        }
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    /** Adds one app at an exact unit position (acceptance: odd x renders half a cell to the right). */
    fun debugPlace(packageName: String, page: Int, x: Int, y: Int) = handler.post {
        val e = apps.firstOrNull { it.packageName == packageName } ?: return@post
        itemDao.insert(appRow(e.key, e.label, ItemInfo.CONTAINER_WORKSPACE, page, x, y))
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    fun debugClearLayout() = handler.post {
        if (!loaded) return@post
        itemDao.deleteAll()
        createFreshLayout()
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    /** The layout as the database holds it, for `dump`. Model thread; blocks the caller at most [timeoutMs]. */
    fun debugItems(timeoutMs: Long = 1000): List<ItemInfo> {
        if (Looper.myLooper() == handler.looper) return items.toList()
        val latch = java.util.concurrent.CountDownLatch(1)
        var out: List<ItemInfo> = emptyList()
        handler.post { out = items.toList(); latch.countDown() }
        latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        return out
    }

    private companion object {
        const val TAG = "OFModel"
    }
}
