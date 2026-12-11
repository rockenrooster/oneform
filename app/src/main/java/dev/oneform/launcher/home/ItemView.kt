package dev.oneform.launcher.home

import dev.oneform.launcher.model.ItemInfo

/** A view that shows one home-screen item (icon, folder, widget, placeholder); binds reuse views by [item] id. */
interface ItemView {
    val item: ItemInfo?
}
