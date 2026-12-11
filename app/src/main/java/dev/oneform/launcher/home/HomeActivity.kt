package dev.oneform.launcher.home

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.core.grid.GridMigration
import androidx.core.view.ViewCompat
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Motion
import kotlin.math.roundToInt
import dev.oneform.launcher.drag.DragController
import dev.oneform.launcher.drag.DropTargetBar
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.ShortcutItem
import dev.oneform.launcher.popup.PopupMenu
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.dp
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.Toast
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.R
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.drawer.DrawerView
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.ComponentKey
import dev.oneform.launcher.model.HomeLayout
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.model.LauncherModel
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Palette
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * The home screen. Direct-boot aware (PLAN 5.3 M1): before the first unlock it shows only an empty [DragLayer] over
 * the wallpaper; the rest is built in the same activity when [dev.oneform.launcher.UnlockGate] opens.
 *
 * The first frame after a cold start is a complete page (DESIGN 1.2): drawing waits for the model's first bind (at
 * most [FIRST_BIND_TIMEOUT_MS]). Returning home does no work (M3): nothing is allocated or loaded in onStart/onResume.
 */
class HomeActivity : Activity(), LauncherModel.Callbacks {
    private val graph get() = (application as OneFormApp).graph

    private lateinit var dragLayer: DragLayer
    private var views: Views? = null
    private var lastConfig: Configuration? = null
    private var firstResume = true
    private var fullyDrawnReported = false
    private var keepPage = -1
    private var drawGate: ViewTreeObserver.OnPreDrawListener? = null

    /** Everything that exists only after the unlock. */
    private class Views(
        val palette: Palette,
        val home: HomeContent,
        val workspace: Workspace,
        val indicator: PageIndicator,
        val dock: CellLayout,
        val pill: SearchBarView,
        val scrim: View,
        val drawer: DrawerView,
        val state: StateController,
        val hints: WallpaperHints,
    ) {
        var settings = Settings()
        var layout: HomeLayout? = null
        var appCount = 0
        var bound = false
        lateinit var bar: DropTargetBar
        lateinit var snackbar: Snackbar
        lateinit var drag: DragController
        lateinit var edit: EditModeController
        lateinit var access: AccessibleMove
        lateinit var folder: FolderView
        lateinit var popup: PopupMenu
        /** While the grid panel previews: the real layout and settings to return to. */
        var committedLayout: HomeLayout? = null
        var committedSettings: Settings? = null
    }

