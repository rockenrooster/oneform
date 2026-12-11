package dev.oneform.launcher.home

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.oneform.launcher.R
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * An open folder (DESIGN 2.3 "Folder panel", 2.5, 6 "Folders"; mockup F05): an opaque `surface-container` panel,
 * min(360, screen - 32) wide, 4 columns of 80 x 92 cells, a 56 title row edited in place, up to 4 rows per page and
 * horizontal pages beyond 16 items. Opens from the folder icon (240 ms `ease-out`, content from 80 ms), closes into
 * it (180 ms `ease-in`), over a black 32% scrim. The panel moves above the keyboard while the title is edited.
 */
class FolderView(context: Context, private val dragLayer: DragLayer, private val host: Host) : FrameLayout(context) {
    interface Host {
        /** Builds or rebinds the view of a folder child (icon, label, click, long-press, panel style). */
        fun bindChild(view: IconView?, item: ItemInfo): IconView
        fun rename(folderId: Long, title: String)
        fun onClosed()
    }

    private val scrim = View(context)
    private val panel = LinearLayout(context)
    private val title = EditText(context)
    private val pager = Workspace(context, dragLayer.router)
    private val dots = PageIndicator(context)
    private var palette = Palette.harbor(false)
    private var insets = SystemInsets.NONE
    private var anim: ValueAnimator? = null
    private var anchor: View? = null
    private var rows = 1
    /** Columns of the open panel (Settings > Folders, 3 to 5; DESIGN 2.3: 4); a page holds 4 rows of them. */
    var columns = 4
        set(value) {
            if (field == value) return
            field = value
            bound = null   // re-lay out on the next open
        }
    private val perPage: Int get() = columns * 4
    /** The folder whose children are in [pager]; an unchanged folder reopens without rebinding (perf, phase 04). */
    private var bound: FolderItem? = null

    var folder: FolderItem? = null
        private set
    val isOpen: Boolean get() = folder != null

    private fun dpi(v: Float) = context.dp(v).roundToInt()

    init {
        visibility = View.GONE
    }

    private var built = false

