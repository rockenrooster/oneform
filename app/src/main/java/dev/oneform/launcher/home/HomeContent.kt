package dev.oneform.launcher.home

import android.content.Context
import android.view.View
import android.view.ViewGroup
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.data.Settings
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
    var config = Settings()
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

    /**
     * During a drag the drop-target panel covers the top of the first row, so the workspace scales about its bottom
     * centre until its top clears the panel by 8 dp (as Launcher3's spring-loaded state; DESIGN 6, added in phase 03).
     */
    fun setDragShrink(on: Boolean, panelBottom: Int) {
        val m = metrics ?: return
        val h = m.workspaceBottom - m.workspaceTop
        val overlap = panelBottom + 8f * m.density - m.workspaceTop
        val scale = if (on && overlap > 0f && h > 0f) (1f - overlap / h).coerceIn(0.7f, 1f) else 1f
        workspace.pivotX = workspace.width / 2f
        workspace.pivotY = workspace.height.toFloat()
        workspace.animate().scaleX(scale).scaleY(scale)
            .setDuration(dev.oneform.launcher.ui.Motion.TARGET_BAR_MS)
            .setInterpolator(if (on) dev.oneform.launcher.ui.Motion.EASE_OUT else dev.oneform.launcher.ui.Motion.EASE_IN)
            .start()
    }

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
        indicator.visibility = if (config.pageIndicator) View.VISIBLE else View.INVISIBLE
        indicator.setDarkText(darkText)
        // Only a dock pill needs this container to draw; otherwise it stays a plain group (efficiency review).
        setWillNotDraw(config.dockBackground != "pill")
        invalidate()   // the dock background
    }

    /** Settings previews (Folders page): [v] styled as a home icon with the current metrics and folder style. */
    fun styleForPreview(v: IconView) { metrics?.let { styleIcon(v, it, inDock = false) } }

    private fun styleIcon(v: View, m: HomeMetrics, inDock: Boolean) {
        if (v !is IconView) return
        v.applyStyle(
            iconPx = if (inDock) m.dockIconPx else m.iconPx,
            labelTextPx = m.labelTextPx,
            labelLinePx = m.labelLinePx,
            labelGapPx = m.labelGapPx,
            showLabel = m.showLabels && if (inDock) config.dockLabels else config.showLabels,
            palette = palette,
            darkText = darkText,
            labelLines = if (inDock) 1 else m.labelLines,
        )
        v.labelBacking = labelBacking
        v.folderStyle(config.folderPreview == "stack", config.folderBackground != "none")
    }

    private val dockPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val dockRect = android.graphics.RectF()

    /** Dock background (DESIGN 2.3 option): a pill at `surface` 24% behind the dock row. */
    override fun onDraw(canvas: android.graphics.Canvas) {
        val m = metrics ?: return
        if (config.dockBackground != "pill" || m.dockCount == 0) return
        val inset = 4f * m.density
        dockRect.set(m.workspaceLeft, m.dockTop + inset, m.workspaceRight, m.dockBottom - inset)
        dockPaint.color = Palette.withAlpha(palette.surface, 0.24f)
        val r = dockRect.height() / 2f
        canvas.drawRoundRect(dockRect, r, r, dockPaint)
    }

    /** The label backing in use (DESIGN 2.6): the setting, or the pill when the system's high-contrast text is on. */
    private val labelBacking: String
        get() = if (config.labelBacking == "shadow" && highContrastText) "pill" else config.labelBacking

    private val highContrastText: Boolean by lazy {
        runCatching { android.provider.Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }
            .getOrDefault(false)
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
                drawerIconScale = c.drawerIconScale, drawerColumnsSetting = c.drawerColumns,
                sideMarginDp = c.sideMarginDp, verticalMarginDp = c.verticalMarginDp, labelLines = c.labelLines,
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