    private var dragBack: OnBackInvokedCallback? = null
    private var editBack: OnBackInvokedCallback? = null
    private var overlayBack: OnBackInvokedCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Compat.edgeToEdge(window)
        dragLayer = DragLayer(this)
        setContentView(dragLayer)
        lastConfig = Configuration(resources.configuration)
        graph.home = WeakReference(this)
        Log.d(TAG, "onCreate ${hashCode()} unlocked=${graph.unlockGate.isUnlocked}")
        graph.unlockGate.whenUnlocked { if (!isDestroyed) build() }
    }

    private fun build() {
        Log.d(TAG, "build ${hashCode()}")
        val palette = Palette.resolve(this)
        val workspace = Workspace(this, dragLayer.router)
        val indicator = PageIndicator(this)
        val dock = CellLayout(this, 5, 1)
        val pill = SearchBarView(this, SearchBarView.Style.PILL)
        val home = HomeContent(this, workspace, indicator, dock, pill) { dragLayer.insets }
        home.addView(workspace)
        home.addView(indicator)
        home.addView(dock)
        home.addView(pill)
        home.palette = palette
        home.config = graph.model.currentSettings
        pill.applyPalette(palette)

        val scrim = View(this).apply { setBackgroundColor(palette.drawerSheet) }
        val drawer = DrawerView(
            this, graph.iconLoader,
            { entry, view -> launch(entry.key, view) },
            { entry, view -> startDrawerDrag(entry, view) },
        )
        val bar = DropTargetBar(this).apply { applyPalette(palette) }
        val snackbar = Snackbar(this).apply { applyPalette(palette) }

        val match = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dragLayer.addView(home, match)
        dragLayer.addView(scrim, FrameLayout.LayoutParams(match))
        dragLayer.addView(drawer, FrameLayout.LayoutParams(match))
        val folderView = FolderView(this, dragLayer, object : FolderView.Host {
            override fun bindChild(view: IconView?, item: ItemInfo): IconView {
                val v = itemView(view, item, onWallpaper = false)
                drawer.adapter.styler?.invoke(v)
                return v
            }
            override fun rename(folderId: Long, title: String) { graph.model.renameFolder(folderId, title) }
            override fun onClosed() = updateOverlayBack()
        }).apply { applyPalette(palette) }
        dragLayer.addView(folderView, FrameLayout.LayoutParams(match))
        dragLayer.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dragLayer.addView(snackbar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // Callbacks go through `views`: StateController reports progress 0 from its constructor, before it is set.
        val state = StateController(this, dragLayer, home, workspace, scrim, drawer) { p ->
            views?.let { updateSystemBars(it, p) }
        }
        val hints = WallpaperHints(this, graph.modelHandler) { dark ->
            views?.let {
                it.home.darkText = dark
                it.home.restyle()
                updateSystemBars(it, it.state.progress)
            }
        }
        val v = Views(palette, home, workspace, indicator, dock, pill, scrim, drawer, state, hints)
        v.settings = home.config
        v.bar = bar
        v.snackbar = snackbar
        v.drag = DragController(dragLayer, workspace, dock, bar, DragHost(v))
        v.edit = EditModeController(this, dragLayer, home, EditHost(v)).apply { applyPalette(palette) }
        v.folder = folderView
        v.popup = PopupMenu(this, dragLayer).apply {
            applyPalette(palette, dragLayer.insets)
            onDismissed = { updateOverlayBack() }
        }
        dragLayer.onOutsideDown = { ev ->
            if (v.popup.isShowing && !v.popup.contains(ev.x, ev.y)) {
                v.popup.dismiss()
                true
            } else false
        }
        v.access = AccessibleMove(this, workspace, dock, { dragLayer.announceForAccessibility(it) }) { moves ->
            graph.model.moveItems(moves)
        }
        views = v
        workspace.onEmptyLongPress = {
            if (v.state.state == StateController.State.HOME && v.state.progress == 0f && !v.edit.active) v.edit.enter()
        }
        workspace.onEmptyTap = { if (v.edit.active) v.edit.deselect() }
        state.drawerBlocked = { v.edit.active }
        state.onTapOutside = { if (v.edit.active) v.edit.exit() }
        dragLayer.onPinchIn = {
            if (v.state.state == StateController.State.HOME && v.state.progress == 0f && !v.edit.active) v.edit.enter()
        }
        dragLayer.editDragStarter = { editDragStart(v) }

        dragLayer.touchHandler = state
        dragLayer.dragHandler = v.drag
        dragLayer.onInsetsChanged = { ins ->
            home.requestLayout()
            applyOverlayInsets(v, ins)
        }
        applyOverlayInsets(v, dragLayer.insets)
        workspace.onPagePosition = { pos ->
            indicator.position = pos
            if (kotlin.math.abs(pos - pos.roundToInt()) < 0.01f) v.edit.onPageChanged()
        }
        home.onMetricsChanged = { m -> drawer.applyStyle(m, palette) }
        pill.setOnClickListener { state.openDrawer() }

        holdFirstDraw()
        hints.start()
        updateSystemBars(v, 0f)
        graph.model.start(this)
    }

    /** Draw nothing until the first page is bound, so the first frame is complete; never longer than the timeout. */
    private fun holdFirstDraw() {
        val vto = dragLayer.viewTreeObserver
        val gate = ViewTreeObserver.OnPreDrawListener { views?.bound != false }
        drawGate = gate
        vto.addOnPreDrawListener(gate)
        dragLayer.postDelayed({ releaseFirstDraw() }, FIRST_BIND_TIMEOUT_MS)
    }

    private fun releaseFirstDraw() {
        val gate = drawGate ?: return
        drawGate = null
        dragLayer.viewTreeObserver.removeOnPreDrawListener(gate)
        dragLayer.invalidate()
    }

    private fun teardown() {
        val v = views ?: return
        Log.d(TAG, "teardown ${hashCode()}")
        keepPage = v.workspace.currentPage
        v.hints.stop()
        graph.model.stop(this)
        releaseFirstDraw()
        dragLayer.touchHandler = null
        dragLayer.removeAllViews()
        views = null
    }

    // ---- model callbacks ---------------------------------------------------------------------------------------

    override fun bindSettings(settings: Settings) {
        val v = views ?: return
        v.settings = settings
        v.home.config = settings
        v.state.defaultPage = settings.defaultPage
        for (page in v.workspace.pages) page.setGrid(settings.cols, settings.rows)
        v.edit.onPageChanged()
    }

    override fun bindLayout(layout: HomeLayout, complete: Boolean) = bindLayoutInternal(layout, animate = false)

    /** [animate]: items move to their new cells (DESIGN 4 "Grid change in edit mode", 220 ms ase-std). */
    private fun bindLayoutInternal(layout: HomeLayout, animate: Boolean) {
        val v = views ?: return
        val s = v.settings
        val before = if (animate) snapshotPositions(v) else null
        val firstBind = !v.bound
        v.layout = layout

        // Pages: keep the existing ones (and their views), add or drop at the end.
        val pages = ArrayList(v.workspace.pages)
        while (pages.size < layout.pageCount) pages += CellLayout(this, s.cols, s.rows)
        while (pages.size > layout.pageCount) pages.removeAt(pages.size - 1)
        for (p in pages) p.setGrid(s.cols, s.rows)

        // Item views are reused by id, so a rebind moves views instead of recreating them.
        val existing = HashMap<Long, IconView>()
        fun collect(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i) as? IconView ?: continue
                child.item?.let { existing[it.id] = child }
            }
        }
        v.workspace.pages.forEach(::collect)
        collect(v.dock)

        for (item in layout.items) {
            if (item !is AppItem && item !is ShortcutItem && item !is FolderItem) continue
            val parent: CellLayout = if (item.inDock) v.dock else pages.getOrNull(item.page) ?: continue
            val view = itemView(existing.remove(item.id), item, onWallpaper = true)
            val lp = CellLayout.LayoutParams(item.x, if (item.inDock) 0 else item.y, item.w, if (item.inDock) 2 else item.h)
            if (view.parent !== parent) {
                (view.parent as? ViewGroup)?.removeView(view)
                parent.addView(view, lp)
            } else {
                view.layoutParams = lp
            }
        }
        for (stale in existing.values) (stale.parent as? ViewGroup)?.removeView(stale)
        if (v.folder.isOpen) v.folder.update(layout.items.firstOrNull { it.id == v.folder.folder?.id } as? FolderItem)

        if (pages != v.workspace.pages) {
            val page = if (keepPage >= 0) keepPage else if (firstBind) s.defaultPage else v.workspace.currentPage
            v.workspace.setPages(pages, page)
        }
        if (v.edit.active) ensurePlusPage(v)
        v.indicator.pageCount = v.workspace.pageCount
        v.indicator.position = v.workspace.currentPage.toFloat()
        v.home.restyle()
        v.home.requestLayout()
        if (v.edit.active) v.edit.apply(v.edit.progress)
        before?.let { animateFromSnapshot(it) }

        if (firstBind) {
            v.bound = true
            keepPage = -1
            releaseFirstDraw()
            if (!fullyDrawnReported) {
                fullyDrawnReported = true
                dragLayer.viewTreeObserver.registerFrameCommitCallback { reportFullyDrawn() }
            }
        }
    }

    override fun bindApps(apps: List<AppEntry>) {
        val v = views ?: return
        v.appCount = apps.size
        v.drawer.setApps(apps)
    }

    override fun iconsUpdated() {
        val v = views ?: return
        fun refresh(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val icon = group.getChildAt(i) as? IconView ?: continue
                val f = icon.item as? FolderItem
                if (f != null) {
                    icon.bindFolder(folderLabel(f), previews(f))
                    continue
                }
                val key = icon.key ?: continue
                graph.iconLoader.peek(key)?.let { icon.setIcon(it) }
            }
        }
        v.workspace.pages.forEach(::refresh)
        refresh(v.dock)
        v.drawer.adapter.refreshIcons()
    }

    // ---- edit mode (phase 03) ----------------------------------------------------------------------------------

    private class Pos(val parent: ViewGroup, val left: Int, val top: Int)

    private fun snapshotPositions(v: Views): Map<IconView, Pos> {
        val out = HashMap<IconView, Pos>()
        for (p in v.workspace.pages) for (i in 0 until p.childCount) {
            val c = p.getChildAt(i) as? IconView ?: continue
            out[c] = Pos(p, c.left, c.top)
        }
        return out
    }

    /** FLIP: after the next layout, each view that stayed on its page slides from its old place to the new one. */
    private fun animateFromSnapshot(before: Map<IconView, Pos>) {
        val vto = dragLayer.viewTreeObserver
        vto.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                val reduced = Compat.reducedMotion(this@HomeActivity)
                for ((view, old) in before) {
                    if (view.parent !== old.parent) continue
                    val dx = (old.left - view.left).toFloat()
                    val dy = (old.top - view.top).toFloat()
                    if (dx == 0f && dy == 0f || reduced) continue
                    view.translationX = dx
                    view.translationY = dy
                    view.animate().translationX(0f).translationY(0f).setDuration(Motion.GRID_CHANGE_MS)
                        .setInterpolator(Motion.EASE_STD).start()
                }
                return true
            }
        })
    }

    private fun ensurePlusPage(v: Views) {
        val last = v.workspace.pages.lastOrNull()
        if (last == null || last.childCount > 0) addEmptyPage(v)
    }

    private fun addEmptyPage(v: Views): Int {
        val page = CellLayout(this, v.settings.cols, v.settings.rows)
        page.editProgress = v.edit.progress
        v.workspace.addPage(page)
        v.home.restyle()
        v.indicator.pageCount = v.workspace.pageCount
        return v.workspace.pageCount - 1
    }

    /** Edit mode: a drag starts when a touch that began on an icon moves (no long-press needed). */
    private fun editDragStart(v: Views): Boolean {
        if (!v.edit.active || v.drag.isDragging) return false
        val d = dragLayer.router.decision
        if (d == GestureRouter.Decision.NONE || d == GestureRouter.Decision.IGNORED) return false
        val page = v.workspace.pages.getOrNull(v.workspace.currentPage) ?: return false
        val pt = floatArrayOf(dragLayer.router.downX, dragLayer.router.downY)
        dragLayer.mapToDescendant(page, pt)
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i) as? IconView ?: continue
            if (pt[0] >= c.left && pt[0] < c.right && pt[1] >= c.top && pt[1] < c.bottom) {
                v.edit.deselect()
                startItemDrag(c)
                return v.drag.isDragging
            }
        }
        return false
    }

    private inner class EditHost(private val v: Views) : EditModeController.Host {
        override val settings: Settings get() = v.settings
        override val pageCount: Int get() = v.workspace.pageCount

        override fun isPageEmpty(page: Int) = (v.workspace.pages.getOrNull(page)?.childCount ?: 0) == 0

        override fun setDefaultPage(page: Int) { graph.model.setDefaultPage(page) }

        override fun deletePage(page: Int) {
            graph.model.deletePage(page) { token ->
                v.snackbar.show(getString(R.string.page_deleted), getString(R.string.undo)) { graph.model.undo(token) }
            }
        }

        override fun openWallpaper() {
            runCatching {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), getString(R.string.choose_wallpaper)))
            }
        }

        override fun openSettings() {
            startActivity(Intent(this@HomeActivity, dev.oneform.launcher.settings.SettingsActivity::class.java))
        }

        override fun previewGrid(cols: Int, rows: Int, iconScale: Float, subgrid: Boolean): Int {
            if (v.committedLayout == null) {
                v.committedLayout = v.layout
                v.committedSettings = v.settings
            }
            val base = v.committedLayout ?: return 0
            val baseSettings = v.committedSettings ?: return 0
            val workspace = base.items.filter { !it.inDock }
            val result = GridMigration.resize(
                workspace.map { GridMigration.Item(it.id, it.page, it.rect) }, cols * 2, rows * 2, base.pageCount,
                if (subgrid) 1 else 2,
            )
            val byId = base.items.associateBy { it.id }
            val items = base.items.filter { it.inDock } + result.items.map { m ->
                byId.getValue(m.id).moved(ItemInfo.CONTAINER_WORKSPACE, m.page, m.rect.x, m.rect.y, m.rect.w, m.rect.h)
            }
            bindSettings(baseSettings.copy(cols = cols, rows = rows, iconScale = iconScale, subgrid = subgrid))
            bindLayoutInternal(HomeLayout(result.pageCount, items), animate = true)
            return result.moved
        }

        override fun commitGrid(cols: Int, rows: Int, iconScale: Float, subgrid: Boolean) {
            v.committedLayout = null
            v.committedSettings = null
            graph.model.applyGrid(cols, rows, iconScale, subgrid) { token ->
                v.snackbar.show(getString(R.string.grid_changed), getString(R.string.undo)) { graph.model.undo(token) }
            }
        }

        override fun cancelGrid() {
            val s = v.committedSettings
            val l = v.committedLayout
            v.committedLayout = null
            v.committedSettings = null
            s?.let { bindSettings(it) }
            l?.let { bindLayoutInternal(it, animate = true) }
        }

        override fun addEmptyPage(): Int = addEmptyPage(v)

        override fun removeTrailingEmptyPages() {
            v.layout?.let { bindLayoutInternal(it, animate = false) }
        }

        override fun onEditModeChanged(active: Boolean) {
            // The snackbar sits above the tray while edit mode is open.
            val lp = v.snackbar.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = dragLayer.insets.bottom + dp(16f).toInt() + if (active) dp(96f).toInt() else 0
            v.snackbar.layoutParams = lp
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (active && editBack == null) {
                    val cb = OnBackInvokedCallback { v.edit.onBack() }
                    editBack = cb
                    onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
                } else if (!active) {
                    editBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
                    editBack = null
                }
            }
        }

        override fun removeItem(item: ItemInfo) = DragHost(v).removeItem(item)
    }

    // ---- drag and drop (phase 03) ------------------------------------------------------------------------------

    private fun applyOverlayInsets(v: Views, ins: dev.oneform.launcher.ui.SystemInsets) {
        v.bar.setTopInset(ins.top)
        v.edit.applyInsets(ins)
        v.folder.applyInsets(ins)
        val lp = v.snackbar.layoutParams as FrameLayout.LayoutParams
        val side = dp(16f).toInt()
        lp.setMargins(ins.left + side, 0, ins.right + side, ins.bottom + side)
        v.snackbar.layoutParams = lp
    }

    private fun startItemDrag(icon: IconView) {
        val v = views ?: return
        val item = icon.item ?: return
        if (!icon.hasIcon()) return
        v.popup.dismiss(animate = false)
        v.drag.startDrag(icon, item, null)
        if (!v.edit.active && (item is AppItem || item is ShortcutItem)) showPopup(v, icon, item, null)
    }

    private fun startDrawerDrag(entry: AppEntry, icon: IconView) {
        val v = views ?: return
        if (!icon.hasIcon()) return
        v.popup.dismiss(animate = false)
        v.drag.startDrag(icon, null, DragController.NewItem.App(entry))
        showPopup(v, icon, null, entry)
    }

    // ---- items, folders, menu (phase 04) -----------------------------------------------------------------------

    /** Builds or rebinds an item's view (home screen, dock or folder). */
    private fun itemView(existing: IconView?, item: ItemInfo, onWallpaper: Boolean): IconView {
        val view = existing ?: IconView(this, onWallpaper).also { icon ->
            icon.setOnClickListener { onItemClick(icon) }
            icon.setOnLongClickListener { startItemDrag(icon); true }
            // Drag-free editing (DESIGN 10): Move and Remove as accessibility actions.
            ViewCompat.addAccessibilityAction(icon, getString(R.string.a11y_move)) { _, _ ->
                val cur = views ?: return@addAccessibilityAction false
                val it = icon.item?.takeIf { !it.inFolder } ?: return@addAccessibilityAction false
                cur.access.start(it, cur.layout?.items ?: emptyList(), cur.settings.dockCount)
                true
            }
            ViewCompat.addAccessibilityAction(icon, getString(R.string.a11y_remove)) { _, _ ->
                val cur = views ?: return@addAccessibilityAction false
                icon.item?.let { DragHost(cur).removeItem(it) }
                true
            }
        }
        if (view.item != item) {
            view.item = item
            when (item) {
                is AppItem -> view.bind(item.key, item.title, graph.iconLoader.peek(item.key))
                is ShortcutItem -> view.bind(null, item.title, item.icon)
                is FolderItem -> {
                    view.bindFolder(folderLabel(item), previews(item))
                    view.contentDescription = getString(R.string.folder_items, folderLabel(item), item.children.size)
                }
            }
        }
        return view
    }

    private fun findViewForItem(v: Views, id: Long): IconView? = DragHost(v).findView(id)

    private fun folderLabel(f: FolderItem) = f.title.ifEmpty { getString(R.string.folder_hint) }

    private fun previews(f: FolderItem): List<android.graphics.Bitmap?> = f.children.take(4).map {
        when (it) {
            is AppItem -> graph.iconLoader.peek(it.key)
            is ShortcutItem -> it.icon
            else -> null
        }
    }

    private fun onItemClick(icon: IconView) {
        val v = views ?: return
        if (v.edit.active && icon.item?.inFolder != true) {
            v.edit.select(icon)
            return
        }
        when (val item = icon.item) {
            is AppItem -> launch(item.key, icon)
            is ShortcutItem -> launchShortcut(item.packageName, item.shortcutId, item.user, icon)
            is FolderItem -> {
                v.popup.dismiss(animate = false)
                v.folder.open(item, icon)
                updateOverlayBack()
            }
            else -> Unit
        }
    }

    private fun launchShortcut(pkg: String, id: String, user: android.os.UserHandle, view: View) {
        val r = Rect(0, 0, view.width, view.height)
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val bounds = Rect(r).apply { offset(loc[0], loc[1]) }
        val opts = ActivityOptions.makeClipRevealAnimation(view, 0, 0, view.width, view.height)
        if (!graph.shortcutRepository.start(pkg, id, user, bounds, opts)) {
            Toast.makeText(this, R.string.app_not_available, Toast.LENGTH_SHORT).show()
        }
    }

    /** The long-press menu for an item on the home screen ([item]) or in the drawer ([entry]). */
    private fun showPopup(v: Views, icon: IconView, item: ItemInfo?, entry: AppEntry?) {
        val r = Rect()
        icon.iconBounds(r)
        val bounds = RectF(r)
        dragLayer.mapFromDescendant(icon, bounds)
        val key = (item as? AppItem)?.key ?: entry?.key
        val pkg = key?.packageName ?: (item as? ShortcutItem)?.packageName
        val actions = ArrayList<PopupMenu.Action>()
        if (pkg != null) actions += PopupMenu.Action(GlyphDrawable.Glyph.INFO, getString(R.string.menu_app_info)) {
            v.popup.dismiss()
            val comp = key?.component
            val user = key?.user ?: (item as? ShortcutItem)?.user ?: android.os.Process.myUserHandle()
            runCatching {
                if (comp != null) getSystemService(LauncherApps::class.java).startAppDetailsActivity(comp, user, null, null)
                else startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
            }
        }
        val editable: ItemInfo? = item ?: entry?.let { AppItem(-1, 0, 0, 0, 0, key = it.key, title = it.label) }
        if (editable != null) actions += PopupMenu.Action(GlyphDrawable.Glyph.EDIT, getString(R.string.menu_edit)) {
            v.popup.dismiss()
            editLabel(editable)
        }
        if (item != null) actions += PopupMenu.Action(GlyphDrawable.Glyph.CLOSE, getString(R.string.drop_remove)) {
            v.popup.dismiss()
            DragHost(v).removeItem(item)
        }
        if (pkg != null && item !is ShortcutItem && DragHost(v).canUninstall(pkg)) {
            actions += PopupMenu.Action(GlyphDrawable.Glyph.TRASH, getString(R.string.drop_uninstall)) {
                v.popup.dismiss()
                DragHost(v).uninstall(pkg)
            }
        }
        v.popup.applyPalette(v.palette, dragLayer.insets)
        v.popup.show(bounds, actions)
        updateOverlayBack()
        if (key != null) graph.model.loadMenuShortcuts(key) { list ->
            if (!v.popup.isShowing) return@loadMenuShortcuts
            v.popup.setShortcuts(list, object : PopupMenu.ShortcutHandler {
                override fun launch(info: android.content.pm.ShortcutInfo, row: View) {
                    v.popup.dismiss()
                    launchShortcut(info.`package`, info.id, info.userHandle, row)
                }
                override fun drag(info: android.content.pm.ShortcutInfo, icon: android.graphics.Bitmap?, row: View, iconBounds: RectF) {
                    v.popup.dismiss(animate = false)
                    v.drag.startDrag(row, iconBounds, { c, dst -> icon?.let { c.drawBitmap(it, null, dst, null) } }, null,
                        DragController.NewItem.Shortcut(info))
                }
            })
        }
    }

    private fun editLabel(item: ItemInfo) {
        val current = when (item) {
            is AppItem -> item.title
            is ShortcutItem -> item.title
            else -> return
        }
        val input = android.widget.EditText(this).apply {
            setText(current)
            setSelection(text.length)
            setSingleLine()
        }
        val box = FrameLayout(this).apply {
            val pad = dp(20f).toInt()
            setPadding(pad, dp(8f).toInt(), pad, 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.edit_label_title)
            .setView(box)
            .setPositiveButton(R.string.done) { _, _ -> graph.model.setLabel(item, input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** One Back callback for the popup and the open folder (API 33+), registered while either is shown. */
    private fun updateOverlayBack() {
        val v = views ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val needed = v.popup.isShowing || v.folder.isOpen
        if (needed && overlayBack == null) {
            val cb = OnBackInvokedCallback { closeOverlay(v) }
            overlayBack = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        } else if (!needed && overlayBack != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(overlayBack!!)
            overlayBack = null
        }
    }

    private fun closeOverlay(v: Views): Boolean = when {
        v.popup.isShowing -> { v.popup.dismiss(); true }
        v.folder.isOpen -> { v.folder.close(animate = true); true }
        else -> false
    }

    private inner class DragHost(private val v: Views) : DragController.Host {
        override val settings: Settings get() = v.settings
        override val layout: HomeLayout? get() = v.layout

        override fun findView(id: Long): IconView? {
            fun inGroup(g: ViewGroup): IconView? {
                for (i in 0 until g.childCount) {
                    val c = g.getChildAt(i) as? IconView ?: continue
                    if (c.item?.id == id) return c
                }
                return null
            }
            for (p in v.workspace.pages) inGroup(p)?.let { return it }
            return inGroup(v.dock)
        }

        override fun iconBoundsIn(cell: CellLayout, rect: CellRect, inDock: Boolean, out: RectF) {
            cell.cellBounds(rect, out)
            val m = v.home.metrics ?: return
            val icon = (if (inDock) m.dockIconPx else m.iconPx).toFloat()
            val label = !inDock && m.showLabels && v.settings.showLabels
            val content = icon + if (label) m.labelGapPx + m.labelLinePx else 0
            val left = out.left + (out.width() - icon) / 2f
            val top = out.top + (out.height() - content) / 2f
            out.set(left, top, left + icon, top + icon)
        }

        override fun onDragStarted(fromDrawer: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && dragBack == null) {
                val cb = OnBackInvokedCallback { v.drag.cancel() }
                dragBack = cb
                onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
            }
        }

        override fun onDragMoved(fromDrawer: Boolean) {
            v.popup.dismiss()
            if (fromDrawer) v.state.closeDrawer()
            if (!v.edit.active && !v.folder.isOpen) v.home.setDragShrink(true, v.bar.barHeight)
        }

        override val folderOpen: Boolean get() = v.folder.isOpen
        override fun folderRankAt(x: Float, y: Float): Int? = if (v.folder.panelContains(x, y)) v.folder.rankAt(x, y) else null
        override fun closeFolderForDrag() {
            v.folder.close(animate = true)
            if (!v.edit.active) v.home.setDragShrink(true, v.bar.barHeight)
        }

        override fun commitFolderDrop(targetId: Long, incoming: LauncherModel.Incoming) { graph.model.folderDrop(targetId, incoming) }

        override fun commitFolderReorder(incoming: LauncherModel.Incoming, rank: Int) {
            val f = v.folder.folder ?: return
            graph.model.folderReorder(f.id, incoming, rank)
        }

        override fun commitAddShortcut(
            info: android.content.pm.ShortcutInfo, container: Int, page: Int, x: Int, y: Int,
            displaced: List<LauncherModel.ItemMove>,
        ) { graph.model.addShortcut(info, container, page, x, y, displaced) }

        override fun onDragEnded() {
            if (!v.edit.active) v.home.setDragShrink(false, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                dragBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            }
            dragBack = null
            // Drop pages added during the drag that stayed empty.
            val count = v.layout?.pageCount ?: return
            while (v.workspace.pageCount > count && v.workspace.pages.last().childCount == 0) {
                v.workspace.removeLastPage()
            }
            if (v.edit.active) ensurePlusPage(v)
            v.indicator.pageCount = v.workspace.pageCount
        }

        override fun commitMoves(moves: List<LauncherModel.ItemMove>) { graph.model.moveItems(moves) }

        override fun commitAdd(
            entry: AppEntry, container: Int, page: Int, x: Int, y: Int, displaced: List<LauncherModel.ItemMove>,
        ) { graph.model.addApp(entry.key, entry.label, container, page, x, y, displaced) }

        override fun removeItem(item: ItemInfo) {
            val title = (item as? AppItem)?.title ?: ""
            graph.model.removeItem(item.id) { token ->
                v.snackbar.show(getString(R.string.removed_item, title), getString(R.string.undo)) {
                    graph.model.undo(token)
                }
            }
        }

        override fun uninstall(packageName: String) {
            runCatching {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)))
            }
        }

        override fun canUninstall(packageName: String): Boolean = runCatching {
            packageManager.getApplicationInfo(packageName, 0).flags and ApplicationInfo.FLAG_SYSTEM == 0
        }.getOrDefault(false)

        override fun addEmptyPage(): Int = addEmptyPage(v)
    }

    // ---- launching ---------------------------------------------------------------------------------------------

    private fun launch(key: ComponentKey, view: IconView) {
        val iconRect = Rect()
        view.iconBounds(iconRect)
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val sourceBounds = Rect(iconRect).apply { offset(loc[0], loc[1]) }
        val options = ActivityOptions.makeClipRevealAnimation(
            view, iconRect.left, iconRect.top, iconRect.width(), iconRect.height(),
        )
        try {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(key.component, key.user, sourceBounds, options.toBundle())
        } catch (e: Exception) {
            Toast.makeText(this, R.string.app_not_available, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- system bars -------------------------------------------------------------------------------------------

    private fun updateSystemBars(v: Views, drawerProgress: Float) {
        val light = if (drawerProgress >= 0.5f) !v.palette.dark else v.hints.darkText
        Compat.setLightSystemBars(window, light)
    }

    // ---- activity lifecycle ------------------------------------------------------------------------------------

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            // As Launcher3: Home pressed while the home screen has focus, and not brought to front from an app.
            val alreadyOnHome = hasWindowFocus() &&
                (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) != Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT
            val v = views ?: return
            if (v.drag.isDragging) v.drag.cancel()
            v.popup.dismiss(animate = false)
            if (v.folder.isOpen) {
                v.folder.close(animate = alreadyOnHome)
                return
            }
            if (v.edit.active) v.edit.exit() else v.state.onHomeIntent(alreadyOnHome)
        }
    }

    override fun onResume() {
        super.onResume()
        if (firstResume) {
            firstResume = false
            graph.bootLog.event("home_resume")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Below API 33 only (enableOnBackInvokedCallback). At rest, Back does nothing on the home screen.
        val v = views ?: return
        when {
            v.drag.isDragging -> v.drag.cancel()
            v.access.active -> v.access.cancel()
            closeOverlay(v) -> Unit
            v.edit.active -> v.edit.onBack()
            else -> v.state.handleBack()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val diff = lastConfig?.diff(newConfig) ?: -1
        lastConfig = Configuration(newConfig)
        val rebuildMask = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_FONT_SCALE or
            ActivityInfo.CONFIG_UI_MODE or ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_LAYOUT_DIRECTION or
            ActivityInfo.CONFIG_SCREEN_LAYOUT
        if (views != null && diff and rebuildMask != 0) {
            // Rebuild the views in place from the model's memory; the activity itself is never recreated for these.
            teardown()
            build()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy ${hashCode()}")
        teardown()
        if (graph.home?.get() === this) graph.home = null
        super.onDestroy()
    }

    // ---- debug hooks (scripts\device.ps1) ----------------------------------------------------------------------

    fun debugDump(out: JSONObject, withItems: Boolean) {
        val v = views
        out.put("built", v != null)
        out.put("startedLocked", graph.unlockGate.startedLocked)
        if (v == null) return
        out.put("state", v.state.state.name)
        out.put("drawerProgress", v.state.progress.toDouble())
        out.put("pages", v.workspace.pageCount)
        out.put("page", v.workspace.currentPage)
        out.put("apps", v.appCount)
        out.put("dock", v.dock.childCount)
        out.put("homeItems", v.layout?.items?.size ?: 0)
        out.put("grid", "${v.settings.cols}x${v.settings.rows}")
        out.put("darkText", v.hints.darkText)
        v.home.metrics?.let { m ->
            out.put("geom", JSONObject().apply {
                put("wsLeft", m.workspaceLeft.toDouble()); put("wsTop", m.workspaceTop.toDouble())
                put("cellW", m.cellWidth.toDouble()); put("cellH", m.cellHeight.toDouble())
                put("dockTop", m.dockTop.toDouble()); put("dockBottom", m.dockBottom.toDouble())
                put("barH", v.bar.barHeight); put("insetTop", m.insets.top)
            })
        }
        if (withItems) {
            val arr = JSONArray()
            for (item in graph.model.debugItems()) {
                arr.put(JSONObject().apply {
                    put("id", item.id); put("c", item.container); put("p", item.page)
                    put("x", item.x); put("y", item.y); put("w", item.w); put("h", item.h)
                    put("k", when (item) { is AppItem -> "AppItem"; is ShortcutItem -> "ShortcutItem"; is FolderItem -> "FolderItem"; else -> "Other" })
                    when (item) {
                        is AppItem -> put("t", item.title)
                        is ShortcutItem -> put("t", item.title)
                        is FolderItem -> put("t", item.title)
                        else -> Unit
                    }
                    if (item.inFolder) put("r", item.rank)
                })
            }
            out.put("items", arr)
        }
    }

    fun debugCommand(cmd: String, intent: Intent): Boolean {
        val v = views ?: return false
        when (cmd) {
            "open_drawer" -> v.state.openDrawer()
            "close" -> v.state.closeDrawer()
            "page" -> v.workspace.snapToPage(intent.getIntExtra("page", 0), animate = true)
            "seed" -> graph.model.debugSeed(intent.getIntExtra("pages", 3))
            "set_grid" -> graph.model.setGrid(intent.getIntExtra("cols", 5), intent.getIntExtra("rows", 6))
            "set" -> graph.model.setValue(intent.getStringExtra("key") ?: return false, intent.getStringExtra("value") ?: return false)
            "place" -> graph.model.debugPlace(
                intent.getStringExtra("pkg") ?: return false, intent.getIntExtra("page", 0),
                intent.getIntExtra("x", 0), intent.getIntExtra("y", 0),
            )
            "clear_layout" -> graph.model.debugClearLayout()
            "make_folder" -> graph.model.debugFolder(intent.getIntExtra("n", 20))
            "open_folder" -> {
                val f = v.layout?.items?.filterIsInstance<FolderItem>()?.firstOrNull { it.title == intent.getStringExtra("title") } ?: return false
                findViewForItem(v, f.id)?.let { onItemClick(it) }
            }
            "a11y_move" -> {
                val id = intent.getLongExtra("id", -1)
                val item = v.layout?.items?.firstOrNull { it.id == id } ?: return false
                v.access.start(item, v.layout?.items ?: emptyList(), v.settings.dockCount)
            }
            "edit" -> if (v.edit.active) v.edit.exit() else v.edit.enter()
            else -> return false
        }
        return true
    }

    private companion object {
        const val TAG = "OFHome"
        const val FIRST_BIND_TIMEOUT_MS = 600L
    }
}
