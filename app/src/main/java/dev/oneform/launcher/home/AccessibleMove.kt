package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import dev.oneform.launcher.R
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.core.grid.Occupancy
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.model.LauncherModel.ItemMove
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp

/**
 * Drag-free moving (DESIGN 10, first pass; the audit is phase 11). The "Move" action on an item turns every free
 * area of the current page and every free dock slot into a focusable target ("Row 2, column 3", "Dock, position 4");
 * activating one moves the item and announces the result. Back cancels.
 */
class AccessibleMove(
    private val context: Context,
    private val workspace: Workspace,
    private val dock: CellLayout,
    private val announce: (String) -> Unit,
    private val commit: (List<ItemMove>) -> Unit,
    /** Into a folder (DESIGN 10 "Add to folder Work"): the item's id and the folder's. */
    private val intoFolder: (Long, Long) -> Unit,
    private val folderName: (FolderItem) -> String,
) {
    private val targets = ArrayList<View>()
    var active = false
        private set

    fun start(item: ItemInfo, layoutItems: List<ItemInfo>, dockCount: Int) {
        cancel()
        val pageIndex = workspace.currentPage
        val page = workspace.pages.getOrNull(pageIndex) ?: return
        val title = when (item) {
            is AppItem -> item.title
            is dev.oneform.launcher.model.ShortcutItem -> item.title
            is FolderItem -> folderName(item)
            else -> context.getString(R.string.a11y_widget)
        }
        val occ = Occupancy.of(page.cols * 2, page.rows * 2,
            layoutItems.filter { !it.inDock && it.page == pageIndex && it.id != item.id }.map { it.rect })
        var y = 0
        while (y + item.h <= page.rows * 2) {
            var x = 0
            while (x + item.w <= page.cols * 2) {
                val r = CellRect(x, y, item.w, item.h)
                if (occ.isFree(r)) {
                    val label = context.getString(R.string.a11y_cell, y / 2 + 1, x / 2 + 1)
                    val tx = x   // the loop variables are captured by reference: copy them
                    val ty = y
                    addTarget(page, r, label) {
                        finish(listOf(ItemMove(item.id, ItemInfo.CONTAINER_WORKSPACE, pageIndex, tx, ty)),
                            context.getString(R.string.a11y_moved_to, title, label))
                    }
                    occ.mark(r)   // one target per cell-sized area, not overlapping ones
                }
                x += 2
            }
            y += 2
        }
        // Apps and shortcuts can also go into a folder on this page or in the dock.
        if (item is AppItem || item is dev.oneform.launcher.model.ShortcutItem) {
            for (f in layoutItems.filterIsInstance<FolderItem>()) {
                if (f.id == item.id || (!f.inDock && f.page != pageIndex)) continue
                val label = context.getString(R.string.a11y_add_to_folder, folderName(f))
                addTarget(if (f.inDock) dock else page, f.rect, label) {
                    cancel()
                    intoFolder(item.id, f.id)
                    announce(context.getString(R.string.a11y_moved_to, title, label))
                }
            }
        }
        if (item.w == 2 && item.h == 2) {
            val taken = layoutItems.filter { it.inDock && it.id != item.id }.map { it.x / 2 }.toSet()
            for (slot in 0 until dockCount) {
                if (slot in taken) continue
                val label = context.getString(R.string.a11y_dock_slot, slot + 1)
                addTarget(dock, CellRect(slot * 2, 0, 2, 2), label) {
                    finish(listOf(ItemMove(item.id, ItemInfo.CONTAINER_DOCK, 0, slot * 2, 0)),
                        context.getString(R.string.a11y_moved_to, title, label))
                }
            }
        }
        active = true
        announce(context.getString(R.string.a11y_choose_place, title, targets.size))
        targets.firstOrNull()?.let { it.post { it.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED) } }
    }

    private fun addTarget(parent: CellLayout, r: CellRect, label: String, onPick: () -> Unit) {
        val v = TargetView(context).apply {
            contentDescription = label
            isFocusable = true
            isClickable = true
            setOnClickListener { onPick() }
        }
        parent.addView(v, CellLayout.LayoutParams(r.x, r.y, r.w, r.h))
        targets += v
    }

    private fun finish(moves: List<ItemMove>, message: String) {
        cancel()
        commit(moves)
        announce(message)
    }

    fun cancel() {
        for (t in targets) (t.parent as? CellLayout)?.removeView(t)
        targets.clear()
        active = false
    }

    /** A visible outline too, so keyboard and switch users see where they can go. */
    private class TargetView(context: Context) : View(context) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2f)
            color = Palette.withAlpha(Color.WHITE, 0.55f)
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        init {
            defaultFocusHighlightEnabled = false
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val inset = context.dp(6f)
            rect.set(inset, inset, width - inset, height - inset)
            val r = context.dp(Dimens.R_LG)
            fill.color = Palette.withAlpha(Color.WHITE, if (isFocused) 0.30f else 0.10f)
            canvas.drawRoundRect(rect, r, r, fill)
            canvas.drawRoundRect(rect, r, r, stroke)
        }
    }
}
