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
import dev.oneform.launcher.data.OverrideDao
import dev.oneform.launcher.core.folder.FolderRules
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
    private val shortcuts: () -> ShortcutRepository,
    private val widgetHost: () -> dev.oneform.launcher.widgets.WidgetHost,
) {
    /** Main-thread callbacks. */
    interface Callbacks {
        fun bindSettings(settings: Settings)
        fun bindLayout(layout: HomeLayout, complete: Boolean)
        fun bindApps(apps: List<AppEntry>)
        fun iconsUpdated()
        /** Launch counts for search ranking, the frequent row and the "most used" sort (phase 06). */
        fun bindUsage(usage: Map<ComponentKey, dev.oneform.launcher.data.UsageDao.Usage>) {}
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var callbacks: WeakReference<Callbacks>? = null

    // ---- model-thread state ------------------------------------------------------------------------------------
    private lateinit var prefs: Prefs
    private lateinit var itemDao: ItemDao
    private lateinit var iconDb: IconDb
    private lateinit var overrideDao: OverrideDao
    private lateinit var usageDao: dev.oneform.launcher.data.UsageDao
    private var usage: Map<Pair<String, Long>, dev.oneform.launcher.data.UsageDao.Usage> = emptyMap()
    private var labelOverrides: Map<Pair<String, Long>, String> = emptyMap()
    private var settings = Settings()
    private val items = ArrayList<ItemInfo>()
    private var pageCount = 1
    private var apps: List<AppEntry> = emptyList()
    private var launchable: Set<ComponentKey> = emptySet()
    private var loaded = false
    private var widgetIdsCleaned = false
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

    /** Loads without a home screen (Settings opened first): binds nothing. */
    fun ensureLoaded() = handler.post { if (!loaded) load() }

    /** Main thread: called with each new settings snapshot (Settings screens). */
    val settingsListeners = java.util.concurrent.CopyOnWriteArraySet<(Settings) -> Unit>()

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
        overrideDao = OverrideDao(db)
        usageDao = dev.oneform.launcher.data.UsageDao(db)
        usage = usageDao.loadAll()
        labelOverrides = overrideDao.loadAll().mapNotNull { (k, o) -> o.label?.let { k to it } }.toMap()
        iconDb = IconDb(context)
        icons.iconDb = iconDb
        icons.sizePx = iconSizePx(settings)
        post { it.bindSettings(settings) }
        val loadedSettings = settings
        main.post { settingsListeners.forEach { it(loadedSettings) } }

        if (!prefs.layoutInitialized) {
            apps = loadApps()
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
            if (apps.isEmpty()) apps = loadApps()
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
        if (apps.isEmpty()) apps = loadApps()
        Trace.endSection()
        Log.d(TAG, "loadApps: ${apps.size} apps")
        reconcile()
        loaded = true
        repo().listen({ scheduleRefresh() }, { pkg, user -> handler.post { refreshShortcuts(pkg, user) } })
    }

    /** Apps from `LauncherApps` with the user's label overrides applied (phase 04 "Edit"). */
    private fun loadApps(): List<AppEntry> {
        val list = repo().loadAll()
        if (labelOverrides.isEmpty()) return list
        val collator = java.text.Collator.getInstance()
        return list.map { e ->
            labelOverrides[e.key.component.flattenToString() to serials.serial(e.key.user)]
                ?.let { AppEntry(e.key, it, e.info) } ?: e
        }.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    private fun rebind() {
        post { it.bindSettings(settings) }
        post { it.bindLayout(visibleLayout(), complete = true) }
        post { it.bindApps(apps) }
        postUsage()
    }

    private fun postUsage() {
        val byKey = HashMap<ComponentKey, dev.oneform.launcher.data.UsageDao.Usage>()
        for (e in apps) usage[e.key.component.flattenToString() to serials.serial(e.key.user)]?.let { byKey[e.key] = it }
        post { it.bindUsage(byKey) }
    }

    /** Every launch, from anywhere (phase 06). */
    fun recordLaunch(key: ComponentKey) = handler.post {
        if (!loaded) return@post
        val comp = key.component.flattenToString()
        val serial = serials.serial(key.user)
        val now = System.currentTimeMillis()
        usageDao.recordLaunch(comp, serial, now)
        val old = usage[comp to serial]
        usage = usage + ((comp to serial) to dev.oneform.launcher.data.UsageDao.Usage((old?.launches ?: 0) + 1, now))
        postUsage()
    }

    /** Every app's menu shortcuts, for search (indexed once, on the first search). */
    fun loadSearchShortcuts(onResult: (List<Pair<android.content.pm.ShortcutInfo, AppEntry>>) -> Unit) = handler.post {
        val out = ArrayList<Pair<android.content.pm.ShortcutInfo, AppEntry>>()
        if (shortcuts().hasPermission()) for (e in apps) for (s in shortcuts().forActivity(e.key.component, e.key.user)) out += s to e
        main.post { onResult(out) }
    }

    private fun loadItems() {
        items.clear()
        for (row in itemDao.loadAll()) toItem(row)?.let { items += it }
        updatePageCount()
    }

    private fun updatePageCount() {
        val maxPage = items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE }.maxOfOrNull { it.page } ?: 0
        pageCount = maxOf(1, maxPage + 1, settings.defaultPage + 1)
    }

    private fun toItem(row: ItemRow): ItemInfo? = when (row.type) {
        ItemRow.TYPE_APP -> {
            val cn = row.component?.let { ComponentName.unflattenFromString(it) }
            val user = serials.user(row.user)
            if (cn == null || user == null) null
            else AppItem(row.id, row.container, row.page, row.x, row.y, row.w, row.h, ComponentKey(cn, user), row.title ?: cn.packageName, row.rank)
        }
        ItemRow.TYPE_SHORTCUT -> {
            val user = serials.user(row.user)
            val pkg = row.packageName
            val sid = row.shortcutId
            if (user == null || pkg == null || sid == null) null
            else ShortcutItem(row.id, row.container, row.page, row.x, row.y, row.w, row.h, pkg, sid, user,
                row.title ?: "", row.icon?.let { IconDb.decode(it) }, row.rank)
        }
        ItemRow.TYPE_FOLDER -> FolderItem(row.id, row.container, row.page, row.x, row.y, row.w, row.h, row.title ?: "")
        ItemRow.TYPE_WIDGET -> {
            val cn = row.component?.let { ComponentName.unflattenFromString(it) }
            val user = serials.user(row.user)
            if (cn == null || user == null) null
            else WidgetItem(row.id, row.container, row.page, row.x, row.y, row.w, row.h, row.widgetId, cn, user, row.restore)
        }
        else -> null
    }

    private fun ItemInfo.ranked(r: Int): ItemInfo = when (this) {
        is AppItem -> copy(rank = r)
        is ShortcutItem -> copy(rank = r)
        else -> this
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
            normalizeFolders()
            layoutChanged = true
        }
        // Widgets of uninstalled providers become "App not installed" placeholders; back again, "Tap to set up".
        for (i in items.indices) {
            val w = items[i] as? WidgetItem ?: continue
            val installedNow = w.provider.packageName in installed
            val next = when {
                !installedNow -> w.restore or WidgetItem.RESTORE_NOT_INSTALLED
                w.restore and WidgetItem.RESTORE_NOT_INSTALLED != 0 -> (w.restore and WidgetItem.RESTORE_NOT_INSTALLED.inv()) or WidgetItem.RESTORE_BIND
                else -> w.restore
            }
            if (next != w.restore) {
                itemDao.update(itemDao.loadAll().first { it.id == w.id }.copy(restore = next))
                items[i] = w.copy(restore = next)
                layoutChanged = true
            }
        }
        if (!widgetIdsCleaned) {
            widgetIdsCleaned = true
            // Ids the host holds that no item references (a crash mid-flow, removed widgets) are freed once per load.
            val used = items.filterIsInstance<WidgetItem>().map { it.appWidgetId }.toSet()
            runCatching { widgetHost().appWidgetIds }.getOrNull()?.forEach { id ->
                if (id !in used) runCatching { widgetHost().deleteAppWidgetId(id) }
            }
        }
        // Shortcuts of uninstalled packages go too.
        val goneShortcuts = items.filter { it is ShortcutItem && it.packageName !in installed }
        if (goneShortcuts.isNotEmpty()) {
            itemDao.delete(goneShortcuts.map { it.id })
            items.removeAll(goneShortcuts.toSet())
            normalizeFolders()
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
        postUsage()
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

    private fun visible(it: ItemInfo) = it !is AppItem || launchable.isEmpty() || it.key in launchable

    /** Top-level items with each folder's children (visible ones, by rank) attached. */
    private fun visibleLayout(): HomeLayout {
        val children = items.filter { it.inFolder && visible(it) }.groupBy { it.container }
        val top = items.filter { !it.inFolder && visible(it) }.map { item ->
            if (item is FolderItem) item.copy(children = children[item.id.toInt()].orEmpty().sortedBy { it.rank }) else item
        }
        return HomeLayout(pageCount, top)
    }

    /**
     * Folder housekeeping after any edit (DESIGN 6): an empty folder is deleted, a folder left with one item becomes
     * that item in the folder's place, ranks stay dense, children of a deleted folder are deleted.
     */
    private fun normalizeFolders() {
        val folderIds = items.filterIsInstance<FolderItem>().map { it.id.toInt() }.toSet()
        val orphans = items.filter { it.inFolder && it.container !in folderIds }
        if (orphans.isNotEmpty()) {
            itemDao.delete(orphans.map { it.id })
            items.removeAll(orphans.toSet())
        }
        for (folder in items.filterIsInstance<FolderItem>()) {
            val kids = items.filter { it.container == folder.id.toInt() }.sortedBy { it.rank }
            when (FolderRules.outcome(kids.size)) {
                FolderRules.Outcome.DELETE -> {
                    itemDao.delete(listOf(folder.id))
                    items.remove(folder)
                }
                FolderRules.Outcome.DISSOLVE -> {
                    val kid = kids[0]
                    itemDao.updatePosition(kid.id, folder.container, folder.page, folder.x, folder.y, 2, 2, 0)
                    items[items.indexOf(kid)] = kid.moved(folder.container, folder.page, folder.x, folder.y, 2, 2).ranked(0)
                    itemDao.delete(listOf(folder.id))
                    items.remove(folder)
                }
                FolderRules.Outcome.KEEP -> kids.forEachIndexed { r, kid ->
                    if (kid.rank != r) {
                        itemDao.updatePosition(kid.id, kid.container, 0, 0, 0, kid.w, kid.h, r)
                        items[items.indexOf(kid)] = kid.ranked(r)
                    }
                }
            }
        }
        updatePageCount()
    }

    private fun scheduleRefresh() {
        // Coalesce bursts of package events (an update sends several).
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 150)
    }

    private fun refreshApps() {
        apps = loadApps()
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
        main.post { settingsListeners.forEach { it(next) } }
        post { it.bindLayout(visibleLayout(), complete = true) }
        if (iconSizePx(next) != iconSizePx(prev)) {
            icons.sizePx = iconSizePx(next)
            reconcile()
            post { it.iconsUpdated() }
        }
    }

    private fun migrateGrid(next: Settings) {
        val workspace = items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE }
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
                items[i] = old.moved(m.container, m.page, m.x, m.y).ranked(0)
            }
        }
        normalizeFolders()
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
        val removed = items.firstOrNull { it.id == id }
        val doomed = listOf(id) + items.filter { it.container == id.toInt() }.map { it.id }   // a folder's children
        itemDao.delete(doomed)
        items.removeAll { it.id in doomed }
        normalizeFolders()
        (removed as? ShortcutItem)?.let { updatePins(it.packageName, it.user) }
        post { it.bindLayout(visibleLayout(), complete = true) }
        main.post { onUndoable(token) }
    }

    /** Deletes a page and its items; later pages move up. */
    fun deletePage(page: Int, onUndoable: (Long) -> Unit) = handler.post {
        if (!loaded) return@post
        val token = snapshot()
        itemDao.inTransaction {
            val doomed = items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page == page }.map { it.id }
            itemDao.delete(doomed)
            for (it in items) if (it.container == ItemInfo.CONTAINER_WORKSPACE && it.page > page) {
                itemDao.updatePosition(it.id, it.container, it.page - 1, it.x, it.y, it.w, it.h, 0)
            }
        }
        // The default page keeps pointing at the same page, or the one that took the deleted page's place.
        val lastPage = (items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page != page }.maxOfOrNull { if (it.page > page) it.page - 1 else it.page } ?: 0)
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
        normalizeFolders()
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

    // ---- folders and shortcuts (phase 04) -----------------------------------------------------------------------

    /** What a drag drops into a folder: an existing item, a new app from the drawer or a new shortcut. */
    sealed class Incoming {
        data class Existing(val id: Long) : Incoming()
        data class App(val key: ComponentKey, val title: String) : Incoming()
        data class Shortcut(val info: android.content.pm.ShortcutInfo) : Incoming()
    }

    /** Drop on an item's centre (DESIGN 6): creates a folder there, or adds to the folder that is there. */
    fun folderDrop(targetId: Long, incoming: Incoming) = handler.post {
        if (!loaded) return@post
        val target = items.firstOrNull { it.id == targetId } ?: return@post
        itemDao.inTransaction {
            val folderId: Long
            val nextRank: Int
            if (target is FolderItem) {
                folderId = target.id
                nextRank = items.count { it.container == target.id.toInt() }
            } else {
                folderId = itemDao.insert(ItemRow(
                    type = ItemRow.TYPE_FOLDER, container = target.container, page = target.page,
                    x = target.x, y = target.y, title = suggestedName(target, incoming),
                ))
                itemDao.updatePosition(target.id, folderId.toInt(), 0, 0, 0, 2, 2, 0)
                nextRank = 1
            }
            insertIncoming(incoming, folderId.toInt(), 0, 0, 0, nextRank)
        }
        loadItems()
        normalizeFolders()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    /** Moves [incoming] to [toRank] inside [folderId] (reorder, or a drop from outside). */
    fun folderReorder(folderId: Long, incoming: Incoming, toRank: Int) = handler.post {
        if (!loaded) return@post
        val fid = folderId.toInt()
        val order = items.filter { it.container == fid }.sortedBy { it.rank }.map { it.id }
        val movingId = when (incoming) {
            is Incoming.Existing -> incoming.id
            else -> itemDao.inTransaction { insertIncoming(incoming, fid, 0, 0, 0, order.size) }
        }
        val ranked = dev.oneform.launcher.core.folder.FolderRules.reorder(order, movingId, toRank)
        itemDao.inTransaction {
            ranked.forEachIndexed { r, id -> itemDao.updatePosition(id, fid, 0, 0, 0, 2, 2, r) }
        }
        loadItems()
        normalizeFolders()
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    fun renameFolder(folderId: Long, title: String) = handler.post {
        val f = items.firstOrNull { it.id == folderId } as? FolderItem ?: return@post
        if (f.title == title) return@post
        itemDao.updateTitle(folderId, title)
        items[items.indexOf(f)] = f.copy(title = title)
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    /** Adds a shortcut dropped on the home screen or in the dock, with the moves its drop caused. */
    fun addShortcut(info: android.content.pm.ShortcutInfo, container: Int, page: Int, x: Int, y: Int, displaced: List<ItemMove>) =
        handler.post {
            if (!loaded) return@post
            itemDao.inTransaction {
                for (m in displaced) {
                    val old = items.firstOrNull { it.id == m.id } ?: continue
                    itemDao.updatePosition(m.id, m.container, m.page, m.x, m.y, old.w, old.h, 0)
                }
                insertIncoming(Incoming.Shortcut(info), container, page, x, y, 0)
            }
            loadItems()
            post { it.bindLayout(visibleLayout(), complete = true) }
        }

    /** A pin request (`requestPinShortcut`): first free cell from the page after the default page. */
    fun addPinnedShortcut(info: android.content.pm.ShortcutInfo, onPlaced: (Boolean) -> Unit) = handler.post {
        if (!loaded) load()   // the request can start the process without the home screen
        val pages = (0 until pageCount).map { p ->
            dev.oneform.launcher.core.grid.Occupancy.of(settings.cols * 2, settings.rows * 2,
                items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page == p }.map { it.rect })
        }
        val place = dev.oneform.launcher.core.grid.AutoPlacer.place(pages, 2, 2, settings.defaultPage + 1)
        itemDao.inTransaction { insertIncoming(Incoming.Shortcut(info), ItemInfo.CONTAINER_WORKSPACE, place.page, place.rect.x, place.rect.y, 0) }
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
        main.post { onPlaced(true) }
    }

    /** Inserts [incoming] (an existing item is moved instead); returns its id. Inside a transaction. */
    private fun insertIncoming(incoming: Incoming, container: Int, page: Int, x: Int, y: Int, rank: Int): Long =
        when (incoming) {
            is Incoming.Existing -> {
                val old = items.first { it.id == incoming.id }
                itemDao.updatePosition(incoming.id, container, page, x, y, old.w, old.h, rank)
                incoming.id
            }
            is Incoming.App -> itemDao.insert(appRow(incoming.key, incoming.title, container, page, x, y).copy(rank = rank))
            is Incoming.Shortcut -> {
                val info = incoming.info
                val icon = shortcuts().icon(info, icons.sizePx.coerceAtLeast(1))
                val id = itemDao.insert(ItemRow(
                    type = ItemRow.TYPE_SHORTCUT, container = container, page = page, x = x, y = y, rank = rank,
                    user = serials.serial(info.userHandle), packageName = info.`package`, shortcutId = info.id,
                    title = (info.shortLabel ?: info.longLabel ?: "").toString(), icon = icon?.let { IconDb.encode(it) },
                ))
                // The pinned set must list every shortcut of the package still on the home screen.
                val ids = items.filter { it is ShortcutItem && it.packageName == info.`package` && it.user == info.userHandle }
                    .map { (it as ShortcutItem).shortcutId } + info.id
                shortcuts().pin(info.`package`, ids.distinct(), info.userHandle)
                id
            }
        }

    private fun updatePins(packageName: String, user: android.os.UserHandle) {
        val ids = items.filter { it is ShortcutItem && it.packageName == packageName && it.user == user }
            .map { (it as ShortcutItem).shortcutId }.distinct()
        shortcuts().pin(packageName, ids, user)
    }

    /** `onShortcutsChanged`: new labels and icons; shortcuts that were removed or disabled leave the home screen. */
    private fun refreshShortcuts(packageName: String, user: android.os.UserHandle) {
        if (!loaded) return
        val ours = items.filter { it is ShortcutItem && it.packageName == packageName && it.user == user }.map { it as ShortcutItem }
        if (ours.isEmpty()) return
        val current = shortcuts().find(packageName, ours.map { it.shortcutId }, user).associateBy { it.id }
        val doomed = ours.filter { current[it.shortcutId]?.isEnabled != true }
        var changed = doomed.isNotEmpty()
        itemDao.delete(doomed.map { it.id })
        items.removeAll(doomed.toSet())
        for (s in ours - doomed.toSet()) {
            val label = current[s.shortcutId]?.shortLabel?.toString() ?: continue
            if (label != s.title) {
                itemDao.updateTitle(s.id, label)
                items[items.indexOf(s)] = s.copy(title = label)
                changed = true
            }
        }
        if (changed) {
            normalizeFolders()
            post { it.bindLayout(visibleLayout(), complete = true) }
        }
    }

    private fun suggestedName(target: ItemInfo, incoming: Incoming): String {
        val pm = context.packageManager
        fun category(pkg: String?) = pkg?.let { runCatching { pm.getApplicationInfo(it, 0).category }.getOrNull() } ?: -1
        val a = category((target as? AppItem)?.key?.packageName)
        val b = category(when (incoming) {
            is Incoming.Existing -> (items.firstOrNull { it.id == incoming.id } as? AppItem)?.key?.packageName
            is Incoming.App -> incoming.key.packageName
            is Incoming.Shortcut -> null
        })
        val shared = dev.oneform.launcher.core.folder.FolderRules.sharedCategory(listOf(a, b)) ?: return ""
        val res = when (shared) {
            0 -> dev.oneform.launcher.R.string.folder_games
            1 -> dev.oneform.launcher.R.string.folder_audio
            2 -> dev.oneform.launcher.R.string.folder_video
            3 -> dev.oneform.launcher.R.string.folder_photos
            4 -> dev.oneform.launcher.R.string.folder_social
            5 -> dev.oneform.launcher.R.string.folder_news
            6 -> dev.oneform.launcher.R.string.folder_maps
            7 -> dev.oneform.launcher.R.string.folder_productivity
            else -> return ""
        }
        return context.getString(res)
    }

    /** Edit (long-press menu): an app's label override, or a shortcut's own title. */
    fun setLabel(item: ItemInfo, label: String) = handler.post {
        when (item) {
            is AppItem -> {
                val comp = item.key.component.flattenToString()
                val serial = serials.serial(item.key.user)
                if (label.isBlank()) overrideDao.delete(comp, serial)
                else overrideDao.put(comp, serial, OverrideDao.Override(label.trim(), null, false))
                labelOverrides = overrideDao.loadAll().mapNotNull { (k, o) -> o.label?.let { k to it } }.toMap()
                refreshApps()
            }
            is ShortcutItem -> {
                itemDao.updateTitle(item.id, label.trim())
                loadItems()
                post { it.bindLayout(visibleLayout(), complete = true) }
            }
            else -> Unit
        }
    }

    /** Shortcuts for the long-press menu, with icons; [onResult] runs on the main thread. */
    fun loadMenuShortcuts(key: ComponentKey, onResult: (List<Pair<android.content.pm.ShortcutInfo, android.graphics.Bitmap?>>) -> Unit) =
        handler.post {
            val list = shortcuts().forActivity(key.component, key.user)
            val size = icons.sizePx.coerceAtLeast(1)
            val withIcons = list.map { it to shortcuts().icon(it, size) }
            main.post { onResult(withIcons) }
        }

    // ---- widgets (phase 05) -------------------------------------------------------------------------------------

    /**
     * Adds a bound widget. [page] and [rect] null: the first free area on [currentPage], else a new page at the end
     * (DESIGN 7). [replaceItemId] >= 0: a placeholder that was set up gets the new id. [onDone] gets the page.
     */
    fun addWidget(
        appWidgetId: Int, provider: ComponentName, user: android.os.UserHandle, page: Int?, rect: dev.oneform.launcher.core.grid.CellRect?,
        w: Int, h: Int, currentPage: Int, replaceItemId: Long, onDone: (Int) -> Unit,
    ) = handler.post {
        if (!loaded) load()
        if (replaceItemId >= 0) {
            val old = items.firstOrNull { it.id == replaceItemId } as? WidgetItem
            if (old != null) {
                itemDao.update(itemDao.loadAll().first { it.id == old.id }.copy(widgetId = appWidgetId, restore = 0))
                loadItems()
                post { it.bindLayout(visibleLayout(), complete = true) }
                main.post { onDone(old.page) }
                return@post
            }
        }
        val (p, r) = if (page != null && rect != null) page to rect else {
            val occ = dev.oneform.launcher.core.grid.Occupancy.of(settings.cols * 2, settings.rows * 2,
                items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page == currentPage }.map { it.rect })
            occ.firstFree(w, h, settings.step)?.let { currentPage to it } ?: (pageCount to dev.oneform.launcher.core.grid.CellRect(0, 0, w, h))
        }
        itemDao.insert(ItemRow(
            type = ItemRow.TYPE_WIDGET, container = ItemInfo.CONTAINER_WORKSPACE, page = p, x = r.x, y = r.y,
            w = r.w, h = r.h, user = serials.serial(user), component = provider.flattenToString(),
            packageName = provider.packageName, widgetId = appWidgetId,
        ))
        loadItems()
        post { it.bindLayout(visibleLayout(), complete = true) }
        main.post { onDone(p) }
    }

    /** A widget's new size and position after a resize (other items never move). */
    fun resizeItem(id: Long, r: dev.oneform.launcher.core.grid.CellRect) = handler.post {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return@post
        val old = items[i]
        itemDao.updatePosition(id, old.container, old.page, r.x, r.y, r.w, r.h, 0)
        items[i] = old.moved(old.container, old.page, r.x, r.y, r.w, r.h)
        post { it.bindLayout(visibleLayout(), complete = true) }
    }

    // ---- debug commands (scripts\device.ps1) -------------------------------------------------------------------

    /** Replaces the workspace with [pages] pages of apps (repeating), for tests and performance runs. */
    fun debugSeed(pages: Int) = handler.post {
        if (!loaded || apps.isEmpty()) return@post
        val perPage = settings.cols * settings.rows
        val docked = items.filter { it.inDock }.mapNotNull { (it as? AppItem)?.key }.toSet()
        val pool = apps.filter { it.key !in docked }.ifEmpty { apps }
        itemDao.inTransaction {
            itemDao.delete(items.filter { !it.inDock }.map { it.id })   // workspace items and folder children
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

    /** A folder of [n] apps at the first free cell of page 0 (paging test). */
    fun debugFolder(n: Int) = handler.post {
        if (!loaded || apps.isEmpty()) return@post
        val occ = dev.oneform.launcher.core.grid.Occupancy.of(settings.cols * 2, settings.rows * 2,
            items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page == 0 }.map { it.rect })
        val r = occ.firstFree(2, 2) ?: return@post
        itemDao.inTransaction {
            val fid = itemDao.insert(ItemRow(type = ItemRow.TYPE_FOLDER, container = ItemInfo.CONTAINER_WORKSPACE, page = 0, x = r.x, y = r.y, title = "Many"))
            for (i in 0 until n) {
                val e = apps[i % apps.size]
                itemDao.insert(appRow(e.key, e.label, fid.toInt(), 0, 0, 0).copy(rank = i))
            }
        }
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
