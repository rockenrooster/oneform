package dev.oneform.launcher.home

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewGroup
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The paged home screen (DESIGN 4 "Page swipe"): follows the finger, snaps with the `settle` spring, 30% resistance
 * past either end. Pages are [CellLayout]s, each as wide as this view.
 */
class Workspace(context: Context, private val router: GestureRouter) : ViewGroup(context) {
    val pages = ArrayList<CellLayout>()

    /** Called with the scroll position in pages (0 = first page) whenever it changes. */
    var onPagePosition: ((Float) -> Unit)? = null

    var currentPage = 0
        private set

    /** Long-press and tap on empty space (edit mode enters on the first, selection clears on the second). */
    var onEmptyLongPress: (() -> Unit)? = null
    var onEmptyTap: (() -> Unit)? = null

    /** A swipe that starts on a horizontally scrolling widget stays with the widget (DESIGN 5). */
    var horizontalBlocked: () -> Boolean = { false }
    private var emptyDown = false
    private val longPressTask = Runnable { emptyDown = false; onEmptyLongPress?.invoke() }

    private var tracking = false
    private var lastX = 0f
    private var startPage = 0
    private var velocity: VelocityTracker? = null
    private var spring: SpringAnimation? = null

    val pageCount get() = pages.size

    fun setPages(newPages: List<CellLayout>, keepPage: Int) {
        spring?.cancel()
        removeAllViews()
        pages.clear()
        pages.addAll(newPages)
        newPages.forEach { addView(it) }
        currentPage = keepPage.coerceIn(0, maxOf(0, pages.size - 1))
        post { scrollTo(currentPage * width, 0) }
    }

    /** Adds [page] at the end without moving the current scroll position. */
    fun addPage(page: CellLayout) {
        pages += page
        addView(page)
    }

    fun removeLastPage() {
        if (pages.size <= 1) return
        removeView(pages.removeAt(pages.size - 1))
        if (currentPage >= pages.size) snapToPage(pages.size - 1, animate = true)
    }

    fun snapToPage(page: Int, animate: Boolean, velocityX: Float = 0f) {
        val target = page.coerceIn(0, maxOf(0, pageCount - 1))
        currentPage = target
        val dest = (target * width).toFloat()
        spring?.cancel()
        if (!animate || width == 0) {
            scrollTo(dest.roundToInt(), 0)
            return
        }
        spring = SpringAnimation(this, SCROLL_X, dest).apply {
            spring.stiffness = Motion.SETTLE_STIFFNESS
            spring.dampingRatio = Motion.SETTLE_DAMPING
            setStartVelocity(-velocityX)
            setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_PIXELS)
            start()
        }
    }

    override fun shouldDelayChildPressedState() = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (page in pages) page.measure(cw, ch)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        pages.forEachIndexed { i, page -> page.layout(i * w, 0, i * w + w, b - t) }
        if (changed && spring?.isRunning != true) scrollTo(currentPage * w, 0)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) onPagePosition?.invoke(l.toFloat() / width)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        trackVelocity(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            lastX = ev.x
            // A touch on a moving page catches it.
            if (spring?.isRunning == true) {
                spring?.cancel()
                beginTracking(ev)
                return true
            }
        }
        if (!tracking && router.decision == GestureRouter.Decision.HORIZONTAL && !horizontalBlocked()) {
            beginTracking(ev)
            return true
        }
        return tracking
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        trackVelocity(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = ev.x
                emptyDown = true
                postDelayed(longPressTask, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                return true   // empty space: keep the stream so a swipe can page
            }
            MotionEvent.ACTION_MOVE -> {
                if (router.decision != GestureRouter.Decision.NONE) cancelEmptyPress()
                if (!tracking && router.decision == GestureRouter.Decision.HORIZONTAL) beginTracking(ev)
                if (tracking) {
                    val dx = lastX - ev.x
                    lastX = ev.x
                    val max = maxOf(0, pageCount - 1) * width
                    val overscrolled = scrollX < 0 || scrollX > max
                    val step = if (overscrolled) dx * Motion.PAGE_OVERSCROLL_RESISTANCE else dx
                    scrollTo((scrollX + step).roundToInt().coerceIn(-width / 3, max + width / 3), 0)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (emptyDown && !tracking && router.decision == GestureRouter.Decision.NONE) onEmptyTap?.invoke()
                cancelEmptyPress()
                if (tracking) endTracking(cancelled = false)
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelEmptyPress()
                if (tracking) endTracking(cancelled = true)
            }
        }
        return true
    }

    private fun cancelEmptyPress() {
        emptyDown = false
        removeCallbacks(longPressTask)
    }

    private fun beginTracking(ev: MotionEvent) {
        tracking = true
        startPage = currentPage
        lastX = ev.x
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun endTracking(cancelled: Boolean) {
        tracking = false
        val vt = velocity
        vt?.computeCurrentVelocity(1000)
        val vx = vt?.xVelocity ?: 0f
        val fling = dp(Motion.PAGE_FLING_DP_S)
        val target = when {
            cancelled -> (scrollX.toFloat() / width).roundToInt()
            vx < -fling -> startPage + 1
            vx > fling -> startPage - 1
            else -> (scrollX.toFloat() / width).roundToInt()
        }
        snapToPage(target, animate = true, velocityX = if (abs(vx) > fling) vx else 0f)
        velocity?.recycle()
        velocity = null
    }

    private fun trackVelocity(ev: MotionEvent) {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            velocity?.recycle()
            velocity = VelocityTracker.obtain()
        }
        velocity?.addMovement(ev)
    }

    private companion object {
        val SCROLL_X = object : FloatPropertyCompat<Workspace>("scrollX") {
            override fun getValue(view: Workspace) = view.scrollX.toFloat()
            override fun setValue(view: Workspace, value: Float) = view.scrollTo(value.roundToInt(), 0)
        }
    }
}
