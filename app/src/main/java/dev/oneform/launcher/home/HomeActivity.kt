package dev.oneform.launcher.home

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.LauncherApps
import android.content.res.Configuration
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
    }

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
        val drawer = DrawerView(this, graph.iconLoader) { entry, view -> launch(entry.key, view) }

        val match = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dragLayer.addView(home, match)
        dragLayer.addView(scrim, FrameLayout.LayoutParams(match))
        dragLayer.addView(drawer, FrameLayout.LayoutParams(match))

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
        views = v

        dragLayer.touchHandler = state
        dragLayer.onInsetsChanged = { home.requestLayout() }
        workspace.onPagePosition = { indicator.position = it }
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
    }

    override fun bindLayout(layout: HomeLayout, complete: Boolean) {
        val v = views ?: return
        val s = v.settings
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
            if (item !is AppItem) continue
            val parent: CellLayout = if (item.inDock) v.dock else pages.getOrNull(item.page) ?: continue
            val view = existing.remove(item.id) ?: IconView(this, onWallpaper = true).also { icon ->
                icon.setOnClickListener { (icon.item as? AppItem)?.let { launch(it.key, icon) } }
            }
            if (view.item != item) {
                view.item = item
                view.bind(item.key, item.title, graph.iconLoader.peek(item.key))
            }
            val lp = CellLayout.LayoutParams(item.x, if (item.inDock) 0 else item.y, item.w, if (item.inDock) 2 else item.h)
            if (view.parent !== parent) {
                (view.parent as? ViewGroup)?.removeView(view)
                parent.addView(view, lp)
            } else {
                view.layoutParams = lp
            }
        }
        for (stale in existing.values) (stale.parent as? ViewGroup)?.removeView(stale)

        if (pages != v.workspace.pages) {
            val page = if (keepPage >= 0) keepPage else if (firstBind) s.defaultPage else v.workspace.currentPage
            v.workspace.setPages(pages, page)
        }
        v.indicator.pageCount = layout.pageCount
        v.indicator.position = v.workspace.currentPage.toFloat()
        v.home.restyle()
        v.home.requestLayout()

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
                val key = icon.key ?: continue
                graph.iconLoader.peek(key)?.let { icon.setIcon(it) }
            }
        }
        v.workspace.pages.forEach(::refresh)
        refresh(v.dock)
        v.drawer.adapter.refreshIcons()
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
            views?.state?.onHomeIntent(alreadyOnHome)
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
        views?.state?.handleBack()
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
        if (withItems) {
            val arr = JSONArray()
            for (item in graph.model.debugItems()) {
                arr.put(JSONObject().apply {
                    put("id", item.id); put("c", item.container); put("p", item.page)
                    put("x", item.x); put("y", item.y); put("w", item.w); put("h", item.h)
                    if (item is AppItem) put("t", item.title)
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
            else -> return false
        }
        return true
    }

    private companion object {
        const val TAG = "OFHome"
        const val FIRST_BIND_TIMEOUT_MS = 600L
    }
}
