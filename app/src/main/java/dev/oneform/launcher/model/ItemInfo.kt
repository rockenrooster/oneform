package dev.oneform.launcher.model

import dev.oneform.launcher.core.grid.CellRect

/**
 * Something placed on the home screen or in the dock. Positions are in **half-cell units** (PLAN 6.2): a 5 x 6
 * grid is a 10 x 12 unit lattice and an icon is 2 x 2 units. In the dock, [x] is the slot times 2 and [y] is 0.
 * Immutable: the model replaces an item to change it.
 */
sealed class ItemInfo {
    abstract val id: Long
    abstract val container: Int
    abstract val page: Int
    abstract val x: Int
    abstract val y: Int
    abstract val w: Int
    abstract val h: Int
    /** Order inside a folder (container >= 0). */
    open val rank: Int get() = 0

    val rect: CellRect get() = CellRect(x, y, w, h)
    val inDock: Boolean get() = container == CONTAINER_DOCK
    val inFolder: Boolean get() = container >= 0

    abstract fun moved(container: Int, page: Int, x: Int, y: Int, w: Int = this.w, h: Int = this.h): ItemInfo

    companion object {
        const val CONTAINER_WORKSPACE = -100
        const val CONTAINER_DOCK = -101
    }
}

data class AppItem(
    override val id: Long,
    override val container: Int,
    override val page: Int,
    override val x: Int,
    override val y: Int,
    override val w: Int = 2,
    override val h: Int = 2,
    val key: ComponentKey,
    val title: String,
    override val rank: Int = 0,
    /** [RESTORE_PENDING]: imported or restored but not installed: greyed, a tap opens the store (DESIGN 11). */
    val restore: Int = 0,
) : ItemInfo() {
    companion object {
        const val RESTORE_PENDING = 2
    }

    override fun moved(container: Int, page: Int, x: Int, y: Int, w: Int, h: Int) =
        copy(container = container, page = page, x = x, y = y, w = w, h = h)
}

/** A pinned app shortcut (phase 04). Its icon is cached in items.icon. */
data class ShortcutItem(
    override val id: Long,
    override val container: Int,
    override val page: Int,
    override val x: Int,
    override val y: Int,
    override val w: Int = 2,
    override val h: Int = 2,
    val packageName: String,
    val shortcutId: String,
    val user: android.os.UserHandle,
    val title: String,
    val icon: android.graphics.Bitmap?,
    override val rank: Int = 0,
) : ItemInfo() {
    override fun moved(container: Int, page: Int, x: Int, y: Int, w: Int, h: Int) =
        copy(container = container, page = page, x = x, y = y, w = w, h = h)
}

/** A folder; [children] (apps and shortcuts, by rank) are filled in when the model builds a [HomeLayout]. */
data class FolderItem(
    override val id: Long,
    override val container: Int,
    override val page: Int,
    override val x: Int,
    override val y: Int,
    override val w: Int = 2,
    override val h: Int = 2,
    val title: String,
    val children: List<ItemInfo> = emptyList(),
) : ItemInfo() {
    override fun moved(container: Int, page: Int, x: Int, y: Int, w: Int, h: Int) =
        copy(container = container, page = page, x = x, y = y, w = w, h = h)
}

/**
 * A widget (phase 05). [restore] bits: 1 needs bind, 2 needs configure, 4 provider not installed; any bit set means
 * the home screen shows a placeholder in its place (DESIGN 11).
 */
data class WidgetItem(
    override val id: Long,
    override val container: Int,
    override val page: Int,
    override val x: Int,
    override val y: Int,
    override val w: Int,
    override val h: Int,
    val appWidgetId: Int,
    val provider: android.content.ComponentName,
    val user: android.os.UserHandle,
    val restore: Int = 0,
    /** Fine-tuned margins inside the cell area (stored in the row's options). */
    val insets: dev.oneform.launcher.core.grid.WidgetInsets = dev.oneform.launcher.core.grid.WidgetInsets.DEFAULT,
) : ItemInfo() {
    override fun moved(container: Int, page: Int, x: Int, y: Int, w: Int, h: Int) =
        copy(container = container, page = page, x = x, y = y, w = w, h = h)

    companion object {
        const val RESTORE_BIND = 1
        const val RESTORE_CONFIGURE = 2
        const val RESTORE_NOT_INSTALLED = 4
    }
}

/** What the home screen shows: page count and items (workspace and dock). */
data class HomeLayout(val pageCount: Int, val items: List<ItemInfo>)
