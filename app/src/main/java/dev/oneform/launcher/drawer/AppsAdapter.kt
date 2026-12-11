package dev.oneform.launcher.drawer

import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
        }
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
        if (payloads.isNotEmpty() && payloads.all { it == ICONS } && r is DrawerRow.App) {
            icons.peek(r.entry.key)?.let { (holder as AppHolder).icon.setIcon(it) }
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
        private val ICONS = Any()
    }
}
