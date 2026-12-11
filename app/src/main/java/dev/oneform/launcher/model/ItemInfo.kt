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

    val rect: CellRect get() = CellRect(x, y, w, h)
    val inDock: Boolean get() = container == CONTAINER_DOCK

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
) : ItemInfo() {
    override fun moved(container: Int, page: Int, x: Int, y: Int, w: Int, h: Int) =
        copy(container = container, page = page, x = x, y = y, w = w, h = h)
}

/** What the home screen shows: page count and items (workspace and dock). */
data class HomeLayout(val pageCount: Int, val items: List<ItemInfo>)
