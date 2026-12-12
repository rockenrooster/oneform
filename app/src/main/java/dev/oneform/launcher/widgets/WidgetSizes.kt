package dev.oneform.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import dev.oneform.launcher.core.grid.WidgetSpans
import dev.oneform.launcher.home.HomeMetrics
import kotlin.math.roundToInt

/** Reads `AppWidgetProviderInfo` for [WidgetSpans] and tells providers their size (PLAN 6.7, R5). */
object WidgetSizes {
    const val PADDING_DP = 8f

    fun spans(info: AppWidgetProviderInfo, m: HomeMetrics): WidgetSpans.Spans {
        val d = m.density
        val target31 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return WidgetSpans.compute(
            cols = m.cols, rows = m.rows, cellW = m.cellWidth / d, cellH = m.cellHeight / d, padding = PADDING_DP,
            minWdp = info.minWidth / d, minHdp = info.minHeight / d,
            targetCols = if (target31) info.targetCellWidth else 0, targetRows = if (target31) info.targetCellHeight else 0,
            minResizeWdp = info.minResizeWidth / d, minResizeHdp = info.minResizeHeight / d,
            maxResizeWdp = if (target31) info.maxResizeWidth / d else 0f, maxResizeHdp = if (target31) info.maxResizeHeight / d else 0f,
            resizeH = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
            resizeV = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
        )
    }

    /** Without a laid-out home screen (pin requests): cell sizes estimated from the screen and the grid. */
    fun spansApprox(context: android.content.Context, info: AppWidgetProviderInfo, cols: Int, rows: Int): WidgetSpans.Spans {
        val c = context.resources.configuration
        val d = context.resources.displayMetrics.density
        val cellW = (c.screenWidthDp - 16f) / cols
        val cellH = (c.screenHeightDp - 44f - 188f) / rows
        val target31 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return WidgetSpans.compute(
            cols, rows, cellW, cellH, PADDING_DP, info.minWidth / d, info.minHeight / d,
            if (target31) info.targetCellWidth else 0, if (target31) info.targetCellHeight else 0,
            info.minResizeWidth / d, info.minResizeHeight / d,
            if (target31) info.maxResizeWidth / d else 0f, if (target31) info.maxResizeHeight / d else 0f,
            info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0, info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
        )
    }

    /**
     * The widget's fine-tuned margins ([WidgetInsets], clamped to its area), then its size for the provider. Every
     * placement, resize, grid change and fine-tune step goes through here.
     */
    fun apply(view: AppWidgetHostView, insets: dev.oneform.launcher.core.grid.WidgetInsets, wUnits: Int, hUnits: Int, m: HomeMetrics) {
        val d = m.density
        val i = insets.clamp((wUnits * m.cellWidth / d / 2f).toInt(), (hUnits * m.cellHeight / d / 2f).toInt())
        val px = { dp: Int -> (dp * d).roundToInt() }
        if (view.paddingLeft != px(i.left) || view.paddingTop != px(i.top) || view.paddingRight != px(i.right) || view.paddingBottom != px(i.bottom)) {
            view.setPadding(px(i.left), px(i.top), px(i.right), px(i.bottom))
        }
        update(view, wUnits, hUnits, m)
    }

    /** After placement, resize or grid change: the widget's size in dp (the same for both orientations). */
    fun update(view: AppWidgetHostView, wUnits: Int, hUnits: Int, m: HomeMetrics) {
        val d = m.density
        // The platform subtracts its own default widget padding before telling the provider (phase 05 finding: passing
        // the padded size gave it 16 dp too little each way). So the size passed is the visible content plus that
        // default: with OneForm's default 8 dp margins it is the whole cell area, with fine-tuned margins it follows them.
        val def = runCatching {
            @Suppress("DEPRECATION")
            AppWidgetHostView.getDefaultPaddingForWidget(view.context, view.appWidgetInfo?.provider, null)
        }.getOrNull()
        val defW = def?.let { it.left + it.right } ?: (view.paddingLeft + view.paddingRight)
        val defH = def?.let { it.top + it.bottom } ?: (view.paddingTop + view.paddingBottom)
        val w = (wUnits * m.cellWidth / d / 2f - (view.paddingLeft + view.paddingRight - defW) / d).coerceAtLeast(1f)
        val h = (hUnits * m.cellHeight / d / 2f - (view.paddingTop + view.paddingBottom - defH) / d).coerceAtLeast(1f)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(w, h)))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(null, w.toInt(), h.toInt(), w.toInt(), h.toInt())
            }
        }
    }
}
