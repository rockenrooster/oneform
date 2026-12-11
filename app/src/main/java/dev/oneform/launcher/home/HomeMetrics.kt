package dev.oneform.launcher.home

import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where everything on the home screen goes, in px (DESIGN 2.3). Bottom to top: navigation inset + 8, search pill 48
 * (optional), 8, dock 76, page indicator 24; the workspace fills the rest below the status bar + 8.
 */
class HomeMetrics(
    val width: Int,
    val height: Int,
    val density: Float,
    fontScale: Float,
    val insets: SystemInsets,
    val cols: Int,
    val rows: Int,
    val dockCount: Int,
    iconScale: Float = 1f,
    labelSizeSp: Float = TypeScale.LABEL_ICON,
    val showSearchPill: Boolean = true,
    val dockLabels: Boolean = false,
    drawerIconScale: Float = 1f,
    drawerColumnsSetting: Int = 0,
    /** Spacing (Settings > Home screen): side padding (DESIGN 2.3: 8) and extra space above and below the grid. */
    sideMarginDp: Float = Dimens.WORKSPACE_SIDE,
    verticalMarginDp: Float = 0f,
    /** Icon label lines on home: 1 or 2 (the second only when a label needs it). */
    val labelLines: Int = 1,
) {
    private fun dp(v: Float) = v * density

    val workspaceLeft = insets.left + dp(sideMarginDp)
    val workspaceRight = width - insets.right - dp(sideMarginDp)

    val pillBottom = height - insets.bottom - dp(Dimens.BOTTOM_GAP)
    val pillTop = pillBottom - dp(Dimens.SEARCH_PILL_H)
    val pillLeft = insets.left + dp(Dimens.SEARCH_PILL_SIDE)
    val pillRight = width - insets.right - dp(Dimens.SEARCH_PILL_SIDE)
    val dockBottom = if (showSearchPill) pillTop - dp(Dimens.BOTTOM_GAP) else pillBottom
    val dockTop = dockBottom - dp(Dimens.DOCK_H)
    val indicatorBottom = dockTop
    val indicatorTop = indicatorBottom - dp(Dimens.INDICATOR_H)
    val workspaceTop = insets.top + dp(Dimens.WORKSPACE_TOP_GAP) + dp(verticalMarginDp)
    val workspaceBottom = indicatorTop - dp(verticalMarginDp)

    val cellWidth = (workspaceRight - workspaceLeft) / cols
    val cellHeight = (workspaceBottom - workspaceTop) / rows

    /** Icon labels follow the font scale up to 130% (DESIGN 10). */
    val labelTextPx = labelSizeSp * density * min(fontScale, TypeScale.LABEL_MAX_FONT_SCALE)
    val labelLinePx = max(dp(Dimens.LABEL_LINE), labelTextPx * 4f / 3f).roundToInt()
    val labelGapPx = dp(Dimens.ICON_LABEL_GAP).roundToInt()

    /** Icon edge in px: 54 dp at 100%, shrunk to fit small cells (landscape). */
    val iconPx: Int
    val showLabels: Boolean

    init {
        val wanted = dp(Dimens.ICON) * iconScale
        val labelSpace = labelGapPx + labelLinePx * labelLines.coerceIn(1, 2)
        val fitWithLabel = min(cellHeight - labelSpace - dp(4f), cellWidth - dp(8f))
        if (fitWithLabel >= min(wanted, dp(36f))) {
            iconPx = min(wanted, fitWithLabel).roundToInt()
            showLabels = true
        } else {
            iconPx = min(wanted, min(cellHeight, cellWidth) - dp(6f)).coerceAtLeast(dp(20f)).roundToInt()
            showLabels = false
        }
    }

    val dockIconPx: Int = min(iconPx.toFloat(), dp(Dimens.DOCK_H) - dp(12f)).roundToInt()

    /** The drawer has its own rows (92 dp), so its icons keep the full size whatever the workspace cells allow. */
    val drawerIconPx: Int = (dp(Dimens.ICON) * drawerIconScale).coerceAtMost(dp(Dimens.DRAWER_ROW_H) - dp(30f)).roundToInt()

    /** DESIGN 2.3: 5 columns, 7 on widths of 600 dp and more. */
    val drawerColumns: Int = when {
        drawerColumnsSetting > 0 -> drawerColumnsSetting
        // Wide screens (tablets, unfolded foldables, landscape): about one column per 110 dp, 6 to 10.
        width / density >= 600f -> (width / density / 110f).toInt().coerceIn(6, 10)
        else -> Dimens.DRAWER_COLUMNS
    }
}
