package dev.oneform.launcher.home

import android.content.Context
import android.view.View
import android.view.ViewGroup
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import kotlin.math.roundToInt

/**
 * The home screen below the drawer: workspace, page indicator, dock and search pill, placed from [HomeMetrics]
 * (DESIGN 2.3). Metrics are recomputed in [onMeasure] whenever the size, insets or [config] change, and every icon is
 * restyled from them. This whole view scales and fades while the drawer opens.
 */
class HomeContent(
    context: Context,
    val workspace: Workspace,
    val indicator: PageIndicator,
    val dock: CellLayout,
    val pill: SearchBarView,
    private val insets: () -> SystemInsets,
) : ViewGroup(context) {
    data class Config(
        val cols: Int = 5,
        val rows: Int = 6,
        val dockCount: Int = 5,
        val iconScale: Float = 1f,
        val labelSizeSp: Float = TypeScale.LABEL_ICON,
        val showSearchPill: Boolean = true,
    )

    var config = Config()
        set(value) {
            field = value
            metrics = null
            requestLayout()
        }
    var palette: Palette = Palette.harbor(false)
    var darkText = false

    var metrics: HomeMetrics? = null
        private set
    var onMetricsChanged: ((HomeMetrics) -> Unit)? = null

    override fun shouldDelayChildPressedState() = false

    /** Re-applies the current metrics, palette and label colour to every icon (after a bind or a colour change). */
    fun restyle() {
        metrics?.let { apply(it) }
        indicator.setDarkText(darkText)
    }

    private fun apply(m: HomeMetrics) {
        val w = m.width
        for (page in workspace.pages) {
            page.setPadding(m.workspaceLeft.roundToInt(), 0, (w - m.workspaceRight).roundToInt(), 0)
            for (i in 0 until page.childCount) styleIcon(page.getChildAt(i), m, inDock = false)
        }
        dock.setGrid(m.dockCount, 1)
        for (i in 0 until dock.childCount) styleIcon(dock.getChildAt(i), m, inDock = true)
        pill.visibility = if (m.showSearchPill) View.VISIBLE else View.GONE
        indicator.setDarkText(darkText)
    }

    private fun styleIcon(v: View, m: HomeMetrics, inDock: Boolean) {
        if (v !is IconView) return
        v.applyStyle(
            iconPx = if (inDock) m.dockIconPx else m.iconPx,
            labelTextPx = m.labelTextPx,
            labelLinePx = m.labelLinePx,
            labelGapPx = m.labelGapPx,
            showLabel = if (inDock) m.dockLabels && m.showLabels else m.showLabels,
            palette = palette,
            darkText = darkText,
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val ins = insets()
        val current = metrics
        val m = if (current != null && current.width == w && current.height == h && current.insets == ins) {
            current
        } else {
            val c = config
            HomeMetrics(
                width = w, height = h, density = resources.displayMetrics.density,
                fontScale = resources.configuration.fontScale, insets = ins,
                cols = c.cols, rows = c.rows, dockCount = c.dockCount, iconScale = c.iconScale,
                labelSizeSp = c.labelSizeSp, showSearchPill = c.showSearchPill,
            ).also {
                metrics = it
                apply(it)
                onMetricsChanged?.invoke(it)
            }
        }
        fun exact(px: Float) = MeasureSpec.makeMeasureSpec(px.roundToInt().coerceAtLeast(0), MeasureSpec.EXACTLY)
        workspace.measure(exact(w.toFloat()), exact(m.workspaceBottom - m.workspaceTop))
        indicator.measure(exact(w.toFloat()), exact(m.indicatorBottom - m.indicatorTop))
        dock.measure(exact(m.workspaceRight - m.workspaceLeft), exact(m.dockBottom - m.dockTop))
        pill.measure(exact(m.pillRight - m.pillLeft), exact(m.pillBottom - m.pillTop))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val m = metrics ?: return
        val w = r - l
        workspace.layout(0, m.workspaceTop.roundToInt(), w, m.workspaceBottom.roundToInt())
        indicator.layout(0, m.indicatorTop.roundToInt(), w, m.indicatorBottom.roundToInt())
        dock.layout(
            m.workspaceLeft.roundToInt(), m.dockTop.roundToInt(),
            m.workspaceRight.roundToInt(), m.dockBottom.roundToInt(),
        )
        pill.layout(m.pillLeft.roundToInt(), m.pillTop.roundToInt(), m.pillRight.roundToInt(), m.pillBottom.roundToInt())
    }
}