    /** The panel's views are made on the first open, not at start (cold start: phase 05). */
    private fun ensureBuilt() {
        if (built) return
        built = true
        scrim.setBackgroundColor(Palette.withAlpha(Color.BLACK, 0.32f))
        scrim.setOnClickListener { close(animate = true) }
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        panel.setPadding(dpi(16f), 0, dpi(16f), dpi(12f))
        title.setSingleLine()
        title.gravity = Gravity.CENTER
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.TITLE)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        title.background = null
        title.imeOptions = EditorInfo.IME_ACTION_DONE
        title.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        title.setHint(R.string.folder_hint)
        title.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                commitTitle()
                hideKeyboard()
                true
            } else false
        }
        panel.addView(title, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpi(56f)))
        panel.addView(pager, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0))
        panel.addView(dots, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpi(Dimens.INDICATOR_H)))
        pager.onPagePosition = { dots.position = it }
        addView(panel, LayoutParams(0, LayoutParams.WRAP_CONTENT))
        applyColors()
    }

    /**
     * Builds the panel ahead of the first open (phase 11: the first open measured 66% slow frames while it built the
     * panel and its title field inside the animation). Called when home is idle after its first frame.
     */
    fun prepare() {
        if (built) return
        ensureBuilt()
        panel.measure(MeasureSpec.makeMeasureSpec(dpi(360f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
    }

    fun applyPalette(p: Palette) {
        palette = p
        if (built) applyColors()
    }

    private fun applyColors() {
        val p = palette
        panel.background = GradientDrawable().apply {
            setColor(p.surfaceContainer)
            cornerRadius = context.dp(Dimens.R_XL)
            if (p.dark) setStroke(1, p.outlineVariant)
        }
        title.setTextColor(p.onSurface)
        title.setHintTextColor(p.onSurfaceVariant)
        dots.setDarkText(!p.dark)
    }

    fun applyInsets(i: SystemInsets) {
        insets = i
        if (isOpen) position()
    }

    // ---- open / close ------------------------------------------------------------------------------------------

    fun open(f: FolderItem, from: View) {
        ensureBuilt()
        anchor = from
        folder = f
        title.setText(f.title)
        visibility = View.VISIBLE
        if (f != bound) bindChildren(f, keepPage = false) else pager.snapToPage(0, animate = false)
        position()
        animateOpen()
    }

    /** The model changed while open: rebind, or close when the folder is gone. */
    fun update(f: FolderItem?) {
        val current = folder ?: return
        if (f == null || f.id != current.id) {
            close(animate = false)
            return
        }
        folder = f
        if (!title.hasFocus() && title.text.toString() != f.title) title.setText(f.title)
        if (f != bound) bindChildren(f, keepPage = true)
        position()
    }

    fun close(animate: Boolean) {
        if (folder == null) return
        commitTitle()
        hideKeyboard()
        folder = null
        val reduced = Compat.reducedMotion(context)
        if (!animate || reduced) {
            finishClose()
            return
        }
        anim?.cancel()
        panel.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        anim = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = Motion.FOLDER_CLOSE_MS
            interpolator = Motion.EASE_IN
            addUpdateListener { applyProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = finishClose()
            })
            start()
        }
    }

    private fun finishClose() {
        panel.setLayerType(View.LAYER_TYPE_NONE, null)
        visibility = View.GONE
        host.onClosed()
    }

    private fun animateOpen() {
        anim?.cancel()
        val reduced = Compat.reducedMotion(context)
        if (reduced) {
            applyProgress(1f)
            return
        }
        applyProgress(0f)
        // Scale and alpha on a hardware layer: a texture draw per frame instead of re-rendering 16 icons offscreen.
        panel.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.FOLDER_OPEN_MS
            interpolator = Motion.EASE_OUT
            addUpdateListener { applyProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = panel.setLayerType(View.LAYER_TYPE_NONE, null)
            })
            start()
        }
    }

    /** 0: the panel sits on the folder icon; 1: open. Content fades in from 80 of 240 ms. */
    private fun applyProgress(p: Float) {
        val a = anchor
        val w = panel.layoutParams.width.coerceAtLeast(1)
        if (a != null) {
            val r = RectF(0f, 0f, a.width.toFloat(), a.height.toFloat())
            dragLayer.mapFromDescendant(a, r)
            val startScale = (context.dp(Dimens.ICON) / w).coerceIn(0.1f, 1f)
            panel.pivotX = (r.centerX() - panel.translationX).coerceIn(0f, w.toFloat())
            panel.pivotY = (r.centerY() - panel.translationY).coerceIn(0f, panel.height.toFloat().coerceAtLeast(1f))
            val s = startScale + (1f - startScale) * p
            panel.scaleX = s
            panel.scaleY = s
        }
        panel.alpha = (p / 0.2f).coerceIn(0f, 1f)
        val content = ((p - 1f / 3f) / (2f / 3f)).coerceIn(0f, 1f)
        title.alpha = content
        pager.alpha = content
        dots.alpha = content
        scrim.alpha = p
    }

    // ---- content -----------------------------------------------------------------------------------------------

    private fun bindChildren(f: FolderItem, keepPage: Boolean) {
        bound = f
        val n = f.children.size
        rows = ceil(minOf(n, perPage) / columns.toFloat()).toInt().coerceAtLeast(1)
        val pageCount = ceil(n / perPage.toFloat()).toInt().coerceAtLeast(1)
        val existing = HashMap<Long, IconView>()
        for (p in pager.pages) for (i in 0 until p.childCount) {
            (p.getChildAt(i) as? IconView)?.item?.let { existing[it.id] = p.getChildAt(i) as IconView }
        }
        val pages = ArrayList(pager.pages)
        while (pages.size < pageCount) pages += CellLayout(context, columns, rows)
        while (pages.size > pageCount) pages.removeAt(pages.size - 1)
        pages.forEach { it.setGrid(columns, rows); it.removeAllViews() }
        f.children.forEachIndexed { i, item ->
            val page = pages[i / perPage]
            val cell = i % perPage
            val v = host.bindChild(existing.remove(item.id), item)
            (v.parent as? ViewGroup)?.removeView(v)
            page.addView(v, CellLayout.LayoutParams((cell % columns) * 2, (cell / columns) * 2, 2, 2))
        }
        if (pages != pager.pages || !keepPage) pager.setPages(pages, if (keepPage) pager.currentPage else 0)
        dots.pageCount = pageCount
        dots.visibility = if (pageCount > 1) View.VISIBLE else View.GONE
        (pager.layoutParams as LinearLayout.LayoutParams).height = dpi(92f) * rows
        pager.requestLayout()
        contentDescription = context.getString(R.string.folder_items, f.title.ifEmpty { context.getString(R.string.folder_hint) }, n)
    }

    /** The open folder's icons (badges, suspended state). */
    fun childIcons(): List<IconView> = pager.pages.flatMap { p -> (0 until p.childCount).mapNotNull { p.getChildAt(it) as? IconView } }

    /** Centred on the folder icon, inside the screen and above the keyboard. */
    private fun position() {
        val a = anchor ?: return
        val screenW = dragLayer.width
        val screenH = dragLayer.height
        // DESIGN 2.3: 80 dp cells and 40 dp of panel sides (360 at 4 columns), never wider than the screen - 32.
        val w = minOf(dpi(80f) * columns + dpi(40f), screenW - dpi(32f))
        (panel.layoutParams as LayoutParams).width = w
        panel.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = panel.measuredHeight
        val r = RectF(0f, 0f, a.width.toFloat(), a.height.toFloat())
        dragLayer.mapFromDescendant(a, r)
        val x = (r.centerX() - w / 2f).coerceIn(insets.left + dpi(16f).toFloat(), (screenW - insets.right - dpi(16f) - w).toFloat())
        val bottomLimit = screenH - maxOf(insets.bottom, insets.ime) - dpi(16f)
        val y = (r.centerY() - h / 2f).coerceIn((insets.top + dpi(16f)).toFloat(), (bottomLimit - h).toFloat().coerceAtLeast((insets.top + dpi(16f)).toFloat()))
        panel.translationX = x
        panel.translationY = y
        panel.requestLayout()
    }

    // ---- drag support ------------------------------------------------------------------------------------------

    /** True when ([x], [y]) in [dragLayer] coordinates is on the panel. */
    fun panelContains(x: Float, y: Float): Boolean {
        if (!isOpen) return false
        val r = RectF(0f, 0f, panel.width.toFloat(), panel.height.toFloat())
        dragLayer.mapFromDescendant(panel, r)
        return r.contains(x, y)
    }

    /** The rank a drop at ([x], [y]) would take, or null outside the grid. */
    fun rankAt(x: Float, y: Float): Int? {
        val f = folder ?: return null
        val page = pager.pages.getOrNull(pager.currentPage) ?: return null
        val pt = floatArrayOf(x, y)
        dragLayer.mapToDescendant(page, pt)
        if (pt[0] < 0 || pt[1] < 0 || pt[0] > page.width || pt[1] > page.height) return null
        val col = (pt[0] / (page.width / columns.toFloat())).toInt().coerceIn(0, columns - 1)
        val row = (pt[1] / (page.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
        return (pager.currentPage * perPage + row * columns + col).coerceAtMost(f.children.size)
    }

    // ---- title -------------------------------------------------------------------------------------------------

    private fun commitTitle() {
        val f = folder ?: return
        val t = title.text.toString().trim()
        if (t != f.title) host.rename(f.id, t)
    }

    private fun hideKeyboard() {
        title.clearFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(title.windowToken, 0)
    }
}
