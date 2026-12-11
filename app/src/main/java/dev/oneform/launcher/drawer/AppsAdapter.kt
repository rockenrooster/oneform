package dev.oneform.launcher.drawer

import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.oneform.launcher.home.IconView
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/** The drawer's rows (DESIGN 8): apps in a grid; dividers, shortcut rows, hand-off rows and messages span the width. */
sealed class DrawerRow {
    data class App(val entry: AppEntry, val marks: IntArray? = null, val best: Boolean = false) : DrawerRow()
    object Divider : DrawerRow()
    data class Shortcut(val info: ShortcutInfo, val app: AppEntry, val icon: Bitmap?) : DrawerRow()
    data class Handoff(val web: Boolean, val query: String) : DrawerRow()
    data class Message(val text: String) : DrawerRow()
    /** A section title with an optional button (private space: Lock / Unlock) and a settings button (DESIGN 8, 11). */
    class Header(val title: String, val action: String?, val onAction: (() -> Unit)?, val onSettings: (() -> Unit)?, val locked: Boolean = false) : DrawerRow()
    /** A small section label over a group of results or the frequent row (mockup F06, F07): `label-small`. */
    data class Label(val text: String) : DrawerRow()
    /** A search result that is not an app: a contact, a settings page, the calculator's answer (RC). */
    class Result(val title: CharSequence, val subtitle: CharSequence?, val glyph: GlyphDrawable.Glyph, val onClick: (View) -> Unit) : DrawerRow()
    /** One tonal button across the grid ("Turn on" for paused work apps, "Pause work apps"). */
    class Action(val text: String, val onClick: () -> Unit) : DrawerRow()

    val fullWidth: Boolean get() = this !is App
}

