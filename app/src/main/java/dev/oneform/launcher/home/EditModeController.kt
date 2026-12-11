package dev.oneform.launcher.home

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import dev.oneform.launcher.R
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.GlyphDrawable.Glyph
import dev.oneform.launcher.ui.Haptics
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/**
 * Edit mode (DESIGN 6, mockup F03): pages at 0.88 about the top centre with neighbours peeking, page outlines and
 * grid dots, a chip row for the current page (home page, delete), a final "+" page, and a tray (Widgets, Wallpaper,
 * Grid, Settings). The grid panel replaces the tray and changes the real home screen live; Done applies with Undo,
 * Cancel restores. In 260 ms `ease-out`, out 200 ms `ease-in`.
 */
class EditModeController(
    private val context: Context,
    private val dragLayer: DragLayer,
    private val home: HomeContent,
    private val host: Host,
) {
    interface Host {
        val settings: Settings
        val pageCount: Int
        fun isPageEmpty(page: Int): Boolean
        fun setDefaultPage(page: Int)
        fun deletePage(page: Int)
        fun openWallpaper()
        fun openWidgets()
        fun openSettings()
        /** Shows the layout as it would be with these values; returns how many items would move. */
        fun previewGrid(cols: Int, rows: Int, iconScale: Float, subgrid: Boolean): Int
        fun commitGrid(cols: Int, rows: Int, iconScale: Float, subgrid: Boolean)
        fun cancelGrid()
        fun addEmptyPage(): Int
        fun removeTrailingEmptyPages()
        fun onEditModeChanged(active: Boolean)
        fun removeItem(item: dev.oneform.launcher.model.ItemInfo)
    }

    var active = false
        private set
    var progress = 0f
        private set
    private var palette = Palette.harbor(false)
    private var insets = SystemInsets.NONE
    private var anim: ValueAnimator? = null

    private val tray = LinearLayout(context)
    private val gridPanel = LinearLayout(context)
    private val chips = LinearLayout(context)
    private val selection = TextView(context)
    private var selected: IconView? = null
    private var gridOpen = false
    /** The committed settings when the grid panel opened (host.settings shows the preview while it is open). */
    private var gridOriginal = Settings()

    // Grid panel state (uncommitted while the panel is open).
    private var cols = 5
    private var rows = 6
    private var iconScale = 1f
    private var subgrid = false
    private lateinit var colsValue: TextView
    private lateinit var rowsValue: TextView
    private lateinit var sizeValue: TextView
    private lateinit var movesLine: TextView
    private lateinit var sizeBar: SeekBar
    private lateinit var subgridSwitch: Switch

    private fun dp(v: Float) = context.dp(v)
    private fun dpi(v: Float) = context.dp(v).roundToInt()

    private var built = false

    /** Stores the palette; the tray, grid panel and chip are built on the first [enter] (cold start: phase 05). */
    fun applyPalette(p: Palette) {
        palette = p
        built = false
    }

    private fun ensureBuilt() {
        if (built) return
        built = true
        buildTray()
        buildGridPanel()
        buildSelectionChip()
    }

    fun applyInsets(i: SystemInsets) {
        insets = i
        if (active) layoutOverlays()
    }

    // ---- enter / exit ------------------------------------------------------------------------------------------

    /** Called once per entry (HomeActivity dismisses the first-run hint). */
    var onEnter: (() -> Unit)? = null

    fun enter() {
        if (active) return
        ensureBuilt()
        active = true
        onEnter?.invoke()
        if (tray.parent == null) {
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            dragLayer.addView(chips, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap, Gravity.TOP))
            dragLayer.addView(tray, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap, Gravity.BOTTOM))
            dragLayer.addView(gridPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap, Gravity.BOTTOM))
            dragLayer.addView(selection, FrameLayout.LayoutParams(wrap, wrap))
        }
        layoutOverlays()
        gridPanel.visibility = View.GONE
        tray.visibility = View.VISIBLE
        selection.visibility = View.GONE
        host.addEmptyPage()   // the final "+" page
        host.onEditModeChanged(true)
        Haptics.longPress(dragLayer)
        updateChips()
        animateTo(1f, Motion.EDIT_IN_MS, Motion.EASE_OUT)
    }

    fun exit() {
        if (!active) return
        if (gridOpen) closeGrid(commit = false)
        deselect()
        active = false
        animateTo(0f, Motion.EDIT_OUT_MS, Motion.EASE_IN) {
            dragLayer.removeView(chips)
            dragLayer.removeView(tray)
            dragLayer.removeView(gridPanel)
            dragLayer.removeView(selection)
            host.removeTrailingEmptyPages()
            host.onEditModeChanged(false)
        }
    }

    /** Back in edit mode: closes the grid panel or the selection first. */
    fun onBack() {
        when {
            gridOpen -> closeGrid(commit = false)
            selected != null -> deselect()
            else -> exit()
        }
    }

    private fun animateTo(target: Float, ms: Long, easing: android.animation.TimeInterpolator, end: (() -> Unit)? = null) {
        anim?.cancel()
        val reduced = Compat.reducedMotion(context)
        anim = ValueAnimator.ofFloat(progress, target).apply {
            duration = if (reduced) minOf(ms, Motion.REDUCED_MS) else ms
            interpolator = easing
            addUpdateListener { apply(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var canceled = false
                override fun onAnimationCancel(animation: Animator) { canceled = true }
                override fun onAnimationEnd(animation: Animator) { if (!canceled) end?.invoke() }
            })
            start()
        }
    }

    /** The edit-mode choreography at progress [p] (0 home, 1 edit). */
    fun apply(p: Float) {
        progress = p
        val ws = home.workspace
        ws.pivotX = ws.width / 2f
        ws.pivotY = 0f
        val s = 1f - (1f - Motion.EDIT_SCALE) * p
        ws.scaleX = s
        ws.scaleY = s
        ws.translationY = dp(40f) * p
        for (page in ws.pages) {
            page.editProgress = p
            page.halfCellDots = host.settings.subgrid || (gridOpen && subgrid)
        }
        home.dock.alpha = 1f - p
        home.pill.alpha = 1f - p
        home.dock.visibility = if (p >= 1f) View.INVISIBLE else View.VISIBLE
        home.pill.visibility = if (p >= 1f || !host.settings.showSearchPill) View.INVISIBLE else View.VISIBLE
        home.indicator.translationY = -dp(32f) * p
        val trayH = tray.height.takeIf { it > 0 } ?: dpi(96f)
        tray.translationY = trayH * (1f - p)
        chips.alpha = p
    }

    private fun layoutOverlays() {
        chips.setPadding(insets.left, insets.top + dpi(4f), insets.right, 0)
        tray.setPadding(insets.left + dpi(8f), dpi(12f), insets.right + dpi(8f), insets.bottom + dpi(12f))
        gridPanel.setPadding(insets.left + dpi(20f), dpi(16f), insets.right + dpi(20f), insets.bottom + dpi(12f))
    }

    // ---- chips (current page) ----------------------------------------------------------------------------------

    fun onPageChanged() {
        if (active) updateChips()
    }

    private fun updateChips() {
        chips.removeAllViews()
        chips.gravity = Gravity.CENTER_HORIZONTAL
        val page = home.workspace.currentPage
        val lastIsPlus = page == host.pageCount - 1 && host.isPageEmpty(page) && host.pageCount > 1
        if (lastIsPlus) return
        val isDefault = page == host.settings.defaultPage
        val homeChip = chip(
            if (isDefault) context.getString(R.string.edit_home_page) else context.getString(R.string.edit_make_home_page),
            Glyph.HOME, filled = isDefault,
        )
        if (!isDefault) homeChip.setOnClickListener { host.setDefaultPage(page); Haptics.confirm(dragLayer) }
        chips.addView(homeChip)
        if (host.pageCount > 1) {
            val del = iconButton(Glyph.TRASH, context.getString(R.string.edit_delete_page)) { host.deletePage(page) }
            chips.addView(del, LinearLayout.LayoutParams(dpi(Dimens.MIN_TOUCH), dpi(Dimens.MIN_TOUCH)).apply {
                marginStart = dpi(8f)
            })
        }
    }

    private fun chip(text: String, glyph: Glyph, filled: Boolean): TextView = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val fg = if (filled) palette.onAccent else palette.onAccentContainer
        setTextColor(fg)
        val g = GlyphDrawable(glyph, dpi(16f), fg).apply { setBounds(0, 0, dpi(16f), dpi(16f)) }
        setCompoundDrawablesRelative(g, null, null, null)
        compoundDrawablePadding = dpi(6f)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dpi(Dimens.MIN_TOUCH)
        setPadding(dpi(12f), 0, dpi(14f), 0)
        background = StateLayerDrawable(
            dp(14f), if (filled) palette.accent else palette.accentContainer, fg, palette.onSurface, dp(Dimens.RING),
        )
        isClickable = !filled
        isFocusable = !filled
    }

    private fun iconButton(glyph: Glyph, description: String, onClick: () -> Unit): ImageView = ImageView(context).apply {
        setImageDrawable(GlyphDrawable(glyph, dpi(20f), palette.onSurface))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = StateLayerDrawable(
            dp(24f), Palette.withAlpha(palette.surfaceContainer, 0.92f), palette.onSurface, palette.accent, dp(Dimens.RING),
        )
        isFocusable = true
        setOnClickListener { onClick() }
    }

    // ---- tray --------------------------------------------------------------------------------------------------

    private fun panelBackground() = GradientDrawable().apply {
        setColor(Palette.withAlpha(palette.surfaceContainer, 0.96f))
        val r = dp(Dimens.R_XL)
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }

    private fun buildTray() {
        tray.removeAllViews()
        tray.orientation = LinearLayout.HORIZONTAL
        tray.gravity = Gravity.CENTER
        tray.background = panelBackground()
        tray.isClickable = true
        fun button(glyph: Glyph, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
            val b = TextView(context).apply {
                text = context.getString(label)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL + 1f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.onSurface)
                gravity = Gravity.CENTER
                val g = GlyphDrawable(glyph, dpi(24f), palette.onSurface).apply { setBounds(0, 0, dpi(24f), dpi(24f)) }
                setCompoundDrawablesRelative(null, g, null, null)
                compoundDrawablePadding = dpi(6f)
                setPadding(0, dpi(8f), 0, dpi(8f))
                background = StateLayerDrawable(dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.38f
                isFocusable = enabled
                setOnClickListener { onClick() }
            }
            tray.addView(b, LinearLayout.LayoutParams(dpi(80f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpi(4f); marginEnd = dpi(4f)
            })
        }
        button(Glyph.WIDGETS, R.string.edit_widgets) { host.openWidgets() }
        button(Glyph.WALLPAPER, R.string.edit_wallpaper) { host.openWallpaper() }
        button(Glyph.GRID, R.string.edit_grid) { openGrid() }
        button(Glyph.SETTINGS, R.string.edit_settings) { host.openSettings() }
    }

    // ---- grid panel --------------------------------------------------------------------------------------------

    private fun buildGridPanel() {
        gridPanel.removeAllViews()
        gridPanel.orientation = LinearLayout.VERTICAL
        gridPanel.background = panelBackground()
        gridPanel.isClickable = true

        fun label(text: String) = TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.TITLE)
            setTextColor(palette.onSurface)
        }
        fun value() = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.TITLE)
            setTextColor(palette.onSurface)
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            minWidth = dpi(36f)
        }
        fun stepper(title: String, value: TextView, minus: () -> Unit, plus: () -> Unit) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(48f) }
            row.addView(label(title), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(stepButton(Glyph.MINUS, context.getString(R.string.edit_decrease, title), minus))
            row.addView(value)
            row.addView(stepButton(Glyph.PLUS, context.getString(R.string.edit_increase, title), plus))
            gridPanel.addView(row)
        }
        colsValue = value()
        rowsValue = value()
        stepper(context.getString(R.string.edit_columns), colsValue, { cols--; changed() }, { cols++; changed() })
        stepper(context.getString(R.string.edit_rows), rowsValue, { rows--; changed() }, { rows++; changed() })

        val sizeRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(48f) }
        sizeRow.addView(label(context.getString(R.string.edit_icon_size)))
        sizeBar = SeekBar(context).apply {
            max = 14   // 60% to 130% in 5% steps
            progressTintList = ColorStateList.valueOf(palette.accent)
            thumbTintList = ColorStateList.valueOf(palette.accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    iconScale = (60 + progress * 5) / 100f
                    Haptics.tick(s)
                    changed()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        sizeRow.addView(sizeBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sizeValue = value().apply { minWidth = dpi(48f) }
        sizeRow.addView(sizeValue)
        gridPanel.addView(sizeRow)

        val subRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(48f) }
        subRow.addView(label(context.getString(R.string.edit_subgrid)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        subgridSwitch = Switch(context).apply {
            thumbTintList = ColorStateList.valueOf(palette.accent)
            trackTintList = ColorStateList.valueOf(Palette.withAlpha(palette.accent, 0.5f))
            setOnCheckedChangeListener { _, checked -> if (gridOpen && checked != subgrid) { subgrid = checked; changed() } }
        }
        subRow.addView(subgridSwitch)
        gridPanel.addView(subRow)

        val actions = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(48f) }
        movesLine = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            setTextColor(palette.onSurfaceVariant)
        }
        actions.addView(movesLine, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(textButton(context.getString(R.string.cancel), filled = false) { closeGrid(commit = false) })
        actions.addView(textButton(context.getString(R.string.done), filled = true) { closeGrid(commit = true) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpi(8f)
            })
        gridPanel.addView(actions)
    }

    private fun stepButton(glyph: Glyph, description: String, onClick: () -> Unit) = ImageView(context).apply {
        setImageDrawable(GlyphDrawable(glyph, dpi(20f), palette.onSurface))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = StateLayerDrawable(dp(24f), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dpi(Dimens.MIN_TOUCH), dpi(Dimens.MIN_TOUCH))
        setOnClickListener { onClick(); Haptics.tick(this) }
    }

    private fun textButton(text: String, filled: Boolean, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (filled) palette.onAccent else palette.accent)
        gravity = Gravity.CENTER
        minHeight = dpi(40f)
        minWidth = dpi(64f)
        setPadding(dpi(16f), 0, dpi(16f), 0)
        background = StateLayerDrawable(
            dp(20f), if (filled) palette.accent else 0, if (filled) palette.onAccent else palette.accent,
            palette.onSurface, dp(Dimens.RING), pressedAlpha = 0.16f,
        )
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun openGrid() {
        val s = host.settings
        gridOriginal = s
        cols = s.cols
        rows = s.rows
        iconScale = s.iconScale
        subgrid = s.subgrid
        gridOpen = true
        sizeBar.progress = ((iconScale * 100 - 60) / 5).roundToInt()
        subgridSwitch.isChecked = subgrid
        updateGridLabels(0)
        tray.visibility = View.GONE
        gridPanel.visibility = View.VISIBLE
        gridPanel.translationY = dp(60f)
        gridPanel.alpha = 0f
        gridPanel.animate().translationY(0f).alpha(1f).setDuration(Motion.EDIT_IN_MS).setInterpolator(Motion.EASE_OUT).start()
    }

    private fun changed() {
        cols = cols.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID)
        rows = rows.coerceIn(Settings.MIN_GRID, Settings.MAX_GRID)
        val moved = host.previewGrid(cols, rows, iconScale, subgrid)
        updateGridLabels(moved)
        apply(progress)
    }

    private fun updateGridLabels(moved: Int) {
        colsValue.text = cols.toString()
        rowsValue.text = rows.toString()
        sizeValue.text = context.getString(R.string.percent, (iconScale * 100).roundToInt())
        movesLine.text = if (moved > 0) context.resources.getQuantityString(R.plurals.edit_items_move, moved, moved) else ""
    }

    private fun closeGrid(commit: Boolean) {
        if (!gridOpen) return
        gridOpen = false
        val s = gridOriginal
        val changed = cols != s.cols || rows != s.rows || iconScale != s.iconScale || subgrid != s.subgrid
        if (commit && changed) host.commitGrid(cols, rows, iconScale, subgrid) else if (changed) host.cancelGrid()
        gridPanel.visibility = View.GONE
        tray.visibility = View.VISIBLE
    }

    // ---- selection (tap an item in edit mode) ------------------------------------------------------------------

    private fun buildSelectionChip() {
        selection.text = context.getString(R.string.drop_remove)
        selection.setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
        selection.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        selection.setTextColor(palette.onSurface)
        val g = GlyphDrawable(Glyph.CLOSE, dpi(18f), palette.onSurface).apply { setBounds(0, 0, dpi(18f), dpi(18f)) }
        selection.setCompoundDrawablesRelative(g, null, null, null)
        selection.compoundDrawablePadding = dpi(6f)
        selection.gravity = Gravity.CENTER_VERTICAL
        selection.minHeight = dpi(Dimens.MIN_TOUCH)
        selection.setPadding(dpi(12f), 0, dpi(16f), 0)
        selection.background = StateLayerDrawable(
            dp(24f), palette.surfaceContainerHigh, palette.onSurface, palette.accent, dp(Dimens.RING),
        )
        selection.elevation = dp(4f)
        selection.isFocusable = true
        selection.setOnClickListener {
            val item = selected?.item ?: return@setOnClickListener
            deselect()
            host.removeItem(item)
        }
    }

    /** Tap on an item in edit mode: select it and show its chip row above it. */
    fun select(icon: IconView) {
        if (selected === icon) {
            deselect()
            return
        }
        selected = icon
        val r = RectF(0f, 0f, icon.width.toFloat(), icon.height.toFloat())
        dragLayer.mapFromDescendant(icon, r)
        selection.visibility = View.VISIBLE
        selection.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        selection.translationX = (r.centerX() - selection.measuredWidth / 2f).coerceIn(dp(8f), dragLayer.width - selection.measuredWidth - dp(8f))
        selection.translationY = (r.top - selection.measuredHeight - dp(4f)).coerceAtLeast(insets.top.toFloat())
        Haptics.tick(icon)
    }

    fun deselect() {
        selected = null
        selection.visibility = View.GONE
    }
}
