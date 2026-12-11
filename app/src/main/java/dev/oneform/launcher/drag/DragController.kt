package dev.oneform.launcher.drag

import android.content.pm.ShortcutInfo
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.core.grid.GridSolver
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.home.CellLayout
import dev.oneform.launcher.home.DragLayer
import dev.oneform.launcher.home.IconView
import dev.oneform.launcher.home.Workspace
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.HomeLayout
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.model.LauncherModel
import dev.oneform.launcher.model.LauncherModel.ItemMove
import dev.oneform.launcher.model.ShortcutItem
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Haptics
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * OneForm's own drag-and-drop (PLAN 6.6, DESIGN 6), not `View.startDragAndDrop`: the item becomes a [DragView] in
 * the [DragLayer] that follows the finger; targets are the current page, the dock, an icon's folder zone, an open
 * folder and the [DropTargetBar]. A hover that needs other items to move is previewed after a 120 ms dwell (the
 * solver's moves, animated) and reverted when the finger moves on; the drop commits everything in one transaction.
 */
class DragController(
    private val dragLayer: DragLayer,
    private val workspace: Workspace,
    private val dock: CellLayout,
    private val bar: DropTargetBar,
    private val host: Host,
) : DragLayer.DragHandler {

    interface Host {
        val settings: Settings
        val layout: HomeLayout?
        fun findView(id: Long): View?
        /** The icon's bounds inside a cell of [cell] that spans [rect], in [cell]'s coordinates. */
        fun iconBoundsIn(cell: CellLayout, rect: CellRect, inDock: Boolean, out: RectF)
        fun onDragStarted(fromDrawer: Boolean)
        /** The finger moved past the slop: the long-press menu goes, a drawer under the drag closes. */
        fun onDragMoved(fromDrawer: Boolean)
        fun onDragEnded()
        fun commitMoves(moves: List<ItemMove>)
        fun commitAdd(entry: AppEntry, container: Int, page: Int, x: Int, y: Int, displaced: List<ItemMove>)
        fun commitAddShortcut(info: ShortcutInfo, container: Int, page: Int, x: Int, y: Int, displaced: List<ItemMove>)
        fun commitFolderDrop(targetId: Long, incoming: LauncherModel.Incoming)
        fun commitFolderReorder(incoming: LauncherModel.Incoming, rank: Int)
        fun commitAddWidget(info: android.appwidget.AppWidgetProviderInfo, page: Int, rect: CellRect)
        fun removeItem(item: ItemInfo)
        fun uninstall(packageName: String)
        fun canUninstall(packageName: String): Boolean
        /** Adds an empty page at the end (UI only until something is dropped on it); returns its index. */
        fun addEmptyPage(): Int
        val folderOpen: Boolean
        fun folderRankAt(x: Float, y: Float): Int?
        fun closeFolderForDrag()
    }

    /** Something dragged that is not on the home screen yet. */
    sealed class NewItem {
        data class App(val entry: AppEntry) : NewItem()
        data class Shortcut(val info: ShortcutInfo) : NewItem()
        data class Widget(val info: android.appwidget.AppWidgetProviderInfo, val w: Int, val h: Int) : NewItem()
    }

    private sealed class Target {
        data class Page(val page: Int, val rect: CellRect) : Target()
        data class Dock(val rect: CellRect) : Target()
        data class Zone(val targetId: Long, val inDock: Boolean, val page: Int, val rect: CellRect) : Target()
        data class Rank(val rank: Int) : Target()
        object OutsideFolder : Target()
        data class Bar(val which: DropTargetBar.Target) : Target()
        object None : Target()
    }

    private class Session(
        val item: ItemInfo?,
        val newItem: NewItem?,
        val packageName: String?,
        val source: View?,
        val view: DragView,
        val offsetX: Float,
        val offsetY: Float,
        val startX: Float,
        val startY: Float,
    ) {
        val spanW = item?.w ?: (newItem as? NewItem.Widget)?.w ?: 2
        val spanH = item?.h ?: (newItem as? NewItem.Widget)?.h ?: 2
        val isWidget = item is dev.oneform.launcher.model.WidgetItem || newItem is NewItem.Widget
        var moved = false
        var lastX = startX
        var lastY = startY
        var dirX = 0
        var dirY = 0
        var target: Target = Target.None
        var solution: GridSolver.Solution? = null
        var pending: GridSolver.Solution? = null
        var swapId: Long = -1
        var zoneReady = false
        var edge = 0
        val previewed = ArrayList<View>()
        var outlined: CellLayout? = null
    }

    private var session: Session? = null
    private val dwellTask = Runnable { onDwell() }
    private val edgeTask = Runnable { onEdge() }
    private val folderExitTask = Runnable { session?.let { host.closeFolderForDrag(); setTarget(it, Target.None) } }
    private val slop = dragLayer.dp(Dimens.TOUCH_SLOP)

    override val isDragging: Boolean get() = session != null

    // ---- start -------------------------------------------------------------------------------------------------

    /** Lifts an icon on the home screen, in a folder or in the drawer. */
    fun startDrag(icon: IconView, item: ItemInfo?, newItem: NewItem?) {
        val r = Rect()
        icon.iconBounds(r)
        startDrag(icon, RectF(r), { c, dst -> icon.drawIconInto(c, dst) }, item, newItem)
    }

    /**
     * Lifts [source] (DESIGN 4 "Drag pickup"): haptic, the icon scales to 1.12 with its shadow, the label goes. For an
     * item already placed, [item] is set and the source view hides; otherwise [newItem] says what will be added.
     */
    fun startDrag(source: View, iconBounds: RectF, painter: (Canvas, RectF) -> Unit, item: ItemInfo?, newItem: NewItem?) {
        if (session != null) return
        val pkg = when {
            item is AppItem -> item.key.packageName
            item is ShortcutItem -> item.packageName
            newItem is NewItem.App -> newItem.entry.packageName
            newItem is NewItem.Shortcut -> newItem.info.`package`
            else -> null
        }
        val r = RectF(iconBounds)
        dragLayer.mapFromDescendant(source, r)
        val wPx = r.width().roundToInt().coerceAtLeast(1)
        val hPx = r.height().roundToInt().coerceAtLeast(1)
        val widget = item is dev.oneform.launcher.model.WidgetItem || newItem is NewItem.Widget
        val dv = DragView(dragLayer.context, painter, wPx, hPx, oval = !widget)
        dragLayer.addView(dv, FrameLayout.LayoutParams(wPx, hPx))
        dv.translationX = r.left
        dv.translationY = r.top
        val s = Session(
            item, newItem, pkg, source.takeIf { item != null }, dv,
            dragLayer.lastX - r.left, dragLayer.lastY - r.top, dragLayer.lastX, dragLayer.lastY,
        )
        session = s
        if (item != null) source.visibility = View.INVISIBLE
        source.isPressed = false
        animateScale(dv, Motion.DRAG_SCALE, Motion.PICKUP_MS)
        Haptics.longPress(dragLayer)
        bar.showRemove = item != null
        bar.showUninstall = item !is FolderItem && !widget && pkg != null && host.canUninstall(pkg)
        host.onDragStarted(fromDrawer = item == null)
        Log.d(TAG, "start $pkg at ${dragLayer.lastX},${dragLayer.lastY} item=${item?.id}")
    }

    // ---- touch -------------------------------------------------------------------------------------------------

    override fun onDragTouch(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(ev.x, ev.y)
            MotionEvent.ACTION_UP -> drop()
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancel()
        }
    }

    /** Back or Escape during a drag. */
    fun cancel() {
        val s = session ?: return
        removeCallbacks()
        revertPreview(s)
        returnToOrigin(s)
    }

    private fun removeCallbacks() {
        dragLayer.removeCallbacks(dwellTask)
        dragLayer.removeCallbacks(edgeTask)
        dragLayer.removeCallbacks(folderExitTask)
    }

    private fun move(x: Float, y: Float) {
        val s = session ?: return
        s.view.translationX = x - s.offsetX
        s.view.translationY = y - s.offsetY
        if (!s.moved && hypot(x - s.startX, y - s.startY) > slop) {
            s.moved = true
            bar.show()
            host.onDragMoved(fromDrawer = s.item == null && s.newItem is NewItem.App)
        }
        if (!s.moved) return
        val dx = x - s.lastX
        val dy = y - s.lastY
        if (abs(dx) > 1f || abs(dy) > 1f) {
            s.dirX = if (dx > 1f) 1 else if (dx < -1f) -1 else 0
            s.dirY = if (dy > 1f) 1 else if (dy < -1f) -1 else 0
        }
        s.lastX = x
        s.lastY = y
        val t = findTarget(s, x, y)
        updateEdge(s, x, t)
        setTarget(s, t)
    }

    private fun findTarget(s: Session, x: Float, y: Float): Target {
        bar.hit(x, y)?.let { return Target.Bar(it) }
        val cx = s.view.translationX + s.view.w / 2f
        val cy = s.view.translationY + s.view.h / 2f
        if (host.folderOpen) {
            if (s.item is FolderItem) return Target.OutsideFolder
            return host.folderRankAt(cx, cy)?.let { Target.Rank(it) } ?: Target.OutsideFolder
        }
        val settings = host.settings
        val canFolder = s.item !is FolderItem && !s.isWidget && s.spanW == 2 && s.spanH == 2

        val pt = floatArrayOf(cx, cy)
        dragLayer.mapToDescendant(dock, pt)
        if (settings.dockCount > 0 && !s.isWidget && s.spanW == 2 && s.spanH == 2 && pt[0] >= 0 && pt[0] <= dock.width &&
            pt[1] >= -dragLayer.dp(12f) && pt[1] <= dock.height + dragLayer.dp(12f)
        ) {
            if (canFolder) zoneAt(s, dock, pt, inDock = true, page = 0)?.let { return it }
            val slot = (pt[0] / (dock.width.toFloat() / settings.dockCount)).toInt().coerceIn(0, settings.dockCount - 1)
            return Target.Dock(CellRect(slot * 2, 0, 2, 2))
        }

        val page = workspace.pages.getOrNull(workspace.currentPage) ?: return Target.None
        pt[0] = cx
        pt[1] = cy
        dragLayer.mapToDescendant(page, pt)
        if (pt[1] < -dragLayer.dp(24f) || pt[1] > page.height + dragLayer.dp(12f)) return Target.None
        val uw = page.unitWidth
        val uh = page.unitHeight
        if (uw <= 0f || uh <= 0f) return Target.None
        if (canFolder) zoneAt(s, page, pt, inDock = false, page = workspace.currentPage)?.let { return it }
        val step = settings.step
        val ux = (pt[0] - page.paddingLeft) / uw - s.spanW / 2f
        val uy = (pt[1] - page.paddingTop) / uh - s.spanH / 2f
        val gx = snap(ux, step).coerceIn(0, maxOf(0, page.cols * 2 - s.spanW))
        val gy = snap(uy, step).coerceIn(0, maxOf(0, page.rows * 2 - s.spanH))
        return Target.Page(workspace.currentPage, CellRect(gx, gy, s.spanW, s.spanH))
    }

    /** The folder zone (DESIGN 6): within 0.35 of a cell width of an icon's centre. [pt] is in [cell]'s coordinates. */
    private fun zoneAt(s: Session, cell: CellLayout, pt: FloatArray, inDock: Boolean, page: Int): Target.Zone? {
        val items = host.layout?.items ?: return null
        val b = RectF()
        val radius = Motion.FOLDER_ZONE * cell.unitWidth * 2f
        for (it in items) {
            if (it.id == s.item?.id || it.w != 2 || it.h != 2) continue
            if (it !is AppItem && it !is ShortcutItem && it !is FolderItem) continue
            if (inDock != it.inDock || (!inDock && it.page != page)) continue
            host.iconBoundsIn(cell, it.rect, inDock, b)
            if (hypot(pt[0] - b.centerX(), pt[1] - b.centerY()) <= radius) return Target.Zone(it.id, inDock, page, it.rect)
        }
        return null
    }

    private fun snap(v: Float, step: Int) = ((v / step).roundToInt() * step)

    private fun itemsOn(container: Int, page: Int, s: Session): List<GridSolver.Placed> =
        (host.layout?.items ?: emptyList())
            .filter { it.container == container && (container == ItemInfo.CONTAINER_DOCK || it.page == page) && it.id != s.item?.id }
            .map { GridSolver.Placed(it.id, it.rect) }

    private fun setTarget(s: Session, t: Target) {
        if (t == s.target) return
        removeCallbacks()
        if (s.edge != 0) dragLayer.postDelayed(edgeTask, Motion.EDGE_FIRST_MS)
        revertPreview(s)
        s.outlined?.let { it.landingOutline = null; it.folderRing = null }
        s.outlined = null
        s.solution = null
        s.pending = null
        s.swapId = -1
        s.zoneReady = false
        val wasBar = s.target is Target.Bar
        s.target = t
        bar.hovered = (t as? Target.Bar)?.which
        if (t is Target.Bar && !wasBar) {
            animateScale(s.view, Motion.DRAG_TARGET_SCALE, 100)
            Haptics.tick(dragLayer)
        } else if (t !is Target.Bar && wasBar) {
            animateScale(s.view, Motion.DRAG_SCALE, 100)
        }
        val settings = host.settings
        when (t) {
            is Target.Page -> {
                val cell = workspace.pages.getOrNull(t.page) ?: return
                val sol = GridSolver.solve(
                    cell.cols * 2, cell.rows * 2, itemsOn(ItemInfo.CONTAINER_WORKSPACE, t.page, s),
                    t.rect, s.dirX, s.dirY, settings.step,
                )
                show(s, cell, t.rect, sol)
            }
            is Target.Dock -> {
                val sol = GridSolver.solve(
                    settings.dockCount * 2, 2, itemsOn(ItemInfo.CONTAINER_DOCK, 0, s), t.rect, s.dirX, 0, 2,
                )
                val occupant = host.layout?.items?.firstOrNull { it.inDock && it.rect.overlaps(t.rect) && it.id != s.item?.id }
                if (sol == null && occupant != null && s.item != null && !s.item.inDock && !s.item.inFolder) {
                    // Full dock, item from the workspace: after a 200 ms dwell they swap places (DESIGN 6).
                    s.outlined = dock
                    dock.outlineInvalid = false
                    dock.landingOutline = t.rect
                    s.swapId = occupant.id
                    s.pending = GridSolver.Solution(t.rect, emptyList())
                    dragLayer.postDelayed(dwellTask, Motion.DOCK_SWAP_DWELL_MS)
                } else {
                    show(s, dock, t.rect, sol)
                }
            }
            is Target.Zone -> {
                s.outlined = if (t.inDock) dock else workspace.pages.getOrNull(t.page)
                dragLayer.postDelayed(dwellTask, Motion.FOLDER_RING_DWELL_MS)
            }
            Target.OutsideFolder -> dragLayer.postDelayed(folderExitTask, Motion.FOLDER_EXIT_DWELL_MS)
            else -> Unit
        }
    }

    private fun show(s: Session, cell: CellLayout, rect: CellRect, sol: GridSolver.Solution?) {
        s.outlined = cell
        cell.outlineInvalid = sol == null
        cell.landingOutline = rect
        when {
            sol == null -> Unit
            sol.moves.isEmpty() -> s.solution = sol
            else -> {
                s.pending = sol
                dragLayer.postDelayed(dwellTask, Motion.REORDER_DWELL_MS)
            }
        }
    }

    /** Dwell elapsed: preview the pending solution, or show the folder ring (DESIGN 4). */
    private fun onDwell() {
        val s = session ?: return
        val t = s.target
        if (t is Target.Zone) {
            val cell = s.outlined ?: return
            val b = RectF()
            host.iconBoundsIn(cell, t.rect, t.inDock, b)
            cell.showFolderRing(b)
            s.zoneReady = true
            Haptics.tick(dragLayer)
            return
        }
        val sol = s.pending ?: return
        s.solution = sol
        val cell = s.outlined ?: return
        val reduced = Compat.reducedMotion(dragLayer.context)
        for (m in sol.moves) {
            val v = host.findView(m.id) ?: continue
            val lp = v.layoutParams as? CellLayout.LayoutParams ?: continue
            val tx = (m.rect.x - lp.x) * cell.unitWidth
            val ty = (m.rect.y - lp.y) * cell.unitHeight
            v.animate().translationX(tx).translationY(ty)
                .setDuration(if (reduced) 0 else Motion.REORDER_MS).setInterpolator(Motion.EASE_STD).start()
            s.previewed += v
        }
        Haptics.tick(dragLayer)
    }

    private fun revertPreview(s: Session) {
        for (v in s.previewed) {
            v.animate().translationX(0f).translationY(0f).setDuration(Motion.REORDER_RETURN_MS)
                .setInterpolator(Motion.EASE_STD).start()
        }
        s.previewed.clear()
    }

    // ---- page edges --------------------------------------------------------------------------------------------

    private fun updateEdge(s: Session, x: Float, t: Target) {
        val zone = dragLayer.dp(Motion.EDGE_ZONE_DP)
        val edge = when {
            t !is Target.Page && t !is Target.Zone -> 0
            x < zone -> -1
            x > dragLayer.width - zone -> 1
            else -> 0
        }
        if (edge == s.edge) return
        s.edge = edge
        dragLayer.edgeGlow = edge
        dragLayer.removeCallbacks(edgeTask)
        if (edge != 0) dragLayer.postDelayed(edgeTask, Motion.EDGE_FIRST_MS)
    }

    private fun onEdge() {
        val s = session ?: return
        if (s.edge == 0) return
        val next = workspace.currentPage + s.edge
        if (next < 0) return
        if (next >= workspace.pageCount) {
            // Dragging past the last page creates one, unless the last page is already empty.
            if (s.edge < 0 || workspace.pages.last().childCount == 0) return
            host.addEmptyPage()
        }
        setTarget(s, Target.None)
        workspace.snapToPage(next, animate = true)
        Haptics.tick(dragLayer)
        dragLayer.postDelayed(edgeTask, Motion.EDGE_REPEAT_MS)
    }

    // ---- drop --------------------------------------------------------------------------------------------------

    private fun incoming(s: Session): LauncherModel.Incoming? = when {
        s.item != null -> LauncherModel.Incoming.Existing(s.item.id)
        s.newItem is NewItem.App -> LauncherModel.Incoming.App(s.newItem.entry.key, s.newItem.entry.label)
        s.newItem is NewItem.Shortcut -> LauncherModel.Incoming.Shortcut(s.newItem.info)
        else -> null
    }

    private fun drop() {
        val s = session ?: return
        removeCallbacks()
        dragLayer.edgeGlow = 0
        val t = s.target
        Log.d(TAG, "drop moved=${s.moved} target=$t solution=${s.solution ?: s.pending} zone=${s.zoneReady}")
        when {
            !s.moved -> returnToOrigin(s)   // the long-press menu stays open
            t is Target.Bar && t.which == DropTargetBar.Target.REMOVE && s.item != null -> {
                revertPreview(s)
                s.view.animate().scaleX(0f).scaleY(0f).alpha(0f).setDuration(dev.oneform.launcher.ui.Motion.REMOVE_MS).withEndAction { finish(s) }.start()
                host.removeItem(s.item)
            }
            t is Target.Bar && t.which == DropTargetBar.Target.UNINSTALL && s.packageName != null -> {
                revertPreview(s)
                host.uninstall(s.packageName)
                returnToOrigin(s)
            }
            t is Target.Zone && s.zoneReady -> {
                val inc = incoming(s) ?: return returnToOrigin(s)
                host.commitFolderDrop(t.targetId, inc)
                val cell = s.outlined
                if (cell != null) flyInto(s, cell, t.rect, t.inDock, shrink = true) else finish(s)
                Haptics.confirm(dragLayer)
            }
            t is Target.Zone -> {
                // Released before the ring: an ordinary drop at that cell.
                val cell = s.outlined ?: return returnToOrigin(s)
                val container = if (t.inDock) ItemInfo.CONTAINER_DOCK else ItemInfo.CONTAINER_WORKSPACE
                val items = itemsOn(container, t.page, s)
                val sol = if (t.inDock) GridSolver.solve(host.settings.dockCount * 2, 2, items, t.rect, s.dirX, 0, 2)
                else GridSolver.solve(cell.cols * 2, cell.rows * 2, items, t.rect, s.dirX, s.dirY, host.settings.step)
                if (sol == null) returnToOrigin(s)
                else commit(s, if (t.inDock) Target.Dock(t.rect) else Target.Page(t.page, t.rect), sol)
            }
            t is Target.Rank -> {
                val inc = incoming(s) ?: return returnToOrigin(s)
                host.commitFolderReorder(inc, t.rank)
                s.view.animate().alpha(0f).scaleX(1f).scaleY(1f).setDuration(Motion.DROP_MS).withEndAction { finish(s) }.start()
                Haptics.confirm(dragLayer)
            }
            t is Target.Page || t is Target.Dock -> {
                val sol = s.solution ?: s.pending
                if (sol == null) {
                    Haptics.reject(dragLayer)
                    revertPreview(s)
                    returnToOrigin(s)
                } else {
                    commit(s, t, sol)
                }
            }
            else -> {
                revertPreview(s)
                returnToOrigin(s)
            }
        }
    }

    private fun commit(s: Session, t: Target, sol: GridSolver.Solution) {
        val inDock = t is Target.Dock
        val container = if (inDock) ItemInfo.CONTAINER_DOCK else ItemInfo.CONTAINER_WORKSPACE
        val page = (t as? Target.Page)?.page ?: 0
        val cell = if (inDock) dock else workspace.pages[page]
        val rect = sol.target
        val moves = ArrayList<ItemMove>()

        // Displaced items: final layout params now, previews cleared in the same frame (no jump).
        for (m in sol.moves) {
            val v = host.findView(m.id)
            if (v != null) {
                (v.layoutParams as? CellLayout.LayoutParams)?.let { it.x = m.rect.x; it.y = m.rect.y }
                v.animate().cancel()
                v.translationX = 0f
                v.translationY = 0f
                v.requestLayout()
            }
            moves += ItemMove(m.id, container, page, m.rect.x, m.rect.y)
        }
        s.previewed.clear()
        val item = s.item
        val y = if (inDock) 0 else rect.y
        if (s.swapId >= 0 && item != null) {
            // Dock swap: the occupant takes the dragged item's place on the workspace.
            host.findView(s.swapId)?.let { v ->
                (v.parent as? ViewGroup)?.removeView(v)
                workspace.pages.getOrNull(item.page)?.addView(v, CellLayout.LayoutParams(item.x, item.y, 2, 2))
            }
            moves += ItemMove(s.swapId, item.container, item.page, item.x, item.y)
        }
        when {
            item != null -> {
                moves += ItemMove(item.id, container, page, rect.x, y)
                s.source?.let { src ->
                    if (src is IconView && !item.inFolder) {
                        (src.parent as? ViewGroup)?.removeView(src)
                        cell.addView(src, CellLayout.LayoutParams(rect.x, y, rect.w, if (inDock) 2 else rect.h))
                    }
                }
                host.commitMoves(moves)
            }
            s.newItem is NewItem.App -> host.commitAdd(s.newItem.entry, container, page, rect.x, y, moves)
            s.newItem is NewItem.Shortcut -> host.commitAddShortcut(s.newItem.info, container, page, rect.x, y, moves)
            s.newItem is NewItem.Widget -> {
                if (moves.isNotEmpty()) host.commitMoves(moves)
                host.commitAddWidget(s.newItem.info, page, rect)
            }
        }
        flyInto(s, cell, rect, inDock, shrink = false)
        Haptics.confirm(dragLayer)
    }

    /** Fly to the landing spot and settle to full size (DESIGN 4 "Drop"), or shrink into a folder icon (200 ms). */
    private fun flyInto(s: Session, cell: CellLayout, rect: CellRect, inDock: Boolean, shrink: Boolean) {
        val dest = RectF()
        if (s.isWidget) {
            cell.cellBounds(rect, dest)
            val inset = dragLayer.dp(8f)
            dest.inset(inset, inset)
        } else {
            host.iconBoundsIn(cell, rect, inDock, dest)
        }
        dragLayer.mapFromDescendant(cell, dest)
        val sx = dest.width() / s.view.w * if (shrink) 0.4f else 1f
        val sy = dest.height() / s.view.h * if (shrink) 0.4f else 1f
        val reduced = Compat.reducedMotion(dragLayer.context)
        s.view.animate()
            .translationX(dest.left + (dest.width() - s.view.w) / 2f)
            .translationY(dest.top + (dest.height() - s.view.h) / 2f)
            .scaleX(if (s.isWidget) sx else sx).scaleY(if (s.isWidget) sy else sx).alpha(if (shrink) 0f else 1f)
            .setDuration(if (reduced) 0 else if (shrink) 200 else Motion.DROP_MS).setInterpolator(Motion.EASE_OUT)
            .withEndAction { finish(s) }
            .start()
    }

    private fun returnToOrigin(s: Session) {
        val src = s.source
        if (src == null || !src.isAttachedToWindow || (src.parent as? View)?.isShown != true) {
            s.view.animate().alpha(0f).setDuration(dev.oneform.launcher.ui.Motion.REMOVE_MS).withEndAction { finish(s) }.start()
            return
        }
        val dest = RectF()
        if (src is IconView) {
            val r = Rect()
            src.iconBounds(r)
            dest.set(r)
        } else {
            dest.set(0f, 0f, src.width.toFloat(), src.height.toFloat())
        }
        dragLayer.mapFromDescendant(src, dest)
        val reduced = Compat.reducedMotion(dragLayer.context)
        s.view.animate()
            .translationX(dest.left + (dest.width() - s.view.w) / 2f)
            .translationY(dest.top + (dest.height() - s.view.h) / 2f)
            .scaleX(dest.width() / s.view.w).scaleY(dest.height() / s.view.h)
            .setDuration(if (reduced) 0 else Motion.RETURN_MS).setInterpolator(Motion.EASE_STD)
            .withEndAction { finish(s) }
            .start()
    }

    private fun finish(s: Session) {
        if (session !== s) return
        session = null
        s.source?.visibility = View.VISIBLE
        dragLayer.removeView(s.view)
        s.outlined?.let { it.landingOutline = null; it.folderRing = null }
        dock.landingOutline = null
        dock.folderRing = null
        workspace.pages.forEach { it.landingOutline = null; it.folderRing = null }
        dragLayer.edgeGlow = 0
        bar.hide()
        host.onDragEnded()
    }

    private fun animateScale(v: View, scale: Float, ms: Long) {
        v.animate().scaleX(scale).scaleY(scale).setDuration(ms).setInterpolator(Motion.EASE_OUT).start()
    }

    private companion object {
        const val TAG = "OFDrag"
    }
}
