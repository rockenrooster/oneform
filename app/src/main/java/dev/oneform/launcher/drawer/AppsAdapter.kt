package dev.oneform.launcher.drawer

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import dev.oneform.launcher.home.IconView
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.model.AppEntry

/** The drawer's app grid. Icons come from the cache or load on an icon thread and are set when they arrive. */
class AppsAdapter(
    private val icons: IconLoader,
    private val onLaunch: (AppEntry, IconView) -> Unit,
    private val onLongPress: (AppEntry, IconView) -> Unit,
) : RecyclerView.Adapter<AppsAdapter.Holder>() {
    class Holder(val icon: IconView) : RecyclerView.ViewHolder(icon)

    var apps: List<AppEntry> = emptyList()
        private set
    var rowHeight = 0
    /** Applies the current icon style to a view (sizes, palette). */
    var styler: ((IconView) -> Unit)? = null

    fun submit(list: List<AppEntry>) {
        apps = list
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    fun refreshIcons() = notifyItemRangeChanged(0, itemCount, ICONS)

    override fun getItemCount() = apps.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = IconView(parent.context, onWallpaper = false)
        view.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
        styler?.invoke(view)
        val holder = Holder(view)
        view.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onLaunch(apps[pos], view)
        }
        view.setOnLongClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onLongPress(apps[pos], view)
            true
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val entry = apps[position]
        val view = holder.icon
        if (view.layoutParams.height != rowHeight) view.layoutParams.height = rowHeight
        view.bind(entry.key, entry.label, icons.peek(entry.key))
        if (!view.hasIcon()) {
            icons.loadAsync(entry) { key, bitmap -> if (view.key == key) view.setIcon(bitmap) }
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == ICONS }) {
            val entry = apps[position]
            icons.peek(entry.key)?.let { holder.icon.setIcon(it) }
        } else {
            onBindViewHolder(holder, position)
        }
    }

    private companion object {
        val ICONS = Any()
    }
}