class AppsAdapter(
    private val icons: IconLoader,
    private val onLaunch: (AppEntry, IconView) -> Unit,
    private val onLongPress: (AppEntry, IconView) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    class AppHolder(val icon: IconView) : RecyclerView.ViewHolder(icon)
    class RowHolder(val row: View) : RecyclerView.ViewHolder(row)

    var rows: List<DrawerRow> = emptyList()
        private set
    var rowHeight = 0
    var palette = Palette.harbor(false)
    /** Applies the current icon style to a view (sizes, palette). */
    var styler: ((IconView) -> Unit)? = null
    var onShortcut: ((ShortcutInfo, View) -> Unit)? = null
    var onHandoff: ((Boolean, String) -> Unit)? = null
    /** Notification badges (PLAN 10 T1): the total for an app (0: none), and dots or counts. */
    var badgeOf: ((AppEntry) -> Int)? = null
    var badgeCounts = false

    fun refreshBadges() = notifyItemRangeChanged(0, itemCount, BADGES)

    /** Drawer fling check (phase 06 acceptance 6): app cells bound, and how many already had their icon. */
    var binds = 0
        private set
    var bindsWithIcon = 0
        private set

    fun submit(list: List<DrawerRow>) {
        rows = list
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun refreshIcons() = notifyItemRangeChanged(0, itemCount, ICONS)

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) = when (rows[position]) {
        is DrawerRow.App -> APP
        DrawerRow.Divider -> DIVIDER
        is DrawerRow.Shortcut -> SHORTCUT
        is DrawerRow.Handoff -> HANDOFF
        is DrawerRow.Message -> MESSAGE
        is DrawerRow.Header -> HEADER
        is DrawerRow.Action -> ACTION
        is DrawerRow.Label -> LABEL
        is DrawerRow.Result -> HANDOFF   // the same row as the hand-off rows: glyph, title, optional subtitle
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val c = parent.context
        if (viewType == APP) {
            val view = IconView(c, onWallpaper = false)
            view.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
            styler?.invoke(view)
            val holder = AppHolder(view)
            view.setOnClickListener {
                (rows.getOrNull(holder.bindingAdapterPosition) as? DrawerRow.App)?.let { onLaunch(it.entry, view) }
            }
            view.setOnLongClickListener {
                (rows.getOrNull(holder.bindingAdapterPosition) as? DrawerRow.App)?.let { onLongPress(it.entry, view) }
                true
            }
            return holder
        }
        val row: View = when (viewType) {
            DIVIDER -> View(c).apply {
                setBackgroundColor(palette.outlineVariant)
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                    setMargins(c.dp(8f).roundToInt(), c.dp(4f).roundToInt(), c.dp(8f).roundToInt(), c.dp(8f).roundToInt())
                }
            }
            MESSAGE -> TextView(c).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
                setTextColor(palette.onSurfaceVariant)
                gravity = Gravity.CENTER
                minHeight = c.dp(56f).roundToInt()
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            LABEL -> TextView(c).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL)
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setTextColor(palette.onSurfaceVariant)
                setPadding(c.dp(12f).roundToInt(), c.dp(8f).roundToInt(), c.dp(12f).roundToInt(), c.dp(2f).roundToInt())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                isAccessibilityHeading = true
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            HEADER -> LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = c.dp(56f).roundToInt()
                setPadding(c.dp(12f).roundToInt(), c.dp(8f).roundToInt(), c.dp(4f).roundToInt(), 0)
                addView(TextView(c).apply {
                    compoundDrawablePadding = c.dp(12f).roundToInt()
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY + 2f)
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    setTextColor(palette.onSurface)
                    setSingleLine()
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(ImageView(c).apply {
                    scaleType = ImageView.ScaleType.CENTER
                    isFocusable = true
                    contentDescription = c.getString(dev.oneform.launcher.R.string.private_settings)
                    setImageDrawable(GlyphDrawable(GlyphDrawable.Glyph.SETTINGS, c.dp(22f).roundToInt(), palette.onSurfaceVariant))
                    background = StateLayerDrawable(c.dp(24f), 0, palette.onSurface, palette.accent, c.dp(Dimens.RING))
                }, LinearLayout.LayoutParams(c.dp(48f).roundToInt(), c.dp(48f).roundToInt()))
                addView(tonalButton(c), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, c.dp(48f).roundToInt()))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            ACTION -> FrameLayout(c).apply {
                setPadding(0, c.dp(8f).roundToInt(), 0, c.dp(8f).roundToInt())
                addView(tonalButton(c), FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, c.dp(48f).roundToInt(), Gravity.CENTER))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            else -> LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = c.dp(56f).roundToInt()
                setPadding(c.dp(16f).roundToInt(), 0, c.dp(16f).roundToInt(), 0)
                background = StateLayerDrawable(c.dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, c.dp(Dimens.RING))
                isFocusable = true
                addView(ImageView(c), LinearLayout.LayoutParams(c.dp(28f).roundToInt(), c.dp(28f).roundToInt()))
                val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(TextView(c).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY); setTextColor(palette.onSurface); setSingleLine() })
                texts.addView(TextView(c).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL + 1f); setTextColor(palette.onSurfaceVariant); setSingleLine() })
                addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = c.dp(16f).roundToInt() })
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        return RowHolder(row)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val r = rows[position]) {
            is DrawerRow.App -> {
                val view = (holder as AppHolder).icon
                if (view.layoutParams.height != rowHeight) view.layoutParams.height = rowHeight
                val e = r.entry
                view.bind(e.key, e.label, icons.peek(e.key))
                view.setSearchStyle(r.marks, r.best)
                view.suspended = e.suspended
                view.setBadge(badgeOf?.invoke(e) ?: 0, badgeCounts)
                binds++
                if (view.hasIcon()) bindsWithIcon++ else icons.loadAsync(e) { key, bitmap -> if (view.key == key) view.setIcon(bitmap) }
            }
            DrawerRow.Divider -> Unit
            is DrawerRow.Message -> ((holder as RowHolder).row as TextView).text = r.text
            is DrawerRow.Shortcut -> bindRow(holder, r.icon ?: icons.peek(r.app.key), r.info.shortLabel ?: "", r.app.label) { onShortcut?.invoke(r.info, it) }
            is DrawerRow.Handoff -> {
                val c = holder.itemView.context
                val text = c.getString(if (r.web) dev.oneform.launcher.R.string.search_web else dev.oneform.launcher.R.string.search_store, r.query)
                bindRow(holder, null, text, null) { onHandoff?.invoke(r.web, r.query) }
                ((holder.itemView as LinearLayout).getChildAt(0) as ImageView)
                    .setImageDrawable(GlyphDrawable(GlyphDrawable.Glyph.SEARCH, c.dp(24f).roundToInt(), palette.onSurfaceVariant))
            }
            is DrawerRow.Label -> ((holder as RowHolder).row as TextView).text = r.text
            is DrawerRow.Result -> {
                val c = holder.itemView.context
                bindRow(holder, null, r.title, r.subtitle, r.onClick)
                ((holder.itemView as LinearLayout).getChildAt(0) as ImageView)
                    .setImageDrawable(GlyphDrawable(r.glyph, c.dp(24f).roundToInt(), palette.onSurfaceVariant))
            }
            is DrawerRow.Header -> {
                val row = (holder as RowHolder).row as LinearLayout
                (row.getChildAt(0) as TextView).apply {
                    text = r.title
                    val c = context
                    val lock = if (r.locked) GlyphDrawable(GlyphDrawable.Glyph.LOCK, c.dp(20f).roundToInt(), palette.onSurfaceVariant)
                        .apply { setBounds(0, 0, c.dp(20f).roundToInt(), c.dp(20f).roundToInt()) } else null
                    setCompoundDrawablesRelative(lock, null, null, null)
                }
                row.getChildAt(1).apply {
                    visibility = if (r.onSettings != null) View.VISIBLE else View.GONE
                    setOnClickListener { r.onSettings?.invoke() }
                }
                (row.getChildAt(2) as TextView).apply {
                    text = r.action
                    visibility = if (r.action != null) View.VISIBLE else View.GONE
                    setOnClickListener { r.onAction?.invoke() }
                }
            }
            is DrawerRow.Action -> ((((holder as RowHolder).row) as FrameLayout).getChildAt(0) as TextView).apply {
                text = r.text
                setOnClickListener { r.onClick() }
            }
        }
    }

    /** DESIGN 2.7 "Text or tonal button": accent-container fill, accent 16% pressed, 2 ring focused. */
    private fun tonalButton(c: android.content.Context) = TextView(c).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        setTextColor(palette.onAccentContainer)
        gravity = Gravity.CENTER
        minWidth = c.dp(64f).roundToInt()
        setPadding(c.dp(20f).roundToInt(), 0, c.dp(20f).roundToInt(), 0)
        isFocusable = true
        background = StateLayerDrawable(c.dp(24f), palette.accentContainer, palette.accent, palette.accent, c.dp(Dimens.RING))
    }

    private fun bindRow(holder: RecyclerView.ViewHolder, icon: Bitmap?, title: CharSequence, subtitle: CharSequence?, onClick: (View) -> Unit) {
        val row = (holder as RowHolder).row as LinearLayout
        (row.getChildAt(0) as ImageView).setImageBitmap(icon)
        val texts = row.getChildAt(1) as LinearLayout
        (texts.getChildAt(0) as TextView).text = title
        (texts.getChildAt(1) as TextView).apply { text = subtitle; visibility = if (subtitle == null) View.GONE else View.VISIBLE }
        row.contentDescription = if (subtitle != null) "$title, $subtitle" else title
        row.setOnClickListener(onClick)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        val r = rows[position]
        if (payloads.isNotEmpty() && payloads.all { it == ICONS || it == BADGES } && r is DrawerRow.App) {
            val view = (holder as AppHolder).icon
            if (ICONS in payloads) icons.peek(r.entry.key)?.let { view.setIcon(it) }
            if (BADGES in payloads) view.setBadge(badgeOf?.invoke(r.entry) ?: 0, badgeCounts)
        } else if (payloads.isNotEmpty() && payloads.all { it == ICONS || it == BADGES }) {
            Unit
        } else {
            onBindViewHolder(holder, position)
        }
    }

    companion object {
        const val APP = 0
        const val DIVIDER = 1
        const val SHORTCUT = 2
        const val HANDOFF = 3
        const val MESSAGE = 4
        const val HEADER = 5
        const val ACTION = 6
        const val LABEL = 7
        private val ICONS = Any()
        private val BADGES = Any()
    }
}
