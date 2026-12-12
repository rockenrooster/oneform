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
import dev.oneform.launcher.gestures.GestureAction
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Motion
import kotlin.math.roundToInt
import dev.oneform.launcher.drag.DragController
import dev.oneform.launcher.drag.DropTargetBar
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.ShortcutItem
import dev.oneform.launcher.popup.PopupMenu
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.core.grid.WidgetInsets
import dev.oneform.launcher.core.grid.WidgetSpans
import dev.oneform.launcher.model.WidgetItem
import dev.oneform.launcher.widgets.WidgetFlow
import dev.oneform.launcher.widgets.WidgetHostView
import dev.oneform.launcher.widgets.WidgetPicker
import dev.oneform.launcher.widgets.WidgetPlaceholderView
import dev.oneform.launcher.widgets.WidgetResizeFrame
import dev.oneform.launcher.widgets.WidgetSizes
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
    private var started = false
    private var lastImportToken = 0L
    private val handoffAvailable = HashMap<Boolean, Boolean>()
    /** Null until a launch of the private space's settings was tried (R7: Android may refuse it). */
    private var privateSettingsAvailable: Boolean? = null
    /** Phase 10: suspended apps, install progress, the badge listener, and a placement waiting for a resume. */
    private var suspendedKeys: Set<ComponentKey> = emptySet()
    private var installProgress: Map<Pair<String, android.os.UserHandle>, Float> = emptyMap()
    private var resumed = false
    private var pendingAdded: Pair<String, Long>? = null
    private val badgeListener: (Map<dev.oneform.launcher.core.badges.BadgeTable.App<android.os.UserHandle>, dev.oneform.launcher.notify.BadgeRepository.Badge>) -> Unit =
        { views?.let { applyBadges(it) } }
    private var lastTapUp = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    /** The search hand-off rows (DESIGN 8): OneForm has no network access, so the text goes to other apps. */
    private fun handoffIntent(web: Boolean, query: String): Intent =
        if (web) Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query)
        else Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(query)))
    private var widgetsListening = false

    /**
     * Widget updates start after the first frame (cold start) or at onStart (return home): `startListening` is IPC and
     * delivers every pending update, so it never sits in front of the first frame.
     */
    private fun startWidgetListening(v: Views) {
        if (widgetsListening || !started || views !== v) return
        widgetsListening = true
        runCatching { graph.widgetHost.startListening() }
    }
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
        var hint: View? = null
        lateinit var bar: DropTargetBar
        lateinit var snackbar: Snackbar
        lateinit var drag: DragController
        lateinit var edit: EditModeController
        lateinit var access: AccessibleMove
        lateinit var folder: FolderView
        lateinit var popup: PopupMenu
        lateinit var flow: WidgetFlow
        lateinit var picker: WidgetPicker
        lateinit var resize: WidgetResizeFrame
        /** Widget views waiting for creation after the first frame (one per frame, PLAN 6.7). */
        val pendingWidgets = ArrayDeque<WidgetItem>()
        /** While the grid panel previews: the real layout and settings to return to. */
        var committedLayout: HomeLayout? = null
        var committedSettings: Settings? = null
    }

    private var dragBack: OnBackInvokedCallback? = null
    private var editBack: OnBackInvokedCallback? = null
    private var overlayBack: OnBackInvokedCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Phones keep home in their natural orientation, as Launcher3 does by default (phase 12: a 5 x 6 grid squeezed
        // into landscape left tiny unlabelled icons); tablets (600 dp and wider) rotate.
        applyOrientation(resources.configuration)
        Compat.edgeToEdge(window)
        dragLayer = DragLayer(this)
        setContentView(dragLayer)
        lastConfig = Configuration(resources.configuration)
        graph.home = WeakReference(this)
        // Pack calendar icons follow the date (PLAN 09 T2).
        registerReceiver(dateReceiver, android.content.IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        Log.d(TAG, "onCreate ${hashCode()} unlocked=${graph.unlockGate.isUnlocked}")
        graph.unlockGate.whenUnlocked { if (!isDestroyed) build() }
    }

    private fun build() {
        Log.d(TAG, "build ${hashCode()}")
        val palette = Palette.resolve(this)
        graph.model.setThemeColors(palette.accentContainer, palette.onAccentContainer)   // themed icons (phase 09)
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
        val drawer = DrawerView(this, graph.iconLoader, object : DrawerView.Host {
            override fun launch(entry: AppEntry, view: View) = this@HomeActivity.launch(entry.key, view)
            override fun longPress(entry: AppEntry, view: IconView) = startDrawerDrag(entry, view)
            override fun launchShortcut(info: android.content.pm.ShortcutInfo, view: View) =
                this@HomeActivity.launchShortcut(info.`package`, info.id, info.userHandle, view)
            override fun handoff(web: Boolean, query: String) {
                runCatching { startActivity(handoffIntent(web, query)) }
            }
            override fun canHandoff(web: Boolean): Boolean = handoffAvailable.getOrPut(web) {
                handoffIntent(web, "x").resolveActivity(packageManager) != null
            }
            override fun chooseSort(sort: String) { graph.model.setValue("drawerSort", sort) }
            override fun openDrawerSettings() {
                startActivity(Intent(this@HomeActivity, dev.oneform.launcher.settings.SettingsActivity::class.java))
            }
            override fun loadShortcuts() { graph.model.loadSearchShortcuts { list -> views?.drawer?.setShortcuts(list) } }
            override fun openHiddenApps() { views?.let { openHiddenApps(it) } }
            override fun setQuiet(user: android.os.UserHandle, quiet: Boolean) { graph.model.setQuietMode(user, quiet) }
            override fun loadExtras(contacts: Boolean) {
                val app = applicationContext
                graph.backupExecutor.execute {
                    val pages = dev.oneform.launcher.drawer.SearchExtras.systemSettings(app)
                    val people = if (contacts) dev.oneform.launcher.drawer.SearchExtras.contacts(app) else emptyList()
                    runOnUiThread { views?.drawer?.setExtras(pages, people) }
                }
            }
            override fun openIntent(intent: Intent, view: View) {
                val opts = ActivityOptions.makeScaleUpAnimation(view, 0, 0, view.width, view.height)
                runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), opts.toBundle()) }
                    .onFailure { views?.snackbar?.show(getString(R.string.app_not_available)) }
            }
            override fun copyText(text: String) {
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("OneForm", text))
                // Android 13+ shows its own confirmation for clipboard writes; below that, one line here.
                if (Build.VERSION.SDK_INT < 33) views?.snackbar?.show(getString(R.string.copied))
            }
            override fun privateSettings(): (() -> Unit)? {
                // R7: the intent exists from API 36 (and may still be null): otherwise no button at all.
                if (privateSettingsAvailable == null) {
                    privateSettingsAvailable = runCatching { graph.appsRepository.privateSpaceSettings() != null }.getOrDefault(false)
                }
                if (privateSettingsAvailable == false) return null
                return {
                    val sender = runCatching { graph.appsRepository.privateSpaceSettings() }
                        .onFailure { Log.w(TAG, "private space settings intent", it) }.getOrNull()
                    val started = sender?.let { runCatching { startIntentSender(it, null, 0, 0, 0) }.onFailure { e -> Log.w(TAG, "private space settings start", e) } }
                    val ok = started?.isSuccess == true
                    Log.i(TAG, "private space settings: sender=${sender != null} started=$ok")
                    if (!ok) {
                        privateSettingsAvailable = false
                        views?.snackbar?.show(getString(R.string.not_available_device))
                    }
                }
            }
        })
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
        lateinit var vRef: Views
        val picker = WidgetPicker(this, dragLayer, graph.modelHandler, object : WidgetPicker.Host {
            override fun providers() = runCatching {
                android.appwidget.AppWidgetManager.getInstance(this@HomeActivity).getInstalledProvidersForProfile(android.os.Process.myUserHandle())
            }.getOrDefault(emptyList())
            override fun spans(info: android.appwidget.AppWidgetProviderInfo) = home.metrics?.let { WidgetSizes.spans(info, it) }
            override fun add(info: android.appwidget.AppWidgetProviderInfo) {
                val sp = spans(info) ?: return
                vRef.picker.close()
                vRef.flow.start(info, null, null, sp.w, sp.h)
            }
            override fun drag(info: android.appwidget.AppWidgetProviderInfo, card: View, bounds: RectF, preview: android.graphics.drawable.Drawable?) {
                val sp = spans(info) ?: return
                vRef.picker.close()
                vRef.drag.startDrag(card, bounds, { c, dst ->
                    preview?.let { it.setBounds(dst.left.toInt(), dst.top.toInt(), dst.right.toInt(), dst.bottom.toInt()); it.draw(c) }
                }, null, DragController.NewItem.Widget(info, sp.w, sp.h))
            }
            override fun onClosed() = updateOverlayBack()
        }).apply { applyStyle(palette, dragLayer.insets) }
        dragLayer.addView(picker, FrameLayout.LayoutParams(match))
        dragLayer.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dragLayer.addView(snackbar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // Callbacks go through `views`: StateController reports progress 0 from its constructor, before it is set.
        val state = StateController(this, dragLayer, home, workspace, scrim, drawer) { p ->
            views?.let { updateSystemBars(it, p) }
        }
        val hints = WallpaperHints(this, graph.modelHandler) { _ ->
            views?.let {
                it.home.darkText = labelsDark(it)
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
        vRef = v
        v.picker = picker
        v.flow = WidgetFlow(this, { graph.widgetHost }) { pending, ok -> onWidgetFlowDone(v, pending, ok) }
        v.resize = WidgetResizeFrame(this, dragLayer, object : WidgetResizeFrame.Host {
            override fun cellOf(item: WidgetItem): CellLayout? = v.workspace.pages.getOrNull(item.page)
            override fun others(item: WidgetItem) = (v.layout?.items ?: emptyList())
                .filter { it.container == ItemInfo.CONTAINER_WORKSPACE && it.page == item.page && it.id != item.id }.map { it.rect }
            override val step: Int get() = v.settings.step
            override fun limits(item: WidgetItem): WidgetSpans.Spans? {
                val info = android.appwidget.AppWidgetManager.getInstance(this@HomeActivity).getAppWidgetInfo(item.appWidgetId) ?: return null
                val m = v.home.metrics ?: return null
                return WidgetSizes.spans(info, m).let { if (v.settings.subgrid) it else it.copy(minW = (it.minW + 1) / 2 * 2, minH = (it.minH + 1) / 2 * 2) }
            }
            override fun preview(item: WidgetItem, r: CellRect, insets: WidgetInsets) {
                val view = DragHost(v).findView(item.id) ?: return
                (view.layoutParams as? CellLayout.LayoutParams)?.let { it.x = r.x; it.y = r.y; it.w = r.w; it.h = r.h }
                view.requestLayout()
                val m = v.home.metrics
                if (view is WidgetHostView && m != null) WidgetSizes.apply(view, insets, r.w, r.h, m)
            }
            override fun commit(item: WidgetItem, r: CellRect) { graph.model.resizeItem(item.id, r) }
            override fun commitInsets(item: WidgetItem, insets: WidgetInsets) { graph.model.setWidgetInsets(item.id, insets) }
            override fun areaDp(item: WidgetItem, r: CellRect): Pair<Int, Int>? {
                val m = v.home.metrics ?: return null
                return (r.w * m.cellWidth / m.density / 2f).toInt() to (r.h * m.cellHeight / m.density / 2f).toInt()
            }
            override val insetsTop: Int get() = dragLayer.insets.top
            override val insetsBottom: Int get() = dragLayer.insets.bottom
            override fun onClosed() = updateOverlayBack()
        }).apply { applyPalette(palette) }
        dragLayer.addView(v.resize, FrameLayout.LayoutParams(match))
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
        v.access = AccessibleMove(this, workspace, dock, { dragLayer.announceForAccessibility(it) },
            commit = { moves -> graph.model.moveItems(moves) },
            intoFolder = { id, folder -> graph.model.folderDrop(folder, LauncherModel.Incoming.Existing(id)) },
            folderName = { folderLabel(it) },
        )
        views = v
        workspace.onEmptyLongPress = {
            if (v.state.state == StateController.State.HOME && v.state.progress == 0f && !v.edit.active) enterEdit(v)
        }
        workspace.onEmptyTap = {
            if (v.edit.active) v.edit.deselect() else onEmptyTap(v)
        }
        state.onFlick = { up -> perform(v, if (up) v.settings.gestureUp else v.settings.gestureDown) }
        graph.badges.listeners += badgeListener
        drawer.adapter.badgeOf = { e -> badgeTotal(v, e.packageName, e.key.user) }
        state.drawerBlocked = {
            // Nothing opens over something already open on home (owner report: the drawer came up while resizing a
            // widget and inside a folder): the resize frame, a folder, the widget picker, a menu, the move targets.
            v.edit.active || dragLayer.streamClaimed || v.resize.isOpen || v.folder.isOpen || v.picker.isOpen ||
                v.popup.isShowing || v.access.active ||
                widgetScrollsAt(v, dragLayer.router.downX, dragLayer.router.downY, vertical = true)
        }
        workspace.horizontalBlocked = { widgetScrollsAt(v, dragLayer.router.downX, dragLayer.router.downY, vertical = false) }
        state.onTapOutside = { if (v.edit.active) v.edit.exit() }
        dragLayer.onPinchIn = {
            if (v.state.state == StateController.State.HOME && v.state.progress == 0f && !v.edit.active) perform(v, v.settings.gesturePinch)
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
            updateWallpaperOffset(pos)
            if (kotlin.math.abs(pos - pos.roundToInt()) < 0.01f) v.edit.onPageChanged()
        }
        home.onMetricsChanged = { m -> drawer.applyStyle(m, palette) }
        pill.setOnClickListener {
            state.openDrawer()
            drawer.focusSearch(showKeyboard = true)
        }
        state.drawerBack = { drawer.onBack() }
        state.onStateChanged = { st ->
            if (st == StateController.State.DRAWER) views?.let { dismissHint(it) }
            if (st == StateController.State.HOME) drawer.onClosed()
            else if (v.settings.drawerKeyboard && !drawer.hasSearchFocus()) drawer.focusSearch(showKeyboard = true)
        }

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
        graph.badges.listeners -= badgeListener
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
        v.drawer.applySettings(settings)
        dev.oneform.launcher.ui.Haptics.enabled = settings.haptics
        dev.oneform.launcher.ui.Compat.reduceMotionSetting = settings.reduceMotion
        v.home.darkText = labelsDark(v)
        v.home.restyle()
        // Gestures (PLAN 10 T2).
        v.state.swipeUpOpensDrawer = settings.gestureUp == dev.oneform.launcher.gestures.GestureAction.Drawer.value
        v.state.swipeUpEnabled = settings.gestureUp != dev.oneform.launcher.gestures.GestureAction.None.value
        v.state.swipeDownEnabled = settings.gestureDown != dev.oneform.launcher.gestures.GestureAction.None.value
        v.drawer.adapter.badgeCounts = settings.badges == "counts"
        applyBadges(v)
        // Drawer background opacity (DESIGN 2.5 default 92% light, 88% dark) and the folder panel's columns.
        v.scrim.setBackgroundColor(if (settings.drawerOpacity < 0f) v.palette.drawerSheet else Palette.withAlpha(v.palette.surface, settings.drawerOpacity))
        v.folder.columns = settings.folderColumns
        updateSystemBars(v, v.state.progress)
        if (fullyDrawnReported) {
            wallpaperPages = -1
            updateWallpaperOffset(v.workspace.scrollX.toFloat() / v.workspace.width.coerceAtLeast(1))
        }
        notifyHomeListeners()
    }

    override fun bindUsage(usage: Map<ComponentKey, dev.oneform.launcher.data.UsageDao.Usage>) {
        views?.drawer?.setUsage(usage)
    }

    /** Typing on a hardware keyboard on the home screen opens search with that text (DESIGN 5). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val v = views
        val ch = event.unicodeChar
        if (v != null && v.state.state == StateController.State.HOME && !v.edit.active && !v.drag.isDragging &&
            ch != 0 && !Character.isISOControl(ch) && !Character.isWhitespace(ch)
        ) {
            v.state.openDrawer()
            v.drawer.focusSearch(showKeyboard = false, text = String(Character.toChars(ch)))
            return true
        }
        return super.onKeyDown(keyCode, event)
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
        val existing = HashMap<Long, View>()
        fun collect(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                (child as? ItemView)?.item?.let { existing[it.id] = child }
            }
        }
        v.workspace.pages.forEach(::collect)
        collect(v.dock)

        for (item in layout.items) {
            val parent: CellLayout = if (item.inDock) v.dock else pages.getOrNull(item.page) ?: continue
            val old = existing.remove(item.id)
            val view: View = when (item) {
                is WidgetItem -> widgetView(v, old, item, defer = firstBind)
                is AppItem, is ShortcutItem, is FolderItem -> itemView(old as? IconView, item, onWallpaper = true)
                else -> continue
            }
            // A placeholder replaced by the live widget (or the reverse) must leave its parent.
            if (old != null && old !== view) (old.parent as? ViewGroup)?.removeView(old)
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
        if (firstBind) dragLayer.postOnAnimation { if (v.pendingWidgets.isNotEmpty()) createNextWidget(v) else startWidgetListening(v) }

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
                dragLayer.viewTreeObserver.registerFrameCommitCallback {
                    reportFullyDrawn()
                    // Deferred from the start path: the drawer's search field and the wallpaper offsets.
                    dragLayer.post {
                        views?.drawer?.finishBuild()
                        startUpdateWatch()
                        // The folder panel, when the main thread is idle (phase 11: its first open was janky).
                        android.os.Looper.myQueue().addIdleHandler { views?.folder?.prepare(); false }
                        wallpaperPages = -1
                        views?.let { updateWallpaperOffset(it.workspace.scrollX.toFloat() / it.workspace.width.coerceAtLeast(1)) }
                    }
                    // Settings > System > Diagnostics: process start to this frame (cold starts only).
                    // API 33+: when the system asked for the process (a pre-forked one may be seconds older).
                    val start = if (android.os.Build.VERSION.SDK_INT >= 33) android.os.Process.getStartRequestedUptimeMillis()
                    else android.os.Process.getStartUptimeMillis()
                    val ms = android.os.SystemClock.uptimeMillis() - start
                    if (ms < 10_000) graph.modelHandler.post { graph.dpPrefs.lastColdStartMs = ms }
                }
            }
            showHomeHint(v)
        }
        notifyHomeListeners()
    }

    private var updateScope: kotlinx.coroutines.CoroutineScope? = null

    /**
     * The in-app updater (docs/RELEASE_PIPELINE.md), after the first frame: a check at most every six hours while the
     * home screen is used, and one snackbar per new build that opens Settings, where the update card is.
     */
    private fun startUpdateWatch() {
        if (updateScope != null || !graph.updater.enabled) return
        val scope = kotlinx.coroutines.MainScope()
        updateScope = scope
        scope.launch {
            graph.updater.state.collect { s ->
                if (s is dev.oneform.launcher.update.UpdateState.Available && s.release.build != graph.announcedUpdate) {
                    graph.announcedUpdate = s.release.build
                    views?.snackbar?.show(getString(R.string.update_available), getString(R.string.update_action)) {
                        startActivity(Intent(this@HomeActivity, dev.oneform.launcher.settings.SettingsActivity::class.java))
                    }
                }
            }
        }
        checkForUpdate()
    }

    private fun checkForUpdate() {
        val v = views ?: return
        if (updateScope == null || !v.bound || !graph.model.settingsLoaded || !v.settings.checkUpdates) return
        graph.updater.check(minIntervalMs = UPDATE_CHECK_MS)
    }

    /** Settings previews draw the real home content (phase 07). */
    fun previewSource(): View? = views?.home
    fun previewMetrics(): HomeMetrics? = views?.home?.metrics

    /**
     * Settings > Folders preview when no folder is on screen: a folder icon of the first four apps on home, in the
     * current style, measured to one cell.
     */
    fun previewSampleFolder(): View? {
        val v = views ?: return null
        val m = v.home.metrics ?: return null
        val icons = (v.layout?.items ?: emptyList()).filterIsInstance<AppItem>().filter { !it.inFolder && it.restore == 0 }
            .take(4).map { graph.iconLoader.peek(it.key) }
        val icon = IconView(this, true)
        icon.bindFolder(getString(R.string.folder_hint), icons)
        v.home.styleForPreview(icon)
        icon.measure(
            View.MeasureSpec.makeMeasureSpec(m.cellWidth.roundToInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(m.cellHeight.roundToInt(), View.MeasureSpec.EXACTLY),
        )
        icon.layout(0, 0, icon.measuredWidth, icon.measuredHeight)
        return icon
    }

    /** Settings > Folders preview: the bounds, in [previewSource]'s coordinates, of a folder on the page or in the dock. */
    fun previewFolderBounds(): RectF? {
        val v = views ?: return null
        val items = v.layout?.items ?: return null
        val folder = items.filterIsInstance<FolderItem>().firstOrNull { !it.inDock && it.page == v.workspace.currentPage }
            ?: items.filterIsInstance<FolderItem>().firstOrNull { it.inDock } ?: return null
        val icon = findViewForItem(v, folder.id) ?: return null
        val r = RectF(0f, 0f, icon.width.toFloat(), icon.height.toFloat())
        var cur: View = icon
        while (cur !== v.home) {
            r.offset(cur.left + cur.translationX, cur.top + cur.translationY)
            val parent = cur.parent as? View ?: return null
            r.offset(-parent.scrollX.toFloat(), -parent.scrollY.toFloat())
            cur = parent
        }
        return r
    }

    private fun notifyHomeListeners() {
        if (graph.homeListeners.isEmpty()) return
        dragLayer.post { graph.homeListeners.forEach { it() } }
    }

    /** Label colour (DESIGN 2.6): Auto follows the wallpaper's hint; Light and Dark force it. */
    private fun labelsDark(v: Views): Boolean = when (v.settings.labelColor) {
        "light" -> false
        "dark" -> true
        else -> v.hints.darkText
    }

    private var wallpaperPages = -1
    private fun dpi(v: Float): Int = (dp(v) + 0.5f).toInt()

    /** Wallpaper scrolling (Settings > Home screen): the wallpaper follows the pages, or stays centred. */
    private fun updateWallpaperOffset(pos: Float) {
        val v = views ?: return
        val token = dragLayer.windowToken ?: return
        val wm = android.app.WallpaperManager.getInstance(this)
        val n = v.workspace.pageCount
        if (!v.settings.wallpaperScroll || n < 2) {
            if (wallpaperPages != 0) {
                wallpaperPages = 0
                wm.setWallpaperOffsetSteps(1f, 1f)
                wm.setWallpaperOffsets(token, 0.5f, 0.5f)
            }
            return
        }
        if (wallpaperPages != n) {
            wallpaperPages = n
            wm.setWallpaperOffsetSteps(1f / (n - 1), 1f)
        }
        wm.setWallpaperOffsets(token, (pos / (n - 1)).coerceIn(0f, 1f), 0.5f)
    }

    /** One dismissible line above the dock after onboarding (DESIGN 9). */
    private fun showHomeHint(v: Views) {
        graph.modelHandler.post {
            if (graph.dpPrefs.homeHint != 1) return@post
            runOnUiThread {
                if (v.hint != null) return@runOnUiThread
                val hint = android.widget.TextView(this).apply {
                    setText(dev.oneform.launcher.R.string.home_hint)
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, dev.oneform.launcher.ui.TypeScale.BODY)
                    setTextColor(v.palette.onSurface)
                    gravity = Gravity.CENTER
                    minHeight = dpi(48f)
                    setPadding(dpi(20f), 0, dpi(20f), 0)
                    background = dev.oneform.launcher.ui.StateLayerDrawable(
                        dp(24f), Palette.withAlpha(v.palette.surfaceContainerHigh, 0.94f), v.palette.onSurface, v.palette.accent, dp(dev.oneform.launcher.ui.Dimens.RING),
                    )
                    isFocusable = true
                    contentDescription = getString(dev.oneform.launcher.R.string.home_hint) + ". " + getString(dev.oneform.launcher.R.string.dismiss)
                    setOnClickListener { dismissHint(v) }
                }
                // Centred on the page-indicator band, just above the dock: it overlaps no icon or label.
                val m = v.home.metrics
                val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(48f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                lp.bottomMargin = if (m != null) (m.height - (m.indicatorTop + m.indicatorBottom) / 2f - dp(24f)).roundToInt() else dpi(200f)
                dragLayer.addView(hint, lp)
                v.hint = hint
                v.edit.onEnter = { dismissHint(v) }
            }
        }
    }

    /** The hint goes for good once tapped, or once the user opened the drawer or edit mode (what it teaches). */
    private fun dismissHint(v: Views) {
        val hint = v.hint ?: return
        dragLayer.removeView(hint)
        v.hint = null
        v.edit.onEnter = null
        graph.modelHandler.post { graph.dpPrefs.homeHint = 2 }
    }

    /** Settings > System > Measure: frame times of this window for [ms] (DESIGN M5 diagnostics). */
    fun measureFrames(ms: Long) {
        val thread = android.os.HandlerThread("of-frames").apply { start() }
        val handler = android.os.Handler(thread.looper)
        val totals = ArrayList<Float>()
        var janky = 0
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            if (metrics.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val total = metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000f
            val deadline = if (android.os.Build.VERSION.SDK_INT >= 31) metrics.getMetric(android.view.FrameMetrics.DEADLINE) / 1_000_000f else 16.7f
            totals += total
            if (total > deadline) janky++
        }
        window.addOnFrameMetricsAvailableListener(listener, handler)
        dragLayer.postDelayed({
            runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            handler.post {
                val sorted = totals.sorted()
                val p95 = if (sorted.isEmpty()) 0f else sorted[((sorted.size - 1) * 0.95f).roundToInt()]
                graph.lastFrameStats = Triple(sorted.size, if (sorted.isEmpty()) 0f else janky * 100f / sorted.size, p95)
                thread.quitSafely()
            }
        }, ms)
    }

    override fun bindHiddenApps(hidden: List<AppEntry>) {
        views?.drawer?.setHiddenApps(hidden)
        hiddenSuspended = hidden.filter { it.suspended }.map { it.key }.toSet()
        views?.let { updateSuspended(it) }
    }

    private var shownSuspended: Set<ComponentKey> = emptySet()
    private var hiddenSuspended: Set<ComponentKey> = emptySet()

    /** Suspended apps on home and in folders (DESIGN 11): 40%, desaturated. */
    private fun updateSuspended(v: Views) {
        suspendedKeys = shownSuspended + hiddenSuspended
        forEachIcon(v) { icon -> icon.suspended = icon.key in suspendedKeys }
    }

    /** Every icon on home: pages, dock and the open folder. */
    private fun forEachIcon(v: Views, action: (IconView) -> Unit) {
        for (p in v.workspace.pages) for (i in 0 until p.childCount) (p.getChildAt(i) as? IconView)?.let(action)
        for (i in 0 until v.dock.childCount) (v.dock.getChildAt(i) as? IconView)?.let(action)
        if (v.folder.isOpen) v.folder.childIcons().forEach(action)
    }

    // ---- badges (PLAN 10 T1) -------------------------------------------------------------------------------------

    private fun badgeTotal(v: Views, pkg: String, user: android.os.UserHandle): Int {
        if (v.settings.badges == "off") return 0
        return graph.badges.badges[dev.oneform.launcher.core.badges.BadgeTable.App(pkg, user)]?.count ?: 0
    }

    private fun badgeFor(v: Views, item: ItemInfo): Int = when (item) {
        is AppItem -> if (item.restore != 0) 0 else badgeTotal(v, item.key.packageName, item.key.user)
        is ShortcutItem -> badgeTotal(v, item.packageName, item.user)
        is FolderItem -> item.children.sumOf { badgeFor(v, it) }   // a dot if any child has one; the sum in count mode
        else -> 0
    }

    private fun applyBadges(v: Views) {
        val counts = v.settings.badges == "counts"
        forEachIcon(v) { icon -> icon.item?.let { icon.setBadge(badgeFor(v, it), counts) } }
        v.drawer.adapter.refreshBadges()
    }

    override fun bindProfiles(profiles: List<dev.oneform.launcher.model.AppsRepository.ProfileState>) {
        views?.drawer?.setProfiles(profiles)
    }

    override fun bindInstallProgress(progress: Map<Pair<String, android.os.UserHandle>, Float>) {
        installProgress = progress
        val v = views ?: return
        forEachIcon(v) { icon ->
            val a = icon.item as? AppItem ?: return@forEachIcon
            icon.progress = if (a.restore != 0) progress[a.key.packageName to a.key.user] ?: -1f else -1f
        }
    }

    /** "Add new apps to home" (PLAN 10 T3): the snackbar now, or on the next resume. */
    override fun appAutoAdded(title: String, itemId: Long) {
        if (resumed) showAutoAdded(title, itemId) else pendingAdded = title to itemId
    }

    private fun showAutoAdded(title: String, itemId: Long) {
        views?.snackbar?.show(getString(R.string.added_app, title), getString(R.string.undo)) { graph.model.removeAutoAdded(itemId) }
    }

    override fun showMessage(text: String) {
        views?.snackbar?.show(text)
    }

    /** Drawer overflow > Hidden apps, behind the device credential when "Lock hidden apps" is on (PLAN 09 T4). */
    private fun openHiddenApps(v: Views) {
        val secure = getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
        if (!v.settings.lockHidden || !secure) {
            v.drawer.showHidden(true)
            return
        }
        val b = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(getString(R.string.unlock_hidden))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            b.setDeviceCredentialAllowed(true)
        }
        runCatching {
            b.build().authenticate(android.os.CancellationSignal(), mainExecutor,
                object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
                        views?.drawer?.showHidden(true)
                    }
                })
        }.onFailure { Log.w(TAG, "hidden apps lock", it) }   // never shown without the check
    }

    override fun bindApps(apps: List<AppEntry>) {
        val v = views ?: return
        v.appCount = apps.size
        v.drawer.setApps(apps)
        shownSuspended = apps.filter { it.suspended }.map { it.key }.toSet()
        updateSuspended(v)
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
        // The folder panel too, open or kept for the next open (owner report: blank icons inside folders).
        for (icon in v.folder.childIcons()) {
            val key = icon.key ?: continue
            graph.iconLoader.peek(key)?.let { icon.setIcon(it) }
        }
        v.drawer.adapter.refreshIcons()
    }

    // ---- gestures (PLAN 10 T2) ------------------------------------------------------------------------------------

    /** Runs a gesture's action (DESIGN 5). Shade and quick settings fall back to a snackbar when Android refuses. */
    private fun perform(v: Views, value: String) {
        val a = dev.oneform.launcher.gestures.GestureAction.parse(value) ?: return
        when (a) {
            GestureAction.Drawer -> v.state.openDrawer()
            GestureAction.Search -> {
                v.state.openDrawer()
                v.drawer.focusSearch(showKeyboard = true)
            }
            GestureAction.Notifications -> if (!dev.oneform.launcher.gestures.SystemActions.expandNotifications(this)) notAvailable(v)
            GestureAction.QuickSettings -> if (!dev.oneform.launcher.gestures.SystemActions.expandQuickSettings(this)) notAvailable(v)
            GestureAction.Edit -> enterEdit(v)
            GestureAction.LockScreen -> if (!dev.oneform.launcher.gestures.SystemActions.lockScreen()) needsActionService(v)
            GestureAction.Recents -> if (!dev.oneform.launcher.gestures.SystemActions.recents()) needsActionService(v)
            GestureAction.None -> Unit
            is dev.oneform.launcher.gestures.GestureAction.App -> {
                val user = graph.userSerials.user(a.serial)
                val cn = android.content.ComponentName.unflattenFromString(a.component)
                if (user == null || cn == null) notAvailable(v)
                else launch(ComponentKey(cn, user), v.workspace)
            }
            is dev.oneform.launcher.gestures.GestureAction.Shortcut -> {
                val user = graph.userSerials.user(a.serial)
                if (user == null) notAvailable(v) else launchShortcut(a.packageName, a.id, user, v.workspace)
            }
        }
        if (a != GestureAction.None) dev.oneform.launcher.ui.Haptics.tick(v.workspace)
    }

    private fun notAvailable(v: Views) = v.snackbar.show(getString(R.string.not_available_device))

    /** Lock screen and recent apps need the optional accessibility service: say so, with a way there. */
    private fun needsActionService(v: Views) = v.snackbar.show(getString(R.string.needs_action_service), getString(R.string.open)) {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** A tap on empty space; a second one within the double-tap timeout and slop is the double-tap gesture. */
    private fun onEmptyTap(v: Views) {
        if (v.settings.gestureDoubleTap == dev.oneform.launcher.gestures.GestureAction.None.value) return
        val now = android.os.SystemClock.uptimeMillis()
        val x = dragLayer.router.downX
        val y = dragLayer.router.downY
        val slop = android.view.ViewConfiguration.get(this).scaledDoubleTapSlop
        if (now - lastTapUp <= android.view.ViewConfiguration.getDoubleTapTimeout() &&
            kotlin.math.hypot(x - lastTapX, y - lastTapY) <= slop
        ) {
            lastTapUp = 0L
            perform(v, v.settings.gestureDoubleTap)
        } else {
            lastTapUp = now
            lastTapX = x
            lastTapY = y
        }
    }

    // ---- layout lock (PLAN 10 T5, DESIGN 11) -----------------------------------------------------------------------

    private fun enterEdit(v: Views) {
        if (v.settings.lockLayout) showLocked(v) else if (!v.edit.active) v.edit.enter()
    }

    private fun showLocked(v: Views) {
        v.snackbar.show(getString(R.string.layout_locked), getString(R.string.unlock)) { graph.model.setValue("lockLayout", "false") }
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

        override fun openWidgets() {
            v.picker.applyStyle(v.palette, dragLayer.insets)
            v.picker.open()
            updateOverlayBack()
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
            for (p in v.workspace.pages) for (i in 0 until p.childCount) (p.getChildAt(i) as? WidgetHostView)?.interceptTaps = active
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
        if (v.settings.lockLayout && !item.inFolder) {
            // Layout lock (DESIGN 11): the menu still opens; moving the finger says why nothing moves.
            dev.oneform.launcher.ui.Haptics.longPress(icon)
            if (item is AppItem || item is ShortcutItem) showPopup(v, icon, item, null)
            dragLayer.streamClaimed = true
            dragLayer.moveWatcher = { v.popup.dismiss(); showLocked(v) }
            return
        }
        v.drag.startDrag(icon, item, null)
        if (!v.edit.active && (item is AppItem || item is ShortcutItem)) showPopup(v, icon, item, null)
    }

    private fun startDrawerDrag(entry: AppEntry, icon: IconView) {
        val v = views ?: return
        if (!icon.hasIcon()) return
        v.popup.dismiss(animate = false)
        val private = entry.profile == dev.oneform.launcher.model.Profile.PRIVATE
        if (private || v.settings.lockLayout) {
            // Private-space apps never go on home (PLAN 10 T4); a locked layout takes nothing new (DESIGN 11).
            dev.oneform.launcher.ui.Haptics.longPress(icon)
            showPopup(v, icon, null, entry)
            dragLayer.streamClaimed = true
            dragLayer.moveWatcher = {
                v.popup.dismiss()
                if (private) v.snackbar.show(getString(R.string.private_not_on_home)) else showLocked(v)
            }
            return
        }
        v.drag.startDrag(icon, null, DragController.NewItem.App(entry))
        showPopup(v, icon, null, entry)
    }

    // ---- items, folders, menu (phase 04) -----------------------------------------------------------------------

    /** Builds or rebinds an item's view (home screen, dock or folder). */
    private fun itemView(existing: IconView?, item: ItemInfo, onWallpaper: Boolean): IconView {
        val view = existing ?: IconView(this, onWallpaper).also { icon ->
            icon.setOnClickListener { onItemClick(icon) }
            icon.setOnLongClickListener { startItemDrag(icon); true }
        }
        if (view.item != item) {
            view.item = item
            when (item) {
                is AppItem -> {
                    val bitmap = if (item.restore != 0) null else graph.iconLoader.peek(item.key)
                    view.bind(item.key, item.title, bitmap)
                    if (bitmap == null && item.restore == 0) requestIcon(item.key)
                    view.pending = item.restore != 0
                    if (item.restore != 0) view.setBaseDescription(getString(R.string.app_not_installed, item.title))
                }
                is ShortcutItem -> view.bind(null, item.title, item.icon)
                is FolderItem -> {
                    view.bindFolder(folderLabel(item), previews(item))
                    view.setBaseDescription(getString(R.string.folder_items, folderLabel(item), item.children.size))
                }
                is WidgetItem -> Unit
            }
            setItemActions(view, item)
        }
        // Phase 10: badge, suspended, install progress.
        views?.let { v -> view.setBadge(badgeFor(v, item), v.settings.badges == "counts") }
        val app = item as? AppItem
        view.suspended = app != null && app.key in suspendedKeys
        view.progress = app?.takeIf { it.restore != 0 }?.let { installProgress[it.key.packageName to it.key.user] } ?: -1f
        return view
    }

    private fun findViewForItem(v: Views, id: Long): IconView? = DragHost(v).findView(id) as? IconView

    // ---- widgets (phase 05) -------------------------------------------------------------------------------------

    /**
     * Drag-free editing (DESIGN 10): the TalkBack actions that fit [item], replaced whenever the view is rebound. Move
     * (to a free place, the dock or a folder), Remove, the long-press menu (shortcuts, edit, widgets), App info and
     * Uninstall. A locked layout refuses moves and removals with the usual message.
     */
    private fun setItemActions(icon: IconView, item: ItemInfo) {
        for (id in icon.a11yActions) ViewCompat.removeAccessibilityAction(icon, id)
        icon.a11yActions.clear()
        fun add(label: String, run: (Views, ItemInfo) -> Unit) {
            icon.a11yActions += ViewCompat.addAccessibilityAction(icon, label) { _, _ ->
                val cur = views ?: return@addAccessibilityAction false
                val now = icon.item ?: return@addAccessibilityAction false
                run(cur, now)
                true
            }
        }
        if (!item.inFolder) add(getString(R.string.a11y_move)) { cur, it ->
            if (cur.settings.lockLayout) showLocked(cur) else cur.access.start(it, cur.layout?.items ?: emptyList(), cur.settings.dockCount)
        }
        add(getString(R.string.a11y_remove)) { cur, it -> if (cur.settings.lockLayout) showLocked(cur) else DragHost(cur).removeItem(it) }
        if (item is AppItem || item is ShortcutItem) add(getString(R.string.a11y_menu)) { cur, it -> showPopup(cur, icon, it, null) }
        if (item is AppItem && item.restore == 0) {
            add(getString(R.string.menu_app_info)) { _, it ->
                val key = (it as? AppItem)?.key ?: return@add
                runCatching { getSystemService(LauncherApps::class.java).startAppDetailsActivity(key.component, key.user, null, null) }
            }
            add(getString(R.string.drop_uninstall)) { cur, it ->
                val pkg = (it as? AppItem)?.key?.packageName ?: return@add
                if (DragHost(cur).canUninstall(pkg)) DragHost(cur).uninstall(pkg)
                else dragLayer.announceForAccessibility(getString(R.string.a11y_cant_uninstall))
            }
        }
    }

    /** Widgets (DESIGN 10): Move, Remove, and Wider, Narrower, Taller, Shorter by one cell within the widget's limits. */
    private fun setWidgetActions(v: Views, view: View, current: () -> WidgetItem?) {
        fun add(label: String, run: (Views, WidgetItem) -> Unit) {
            ViewCompat.addAccessibilityAction(view, label) { _, _ ->
                val cur = views ?: return@addAccessibilityAction false
                val item = current() ?: return@addAccessibilityAction false
                run(cur, item)
                true
            }
        }
        add(getString(R.string.a11y_move)) { cur, it ->
            if (cur.settings.lockLayout) showLocked(cur) else cur.access.start(it, cur.layout?.items ?: emptyList(), cur.settings.dockCount)
        }
        add(getString(R.string.a11y_remove)) { cur, it -> if (cur.settings.lockLayout) showLocked(cur) else DragHost(cur).removeItem(it) }
        add(getString(R.string.a11y_wider)) { cur, it -> resizeWidgetBy(cur, it, 2, 0) }
        add(getString(R.string.a11y_narrower)) { cur, it -> resizeWidgetBy(cur, it, -2, 0) }
        add(getString(R.string.a11y_taller)) { cur, it -> resizeWidgetBy(cur, it, 0, 2) }
        add(getString(R.string.a11y_shorter)) { cur, it -> resizeWidgetBy(cur, it, 0, -2) }
    }

    private fun resizeWidgetBy(v: Views, item: WidgetItem, dw: Int, dh: Int) {
        if (v.settings.lockLayout) { showLocked(v); return }
        val page = v.workspace.pages.getOrNull(item.page) ?: return
        val cols = page.cols * 2
        val rows = page.rows * 2
        val info = runCatching { android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(item.appWidgetId) }.getOrNull()
        // The same limits as the resize frame: whole cells unless subgrid positioning is on.
        val limits = info?.let { i -> v.home.metrics?.let { m -> WidgetSizes.spans(i, m) } }
            ?.let { if (v.settings.subgrid) it else it.copy(minW = (it.minW + 1) / 2 * 2, minH = (it.minH + 1) / 2 * 2) }
        val minW = limits?.minW ?: 2
        val minH = limits?.minH ?: 2
        val maxW = minOf(limits?.maxW ?: cols, cols)
        val maxH = minOf(limits?.maxH ?: rows, rows)
        val w = (item.w + dw).coerceIn(minOf(minW, item.w), maxOf(maxW, item.w))
        val h = (item.h + dh).coerceIn(minOf(minH, item.h), maxOf(maxH, item.h))
        if (w == item.w && h == item.h) {
            dragLayer.announceForAccessibility(getString(R.string.a11y_cant_resize))
            return
        }
        // Grow right and down; at the edge, from the other side.
        val r = CellRect(item.x.coerceAtMost(cols - w).coerceAtLeast(0), item.y.coerceAtMost(rows - h).coerceAtLeast(0), w, h)
        val others = (v.layout?.items ?: emptyList()).filter { !it.inDock && it.page == item.page && it.id != item.id }.map { it.rect }
        if (!dev.oneform.launcher.core.grid.Occupancy.of(cols, rows, others).isFree(r)) {
            dragLayer.announceForAccessibility(getString(R.string.a11y_no_room))
            return
        }
        graph.model.resizeItem(item.id, r)
        dragLayer.announceForAccessibility(getString(R.string.a11y_resized, (w + 1) / 2, (h + 1) / 2))
    }

    /** A widget's view: the live widget, or a placeholder (setup needed, app missing, or creation deferred). */
    private fun widgetView(v: Views, existing: View?, item: WidgetItem, defer: Boolean): View {
        if (defer && item.restore == 0) {
            // Cold start: no provider lookup before the first frame; the live view replaces this after it.
            v.pendingWidgets += item
            return (existing as? WidgetPlaceholderView ?: WidgetPlaceholderView(this)).also { it.bind(item, null, "", v.palette) }
        }
        val info = if (item.restore == 0) runCatching {
            android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(item.appWidgetId)
        }.getOrNull() else null
        if (info != null) {
            if (existing is WidgetHostView && existing.appWidgetId == item.appWidgetId) {
                existing.item = item
                v.home.metrics?.let { WidgetSizes.apply(existing, item.insets, item.w, item.h, it) }
                return existing
            }
            return createWidgetView(v, item, info)
        }
        val holder = (existing as? WidgetPlaceholderView) ?: WidgetPlaceholderView(this).also { ph ->
            ph.setOnClickListener { (ph.item as? WidgetItem)?.let { onPlaceholderClick(v, it) } }
            ph.setOnLongClickListener { (ph.item as? WidgetItem)?.let { startWidgetDrag(v, ph, it) }; true }
            setWidgetActions(v, ph) { ph.item as? WidgetItem }
        }
        val icon = graph.iconLoader.peek(ComponentKey(item.provider, item.user))
            ?: runCatching { (packageManager.getApplicationIcon(item.provider.packageName) as? android.graphics.drawable.BitmapDrawable)?.bitmap }.getOrNull()
        val text = when {
            info != null -> ""
            item.restore and WidgetItem.RESTORE_NOT_INSTALLED != 0 -> getString(R.string.widget_not_installed)
            else -> getString(R.string.widget_setup)
        }
        holder.bind(item, icon, text, v.palette)
        return holder
    }

    private fun createWidgetView(v: Views, item: WidgetItem, info: android.appwidget.AppWidgetProviderInfo): WidgetHostView {
        val view = graph.widgetHost.createView(this, item.appWidgetId, info) as WidgetHostView
        view.item = item
        view.setOnLongClickListener { (view.item as? WidgetItem)?.let { startWidgetDrag(v, view, it) }; true }
        setWidgetActions(v, view) { view.item as? WidgetItem }
        view.interceptTaps = v.edit.active
        view.setOnClickListener { (view.item as? WidgetItem)?.let { if (v.edit.active) openResize(v, it) } }
        v.home.metrics?.let { WidgetSizes.apply(view, item.insets, item.w, item.h, it) }
        return view
    }

    /** Deferred widget creation: one per frame after the first frame (cold start). */
    private fun createNextWidget(v: Views) {
        if (views !== v) return
        startWidgetListening(v)
        val item = v.pendingWidgets.removeFirstOrNull() ?: return
        val holder = DragHost(v).findView(item.id)
        if (holder is WidgetHostView) {   // a later bind already created it
            if (v.pendingWidgets.isNotEmpty()) dragLayer.postOnAnimation { createNextWidget(v) }
            return
        }
        val info = runCatching { android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(item.appWidgetId) }.getOrNull()
        val parent = holder?.parent as? CellLayout
        if (info != null && parent != null) {
            val lp = holder.layoutParams
            parent.removeView(holder)
            parent.addView(createWidgetView(v, item, info), lp)
        }
        if (v.pendingWidgets.isNotEmpty()) dragLayer.postOnAnimation { createNextWidget(v) }
    }

    private fun startWidgetDrag(v: Views, view: View, item: WidgetItem) {
        if (v.drag.isDragging) return
        v.popup.dismiss(animate = false)
        if (v.settings.lockLayout) {
            dev.oneform.launcher.ui.Haptics.longPress(view)
            dragLayer.streamClaimed = true
            dragLayer.moveWatcher = { showLocked(v) }
            showLocked(v)
            return
        }
        val bounds = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        v.drag.startDrag(view, bounds, { c, dst ->
            val save = c.save()
            c.translate(dst.left, dst.top)
            c.scale(dst.width() / view.width.coerceAtLeast(1), dst.height() / view.height.coerceAtLeast(1))
            view.draw(c)
            c.restoreToCount(save)
        }, item, null)
        if (!v.edit.active) {
            val r = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
            dragLayer.mapFromDescendant(view, r)
            val actions = ArrayList<PopupMenu.Action>()
            actions += PopupMenu.Action(GlyphDrawable.Glyph.GRID, getString(R.string.widget_resize)) {
                v.popup.dismiss()
                openResize(v, item)
            }
            val info = runCatching { android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(item.appWidgetId) }.getOrNull()
            if (info != null && info.configure != null &&
                info.widgetFeatures and android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
            ) actions += PopupMenu.Action(GlyphDrawable.Glyph.SETTINGS, getString(R.string.widget_reconfigure)) {
                v.popup.dismiss()
                v.flow.reconfigure(item.appWidgetId)
            }
            actions += PopupMenu.Action(GlyphDrawable.Glyph.CLOSE, getString(R.string.drop_remove)) {
                v.popup.dismiss()
                DragHost(v).removeItem(item)
            }
            v.popup.applyPalette(v.palette, dragLayer.insets)
            v.popup.show(r, actions)
            updateOverlayBack()
        }
    }

    private fun openResize(v: Views, item: WidgetItem) {
        v.edit.deselect()
        v.resize.open(item)
        updateOverlayBack()
    }

    private fun onPlaceholderClick(v: Views, item: WidgetItem) {
        if (item.restore and WidgetItem.RESTORE_NOT_INSTALLED != 0) return
        val info = android.appwidget.AppWidgetManager.getInstance(this).getInstalledProvidersForProfile(item.user)
            .firstOrNull { it.provider == item.provider } ?: return
        v.flow.start(info, item.page, item.rect, item.w, item.h, itemId = item.id)
    }

    private fun onWidgetFlowDone(v: Views, p: WidgetFlow.Pending, ok: Boolean) {
        if (!ok) {
            v.snackbar.show(getString(R.string.widget_not_added), getString(R.string.try_again)) {
                v.flow.start(p.info, p.page, p.rect, p.w, p.h, p.itemId)
            }
            return
        }
        graph.model.addWidget(p.appWidgetId, p.info.provider, p.info.profile, p.page, p.rect, p.w, p.h,
            v.workspace.currentPage, p.itemId) { page ->
            if (p.rect == null && p.itemId < 0) {
                if (page != v.workspace.currentPage) v.workspace.snapToPage(page, animate = true)
                v.snackbar.show(getString(if (page == v.workspace.currentPage) R.string.widget_added else R.string.no_room_new_page))
            }
        }
    }

    /** Does a scrollable view inside a widget sit under ([x], [y])? Then that widget keeps the swipe (DESIGN 5). */
    private fun widgetScrollsAt(v: Views, x: Float, y: Float, vertical: Boolean): Boolean {
        val page = v.workspace.pages.getOrNull(v.workspace.currentPage) ?: return false
        for (i in 0 until page.childCount) {
            val w = page.getChildAt(i) as? WidgetHostView ?: continue
            val pt = floatArrayOf(x, y)
            dragLayer.mapToDescendant(w, pt)
            if (pt[0] < 0 || pt[1] < 0 || pt[0] > w.width || pt[1] > w.height) continue
            return scrollsAt(w, pt[0], pt[1], vertical)
        }
        return false
    }

    private fun scrollsAt(view: View, x: Float, y: Float, vertical: Boolean): Boolean {
        val can = if (vertical) view.canScrollVertically(1) || view.canScrollVertically(-1)
        else view.canScrollHorizontally(1) || view.canScrollHorizontally(-1)
        if (can) return true
        if (view !is ViewGroup) return false
        for (i in view.childCount - 1 downTo 0) {
            val c = view.getChildAt(i)
            if (c.visibility != View.VISIBLE) continue
            val cx = x + view.scrollX - c.left
            val cy = y + view.scrollY - c.top
            if (cx >= 0 && cy >= 0 && cx < c.width && cy < c.height) return scrollsAt(c, cx, cy, vertical)
        }
        return false
    }

    private fun folderLabel(f: FolderItem) = f.title.ifEmpty { getString(R.string.folder_hint) }

    private fun previews(f: FolderItem): List<android.graphics.Bitmap?> = f.children.take(4).map {
        when (it) {
            is AppItem -> graph.iconLoader.peek(it.key).also { b -> if (b == null && it.restore == 0) requestIcon(it.key) }
            is ShortcutItem -> it.icon
            else -> null
        }
    }

    /**
     * An icon home has to draw but that isn't in memory: asked of the model in one batch per frame; [iconsUpdated]
     * fills the views when they arrive.
     */
    private val iconRequests = LinkedHashSet<ComponentKey>()

    private fun requestIcon(key: ComponentKey) {
        if (!iconRequests.add(key) || iconRequests.size > 1) return
        dragLayer.post {
            graph.model.requestIcons(iconRequests.toList())
            iconRequests.clear()
        }
    }

    private fun onItemClick(icon: IconView) {
        val v = views ?: return
        if (v.edit.active && icon.item?.inFolder != true) {
            v.edit.select(icon)
            return
        }
        when (val item = icon.item) {
            is AppItem -> if (item.restore != 0) openStore(item.key.packageName) else launch(item.key, icon)
            is ShortcutItem -> launchShortcut(item.packageName, item.shortcutId, item.user, icon)
            is FolderItem -> {
                v.popup.dismiss(animate = false)
                v.folder.open(item, icon)
        // A panel kept from an earlier open isn't rebound: ask again for any icon it still lacks.
        for (child in v.folder.childIcons()) {
            val a = child.item as? AppItem ?: continue
            if (!child.hasIcon && a.restore == 0) requestIcon(a.key)
        }
                updateOverlayBack()
            }
            else -> Unit
        }
    }

    /** An app that isn't installed yet (DESIGN 11): its store entry, or the web page when no store app resolves. */
    private fun openStore(pkg: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(market) }.recoverCatching { startActivity(web) }
    }

    private fun launchShortcut(pkg: String, id: String, user: android.os.UserHandle, view: View) {
        val r = Rect(0, 0, view.width, view.height)
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val bounds = Rect(r).apply { offset(loc[0], loc[1]) }
        // R15: the shell honours scale-up from the source view (clip-reveal played a centred default on API 35).
        val opts = ActivityOptions.makeScaleUpAnimation(view, 0, 0, view.width, view.height)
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
            if (editable is AppItem) {
                // Label and icon (PLAN 09 T3): a sheet over home.
                startActivity(Intent(this, dev.oneform.launcher.settings.EditAppActivity::class.java)
                    .putExtra("component", editable.key.component.flattenToString())
                    .putExtra("user", graph.userSerials.serial(editable.key.user))
                    .putExtra("label", editable.title))
            } else {
                editLabel(editable)
            }
        }
        if (item == null && entry != null) {
            val hidden = v.drawer.isHidden(entry.key)
            actions += PopupMenu.Action(
                if (hidden) GlyphDrawable.Glyph.SHOW else GlyphDrawable.Glyph.HIDE,
                getString(if (hidden) R.string.menu_unhide else R.string.menu_hide),
            ) {
                v.popup.dismiss()
                graph.model.setHidden(entry.key, !hidden)
                v.snackbar.bringToFront()
                v.snackbar.show(getString(if (hidden) R.string.app_unhidden else R.string.app_hidden, entry.label), getString(R.string.undo)) {
                    graph.model.setHidden(entry.key, hidden)
                }
            }
        }
        if (item != null && !v.settings.lockLayout) actions += PopupMenu.Action(GlyphDrawable.Glyph.CLOSE, getString(R.string.drop_remove)) {
            v.popup.dismiss()
            DragHost(v).removeItem(item)
        }
        if (pkg != null && item !is ShortcutItem && runCatching {
                android.appwidget.AppWidgetManager.getInstance(this).getInstalledProvidersForProfile(android.os.Process.myUserHandle())
                    .any { it.provider.packageName == pkg }
            }.getOrDefault(false)
        ) actions += PopupMenu.Action(GlyphDrawable.Glyph.WIDGETS, getString(R.string.menu_widgets)) {
            v.popup.dismiss()
            v.picker.applyStyle(v.palette, dragLayer.insets)
            v.picker.open(pkg)
            updateOverlayBack()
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
        // The newest notification as the first row (PLAN 10 T1).
        val badgeKey = when {
            key != null -> dev.oneform.launcher.core.badges.BadgeTable.App(key.packageName, key.user)
            item is ShortcutItem -> dev.oneform.launcher.core.badges.BadgeTable.App(item.packageName, item.user)
            else -> null
        }
        val badge = badgeKey?.takeIf { v.settings.badges != "off" }?.let { graph.badges.badges[it] }
        if (badge != null && (badge.title != null || badge.text != null)) {
            v.popup.setNotification(badge.title ?: badge.text ?: "", if (badge.title != null) badge.text else null, badge.notifications) {
                v.popup.dismiss()
                openNotification(badge)
            }
        }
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

    /** Opens a notification from the menu as the shade would: its content intent, then cancelled if it auto-cancels. */
    private fun openNotification(b: dev.oneform.launcher.notify.BadgeRepository.Badge) {
        val pi = b.contentIntent ?: return
        val opts = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
        runCatching { pi.send(this, 0, null, null, null, null, opts) }.onFailure { Log.w(TAG, "notification intent", it) }
        if (b.autoCancel) dev.oneform.launcher.notify.BadgeListenerService.cancel(b.key)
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
        val needed = v.popup.isShowing || v.folder.isOpen || v.picker.isOpen || v.resize.isOpen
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
        v.resize.isOpen -> { v.resize.close(); true }
        v.picker.isOpen -> { v.picker.close(); true }
        v.popup.isShowing -> { v.popup.dismiss(); true }
        v.folder.isOpen -> { v.folder.close(animate = true); true }
        else -> false
    }

    private inner class DragHost(private val v: Views) : DragController.Host {
        override val settings: Settings get() = v.settings
        override val layout: HomeLayout? get() = v.layout

        override fun findView(id: Long): View? {
            fun inGroup(g: ViewGroup): View? {
                for (i in 0 until g.childCount) {
                    val c = g.getChildAt(i)
                    if ((c as? ItemView)?.item?.id == id) return c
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

        override fun commitAddWidget(info: android.appwidget.AppWidgetProviderInfo, page: Int, rect: CellRect) {
            v.flow.start(info, page, rect, rect.w, rect.h)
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

        override fun commitMoves(moves: List<LauncherModel.ItemMove>) {
            graph.model.moveItems(moves)
            // DESIGN 7: a widget that was just dropped shows its resize frame.
            val w = moves.lastOrNull()?.let { m -> v.layout?.items?.firstOrNull { it.id == m.id } } as? WidgetItem
            if (w != null && moves.last().container == ItemInfo.CONTAINER_WORKSPACE) {
                val moved = w.copy(page = moves.last().page, x = moves.last().x, y = moves.last().y)
                dragLayer.postDelayed({ if (views === v && !v.drag.isDragging) openResize(v, moved) }, Motion.DROP_MS + 60)
            }
        }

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

    private fun launch(key: ComponentKey, view: View) {
        graph.model.recordLaunch(key)
        val iconRect = Rect()
        if (view is IconView) view.iconBounds(iconRect) else iconRect.set(0, 0, view.width, view.height)
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val sourceBounds = Rect(iconRect).apply { offset(loc[0], loc[1]) }
        val options = ActivityOptions.makeScaleUpAnimation(
            view, iconRect.left, iconRect.top, iconRect.width(), iconRect.height(),
        )
        try {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(key.component, key.user, sourceBounds, options.toBundle())
            (view as? IconView)?.settlePress()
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
            // Home on home (DESIGN 5): with nothing open on the default page, the configured action.
            val atRest = alreadyOnHome && v.state.state == StateController.State.HOME && v.state.progress == 0f &&
                !v.state.isSettling() && v.workspace.currentPage == v.settings.defaultPage
            when {
                v.edit.active -> v.edit.exit()
                atRest && v.settings.gestureHome != dev.oneform.launcher.gestures.GestureAction.None.value -> perform(v, v.settings.gestureHome)
                else -> v.state.onHomeIntent(alreadyOnHome)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        graph.model.homeVisible = true
        graph.model.onHomeVisible()
        views?.drawer?.hold(false)
        views?.let { if (it.bound) startWidgetListening(it) }
        checkForUpdate()
    }

    override fun onStop() {
        super.onStop()
        started = false
        graph.model.homeVisible = false
        views?.drawer?.hold(true)
        if (views?.bound == true) graph.model.autoBackupIfDue()   // PLAN 08 T3: daily, when the layout changed
        if (widgetsListening) runCatching { graph.widgetHost.stopListening() }
        widgetsListening = false
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        views?.flow?.onActivityResult(requestCode, resultCode)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        pendingAdded?.let { (title, id) ->
            pendingAdded = null
            dragLayer.postDelayed({ showAutoAdded(title, id) }, Motion.RESUME_NOTICE_DELAY_MS)
        }
        // PLAN M2: remember that OneForm is home (device-protected prefs; also fine before the unlock).
        graph.modelHandler.post { dev.oneform.launcher.boot.DefaultHomeMonitor.check(this, "resume") }
        if (firstResume) {
            firstResume = false
            graph.bootLog.event("home_resume")
        }
    }

    /** API 29 to 32 only: API 33+ uses OnBackInvokedCallback (enableOnBackInvokedCallback), so lint's warning is moot. */
    @android.annotation.SuppressLint("GestureBackNavigation")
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

    /** Phones (narrowest side under 600 dp) keep the natural orientation; larger screens rotate. */
    private fun applyOrientation(config: Configuration) {
        val want = if (config.smallestScreenWidthDp < 600) ActivityInfo.SCREEN_ORIENTATION_NOSENSOR else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (requestedOrientation != want) requestedOrientation = want
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val diff = lastConfig?.diff(newConfig) ?: -1
        lastConfig = Configuration(newConfig)
        // A foldable opened to tablet size (or a display resized) releases the phone's lock; folded, it comes back.
        applyOrientation(newConfig)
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

    private val dateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) = graph.model.refreshDateIcons().let { }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy ${hashCode()}")
        runCatching { unregisterReceiver(dateReceiver) }
        updateScope?.cancel()
        updateScope = null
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
        out.put("results", JSONArray(v.drawer.lastResults))
        out.put("iconRenders", graph.iconLoader.renders.get())
        out.put("iconBytes", graph.iconLoader.memoryBytes)
        out.put("hiddenMode", v.drawer.hiddenMode)
        out.put("drawerBinds", v.drawer.adapter.binds)
        out.put("drawerBindsWithIcon", v.drawer.adapter.bindsWithIcon)
        // Phase 10: badges by package (count), the listener, profiles, the blur.
        out.put("badgeListener", dev.oneform.launcher.notify.BadgeListenerService.isConnected)
        out.put("badgeAccess", dev.oneform.launcher.notify.BadgeListenerService.hasAccess(this))
        out.put("badges", JSONObject().apply {
            for ((app, b) in graph.badges.badges) put("${app.packageName}@${graph.userSerials.serial(app.user)}", b.count)
        })
        out.put("homeBadges", JSONObject().apply {
            forEachIcon(v) { icon -> if (icon.badge > 0) put((icon.item as? FolderItem)?.title?.let { "folder:$it" } ?: icon.key?.packageName ?: "?", icon.badge) }
        })
        out.put("suspended", JSONArray(suspendedKeys.map { it.packageName }))
        out.put("folderOpen", v.folder.isOpen)
        out.put("folderVisible", v.folder.visibility == View.VISIBLE)
        out.put("homeAlpha", v.home.alpha.toDouble())
        out.put("profiles", JSONArray(v.drawer.profileSummary()))
        v.home.metrics?.let { m ->
            out.put("geom", JSONObject().apply {
                put("wsLeft", m.workspaceLeft.toDouble()); put("wsTop", m.workspaceTop.toDouble())
                put("cellW", m.cellWidth.toDouble()); put("cellH", m.cellHeight.toDouble())
                put("dockTop", m.dockTop.toDouble()); put("dockBottom", m.dockBottom.toDouble())
                put("barH", v.bar.barHeight); put("insetTop", m.insets.top)
            })
        }
        // PLAN 12 T4: the stored layout is consistent (no overlaps on a page or in the dock, every item's folder exists,
        // folder ranks dense, everything inside the grid).
        out.put("layoutProblems", JSONArray(layoutProblems(graph.model.debugItems(), v.settings)))
        if (withItems) {
            val arr = JSONArray()
            for (item in graph.model.debugItems()) {
                arr.put(JSONObject().apply {
                    put("id", item.id); put("c", item.container); put("p", item.page)
                    put("x", item.x); put("y", item.y); put("w", item.w); put("h", item.h)
                    put("k", when (item) { is AppItem -> "AppItem"; is ShortcutItem -> "ShortcutItem"; is FolderItem -> "FolderItem"; is WidgetItem -> "WidgetItem"; else -> "Other" })
                    when (item) {
                        is AppItem -> { put("t", item.title); put("pkg", item.key.packageName) }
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

    private fun layoutProblems(items: List<ItemInfo>, s: Settings): List<String> {
        val out = ArrayList<String>()
        val folders = items.filterIsInstance<FolderItem>().map { it.id.toInt() }.toSet()
        for (it in items) if (it.inFolder && it.container !in folders) out += "item ${it.id} in missing folder ${it.container}"
        for ((fid, kids) in items.filter { it.inFolder }.groupBy { it.container }) {
            val ranks = kids.map { it.rank }.sorted()
            if (ranks != ranks.indices.toList()) out += "folder $fid ranks $ranks"
        }
        val cols = s.cols * 2
        val rows = s.rows * 2
        for ((page, list) in items.filter { it.container == ItemInfo.CONTAINER_WORKSPACE }.groupBy { it.page }) {
            for (a in list) if (a.x < 0 || a.y < 0 || a.x + a.w > cols || a.y + a.h > rows) out += "item ${a.id} outside the grid on page $page"
            for (i in list.indices) for (j in i + 1 until list.size) {
                val a = list[i]; val b = list[j]
                if (a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h) out += "items ${a.id} and ${b.id} overlap on page $page"
            }
        }
        val dock = items.filter { it.container == ItemInfo.CONTAINER_DOCK }
        if (dock.map { it.x }.toSet().size != dock.size) out += "dock positions repeat"
        return out
    }

    /**
     * Memory pressure (PLAN 12 T3): when the system lists home among background processes, the icon cache keeps only
     * what views on screen hold (they keep their own bitmaps, so the next return home is still complete). Not at
     * UI_HIDDEN, which fires on every app launch and would make every drawer open decode again.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) graph.iconLoader.trim()
    }

    fun debugCommand(cmd: String, intent: Intent): Boolean {
        val v = views ?: return false
        when (cmd) {
            "open_drawer" -> v.state.openDrawer()
            "close" -> v.state.closeDrawer()
            "page" -> v.workspace.snapToPage(intent.getIntExtra("page", 0), animate = true)
            "seed" -> graph.model.debugSeed(intent.getIntExtra("pages", 3))
            "set_grid" -> graph.model.setGrid(intent.getIntExtra("cols", 5), intent.getIntExtra("rows", 6))
            "set" -> {
                val key = intent.getStringExtra("key") ?: return false
                val value = intent.getStringExtra("value") ?: return false
                when (key) {
                    "debug.forceOplus" -> graph.modelHandler.post { graph.dpPrefs.forceOplus = value == "1" || value == "true" }
                    "debug.homeHint" -> graph.modelHandler.post { graph.dpPrefs.homeHint = value.toInt() }
                    "debug.watchdog" -> graph.modelHandler.post { graph.dpPrefs.watchdog = value == "1" || value == "true" }
                    else -> graph.model.setValue(key, value)
                }
            }
            "measure_frames" -> measureFrames(intent.getLongExtra("ms", 10_000))
            "export" -> {
                val path = intent.getStringExtra("path")
                val t0 = android.os.SystemClock.elapsedRealtime()
                graph.model.exportBackup { b ->
                    val t1 = android.os.SystemClock.elapsedRealtime()
                    graph.backupExecutor.execute {
                        val file = java.io.File(path ?: java.io.File(cacheDir, "export.oneform").path)
                        val r = runCatching { file.outputStream().use { dev.oneform.launcher.backup.BackupStore(this).write(b, it) } }
                        Log.i(TAG, "export ${file.path}: ${r.exceptionOrNull() ?: "ok"} items=${b.items.size} snapshot=${t1 - t0} ms total=${android.os.SystemClock.elapsedRealtime() - t0} ms")
                    }
                }
            }
            "import" -> {
                val path = intent.getStringExtra("path")
                val t0 = android.os.SystemClock.elapsedRealtime()
                graph.backupExecutor.execute {
                    val file = java.io.File(path ?: java.io.File(cacheDir, "export.oneform").path)
                    // Another launcher's backup goes through the same reader as Settings (ForeignBackup).
                    val files = runCatching { file.inputStream().use { dev.oneform.launcher.backup.BackupStore(this).unzip(it) } }.getOrNull()
                    if (files != null && files.isNotEmpty() && dev.oneform.launcher.core.backup.BackupSchema.MANIFEST !in files) {
                        val layout = dev.oneform.launcher.backup.ForeignBackup.read(this, files)
                        if (layout == null) { Log.i(TAG, "import ${file.path}: not a known launcher backup"); return@execute }
                        graph.model.exportBackup { current ->
                            graph.backupExecutor.execute {
                                val b = dev.oneform.launcher.backup.ForeignBackup.toBackup(this, layout, current)
                                Log.i(TAG, "import ${file.path}: ${layout.source}, ${b.items.size} items, ${b.manifest.cols}x${b.manifest.rows}, dock ${b.manifest.dock}, pages ${b.pages}, device ${b.manifest.device.print().trim().replace("\n", " ")}")
                                graph.model.importBackup(b) { plan, token, err ->
                                    lastImportToken = token
                                    Log.i(TAG, "import ${file.path}: ${err ?: plan?.summary()} | ${plan?.details()?.replace('\n', ' ')} token=$token total=${android.os.SystemClock.elapsedRealtime() - t0} ms")
                                }
                            }
                        }
                        return@execute
                    }
                    val b = runCatching { dev.oneform.launcher.backup.BackupStore(this).read(file) }
                    b.exceptionOrNull()?.let { Log.i(TAG, "import ${file.path}: ${dev.oneform.launcher.backup.BackupStore.message(it)} (${it.message})"); return@execute }
                    graph.model.importBackup(b.getOrThrow()) { plan, token, err ->
                        lastImportToken = token
                        Log.i(TAG, "import ${file.path}: ${err ?: plan?.summary()} token=$token total=${android.os.SystemClock.elapsedRealtime() - t0} ms")
                    }
                }
            }
            "undo_import" -> graph.model.undoImport(lastImportToken)
            // Debug builds hold SET_WALLPAPER (src/debug): a solid wallpaper to move the dynamic palette, then back.
            "wallpaper" -> graph.backupExecutor.execute {
                val c = intent.getIntExtra("color", android.graphics.Color.RED)
                val b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
                runCatching { android.app.WallpaperManager.getInstance(this).setBitmap(b) }.onFailure { Log.w(TAG, "wallpaper", it) }
            }
            "wallpaper_clear" -> graph.backupExecutor.execute {
                runCatching { android.app.WallpaperManager.getInstance(this).clear() }.onFailure { Log.w(TAG, "wallpaper", it) }
            }
            "reset_layout" -> graph.model.resetLayout { lastImportToken = it }
            "place" -> graph.model.debugPlace(
                intent.getStringExtra("pkg") ?: return false, intent.getIntExtra("page", 0),
                intent.getIntExtra("x", 0), intent.getIntExtra("y", 0),
            )
            "clear_layout" -> graph.model.debugClearLayout()
            "backup_due" -> graph.model.debugBackupDue()
            "hide" -> graph.model.debugHide(intent.getStringExtra("pkg") ?: return false, intent.getBooleanExtra("hidden", true))
            "make_folder" -> graph.model.debugFolder(
                intent.getIntExtra("n", 20), intent.getStringExtra("pkgs")?.split(',')?.map { it.trim() }.orEmpty(),
                intent.getIntExtra("page", 0), intent.getStringExtra("title") ?: "Many",
            )
            "search" -> {
                v.state.openDrawer(animate = false)
                v.drawer.focusSearch(showKeyboard = false, text = intent.getStringExtra("q") ?: "")
            }
            "add_widget" -> {
                val cls = intent.getStringExtra("provider") ?: return false
                val info = android.appwidget.AppWidgetManager.getInstance(this).getInstalledProvidersForProfile(android.os.Process.myUserHandle())
                    .firstOrNull { it.provider.flattenToShortString() == cls || it.provider.className.endsWith(cls) } ?: return false
                val sp = v.home.metrics?.let { WidgetSizes.spans(info, it) } ?: return false
                v.flow.start(info, null, null, sp.w, sp.h)
            }
            "resize_widget" -> {
                val w = v.layout?.items?.filterIsInstance<WidgetItem>()?.firstOrNull() ?: return false
                openResize(v, w)
            }
            "open_folder" -> {
                val f = v.layout?.items?.filterIsInstance<FolderItem>()?.firstOrNull { it.title == intent.getStringExtra("title") } ?: return false
                findViewForItem(v, f.id)?.let { onItemClick(it) }
            }
            "a11y_move" -> {
                val id = intent.getLongExtra("id", -1)
                val item = v.layout?.items?.firstOrNull { it.id == id } ?: return false
                v.access.start(item, v.layout?.items ?: emptyList(), v.settings.dockCount)
            }
            // DESIGN 10 checks: an item's TalkBack actions, and performing one by its label (as TalkBack does).
            "a11y_action" -> {
                val target = DragHost(v).findView(intent.getLongExtra("id", -1)) ?: return false
                val node = target.createAccessibilityNodeInfo()
                val actions = node.actionList.filter { it.label != null }
                Log.i(TAG, "a11yActions " + actions.joinToString("|") { it.label.toString() })
                intent.getStringExtra("label")?.let { label ->
                    actions.firstOrNull { it.label.toString() == label }?.let { target.performAccessibilityAction(it.id, null) }
                }
            }
            "a11y_targets" -> Log.i(TAG, "a11yTargets " + buildList {
                fun walk(g: android.view.ViewGroup) {
                    for (i in 0 until g.childCount) {
                        val c = g.getChildAt(i)
                        if (c.isFocusable && c.contentDescription != null && c !is IconView) add(c.contentDescription.toString())
                        if (c is android.view.ViewGroup) walk(c)
                    }
                }
                walk(dragLayer)
            }.joinToString("|"))
            "edit" -> if (v.edit.active) v.edit.exit() else v.edit.enter()
            "tab" -> v.drawer.showTab(intent.getStringExtra("tab") == "work")
            // Badge tests (PLAN 10 acceptance 1): notifications from OneForm itself, whose launcher entry can be on home.
            "notify" -> {
                val nm = getSystemService(android.app.NotificationManager::class.java)
                nm.createNotificationChannel(android.app.NotificationChannel("debug_test", "Badge tests", android.app.NotificationManager.IMPORTANCE_DEFAULT))
                val id = intent.getIntExtra("id", 1)
                if (intent.getBooleanExtra("cancel", false)) nm.cancel(id)
                else nm.notify(id, android.app.Notification.Builder(this, "debug_test")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(intent.getStringExtra("title") ?: "Test $id")
                    .setContentText(intent.getStringExtra("text") ?: "Badge test")
                    .setNumber(intent.getIntExtra("count", 0))
                    .setOngoing(intent.getBooleanExtra("ongoing", false))
                    .setAutoCancel(true)
                    .setContentIntent(android.app.PendingIntent.getActivity(this, id,
                        Intent(this, dev.oneform.launcher.settings.SettingsActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
                    .build())
            }
            "fail_statusbar" -> dev.oneform.launcher.gestures.SystemActions.debugFail = intent.getBooleanExtra("on", true)
            "trim" -> onTrimMemory(intent.getIntExtra("level", android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
            "perform" -> perform(v, intent.getStringExtra("action") ?: return false)
            "popup" -> {
                val pkg = intent.getStringExtra("pkg") ?: return false
                val id = v.layout?.items?.firstOrNull { (it as? AppItem)?.key?.packageName == pkg }?.id ?: return false
                (findViewForItem(v, id))?.let { showPopup(v, it, it.item, null) }
            }
            else -> return false
        }
        return true
    }

    private companion object {
        const val TAG = "OFHome"
        const val FIRST_BIND_TIMEOUT_MS = 600L
        const val UPDATE_CHECK_MS = 6 * 60 * 60 * 1000L
    }
}
