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
import android.widget.FrameLayout
import android.widget.Toast
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.R
import dev.oneform.launcher.drawer.DrawerView
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.ComponentKey
import dev.oneform.launcher.model.HomeLayout
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.model.LauncherModel
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp
import org.json.JSONObject
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * The home screen. Direct-boot aware (PLAN 5.3 M1): before the first unlock it shows only an empty [DragLayer] over
 * the wallpaper; the rest is built in the same activity when [dev.oneform.launcher.UnlockGate] opens.
 *
 * Returning home does no work (M3): nothing is allocated or loaded in onStart/onResume, and there is no entrance
 * animation of ours.
 */
class HomeActivity : Activity(), LauncherModel.Callbacks {
    private val graph get() = (application as OneFormApp).graph

    private lateinit var dragLayer: DragLayer
    private var views: Views? = null
    private var lastConfig: Configuration? = null
    private var firstResume = true
    private var fullyDrawnReported = false
    private var keepPage = 0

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
        var layout: HomeLayout? = null
        var appCount = 0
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
        val router = dragLayer.router
        val workspace = Workspace(this, router)
        val indicator = PageIndicator(this)
        val dock = CellLayout(this, 5, 1)
        val pill = SearchBarView(this, SearchBarView.Style.PILL)
        val home = HomeContent(this, workspace, indicator, dock, pill) { dragLayer.insets }
        home.addView(workspace)
        home.addView(indicator)
        home.addView(dock)
        home.addView(pill)
        home.palette = palette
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
        views = v

        dragLayer.touchHandler = state
        dragLayer.onInsetsChanged = { home.requestLayout() }
        workspace.onPagePosition = { indicator.position = it }
        home.onMetricsChanged = { m -> drawer.applyStyle(m, palette) }
        pill.setOnClickListener { state.openDrawer() }

        graph.iconLoader.sizePx = dp(Dimens.ICON * home.config.iconScale).roundToInt()
        graph.model.grid = LauncherModel.Grid(home.config.cols, home.config.rows, home.config.dockCount)
        hints.start()
        updateSystemBars(v, 0f)
        graph.model.start(this)
    }

    private fun teardown() {
        val v = views ?: return
        Log.d(TAG, "teardown ${hashCode()}")
        keepPage = v.workspace.currentPage
        v.hints.stop()
        graph.model.stop(this)
        dragLayer.touchHandler = null
        dragLayer.removeAllViews()
        views = null
    }

    // ---- model callbacks ---------------------------------------------------------------------------------------

    override fun bindHome(layout: HomeLayout) {
        Log.d(TAG, "bindHome ${hashCode()} views=${views != null} items=${layout.items.size}")
        val v = views ?: return
        v.layout = layout
        val cfg = v.home.config
        val pages = List(layout.pageCount) { CellLayout(this, cfg.cols, cfg.rows) }
        v.dock.removeAllViews()
        for (item in layout.items) {
            if (item !is AppItem) continue
            val icon = IconView(this, onWallpaper = true)
            icon.item = item
            icon.bind(item.key, item.title, graph.iconLoader.peek(item.key))
            icon.setOnClickListener { launch(item.key, icon) }
            when (item.container) {
                ItemInfo.CONTAINER_DOCK -> v.dock.addItem(icon, item.x, 0, item.w, 2)
                ItemInfo.CONTAINER_WORKSPACE -> pages.getOrNull(item.page)?.addItem(icon, item.x, item.y, item.w, item.h)
            }
        }
        v.workspace.setPages(pages, keepPage)
        v.indicator.pageCount = layout.pageCount
        v.indicator.position = v.workspace.currentPage.toFloat()
        v.home.restyle()

        if (!fullyDrawnReported) {
            fullyDrawnReported = true
            dragLayer.viewTreeObserver.registerFrameCommitCallback { reportFullyDrawn() }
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
            // Rebuild the views in place; the activity itself is never recreated for these.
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

    private companion object {
        const val TAG = "OFHome"
    }

    // ---- debug hooks (scripts\device.ps1) ----------------------------------------------------------------------

    fun debugDump(out: JSONObject) {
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
        out.put("darkText", v.hints.darkText)
    }

    fun debugCommand(cmd: String): Boolean {
        val v = views ?: return false
        when (cmd) {
            "open_drawer" -> v.state.openDrawer()
            "close" -> v.state.closeDrawer()
            else -> return false
        }
        return true
    }
}
