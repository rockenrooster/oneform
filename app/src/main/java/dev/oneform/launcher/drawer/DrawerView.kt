package dev.oneform.launcher.drawer

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.oneform.launcher.home.HomeMetrics
import dev.oneform.launcher.home.IconView
import dev.oneform.launcher.home.SearchBarView
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/**
 * Drawer v0 (DESIGN 8, mockup F06): search field at the top, then all apps A to Z in a 5-column grid. The sheet
 * colour is a separate scrim view behind this one, so this view can rise and fade on its own (DESIGN 4). Search,
 * the fast-scroll rail and the frequent row come in phase 06.
 */
class DrawerView(
    context: Context,
    icons: IconLoader,
    onLaunch: (AppEntry, IconView) -> Unit,
    onLongPress: (AppEntry, IconView) -> Unit,
) : FrameLayout(context) {
    val field = SearchBarView(context, SearchBarView.Style.FIELD)
    val adapter = AppsAdapter(icons, onLaunch, onLongPress)
    val list = RecyclerView(context)
    private var insets = SystemInsets.NONE

    init {
        list.layoutManager = GridLayoutManager(context, Dimens.DRAWER_COLUMNS)
        list.adapter = adapter
        list.itemAnimator = null   // results and list changes replace each other without animation
        list.clipToPadding = false
        list.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        list.setHasFixedSize(true)
        adapter.rowHeight = dp(Dimens.DRAWER_ROW_H).roundToInt()
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(field, LayoutParams(LayoutParams.MATCH_PARENT, dp(Dimens.DRAWER_FIELD_H).roundToInt()))
    }

    fun setApps(apps: List<AppEntry>) = adapter.submit(apps)

    fun canScrollUp() = list.canScrollVertically(-1)

    fun scrollToTop() = list.scrollToPosition(0)

    fun applyStyle(metrics: HomeMetrics, palette: Palette) {
        insets = metrics.insets
        field.applyPalette(palette)
        (list.layoutManager as GridLayoutManager).spanCount = metrics.drawerColumns
        adapter.styler = { view ->
            view.applyStyle(
                iconPx = metrics.drawerIconPx,
                labelTextPx = metrics.labelTextPx,
                labelLinePx = metrics.labelLinePx,
                labelGapPx = metrics.labelGapPx,
                showLabel = true,
                palette = palette,
                darkText = false,
            )
        }
        for (i in 0 until list.childCount) (list.getChildAt(i) as? IconView)?.let { adapter.styler?.invoke(it) }
        applyInsets()
    }

    private fun applyInsets() {
        val fieldTop = insets.top + dp(Dimens.WORKSPACE_TOP_GAP)
        val fieldParams = field.layoutParams as LayoutParams
        val side = dp(Dimens.DRAWER_FIELD_SIDE).roundToInt()
        fieldParams.setMargins(insets.left + side, fieldTop.roundToInt(), insets.right + side, 0)
        val gridTop = fieldTop + dp(Dimens.DRAWER_FIELD_H) + dp(Dimens.DRAWER_GRID_GAP)
        list.setPadding(
            insets.left + dp(Dimens.DRAWER_SIDE).roundToInt(),
            gridTop.roundToInt(),
            insets.right + dp(Dimens.DRAWER_RAIL + Dimens.DRAWER_SIDE).roundToInt(),
            insets.bottom + dp(Dimens.DRAWER_SIDE).roundToInt(),
        )
        field.layoutParams = fieldParams
    }
}
