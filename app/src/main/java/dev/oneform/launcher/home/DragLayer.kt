package dev.oneform.launcher.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.dp

/**
 * The root view (PLAN 6.1): hosts the home content, the drawer, the drop-target bar, the dragged item and the
 * snackbar, and owns touch routing. Every event goes through [router] before any child sees it. While a drag runs,
 * [dragHandler] gets every event; otherwise [touchHandler] (the state controller) may claim a stream for the drawer.
 */
class DragLayer(context: Context) : FrameLayout(context) {
    interface TouchHandler {
        fun onInterceptTouch(ev: MotionEvent): Boolean
        fun onTouch(ev: MotionEvent): Boolean
    }

    interface DragHandler {
        val isDragging: Boolean
        fun onDragTouch(ev: MotionEvent)
    }

    val router = GestureRouter(dp(Dimens.TOUCH_SLOP))
    var touchHandler: TouchHandler? = null
    var dragHandler: DragHandler? = null
    var insets: SystemInsets = SystemInsets.NONE
        private set
    var onInsetsChanged: ((SystemInsets) -> Unit)? = null

    /** A touch outside an open menu closes it and is not passed on (the whole stream is swallowed). */
    var onOutsideDown: ((MotionEvent) -> Boolean)? = null
    private var swallowing = false

    /**
     * Set after a long-press that may not start a drag (layout locked, private-space app): called once when that
     * finger moves past the slop, then cleared; also cleared when the finger lifts (DESIGN 11 "a drag attempt").
     */
    var moveWatcher: (() -> Unit)? = null

    /**
     * A long-press in this touch stream opened a menu without a drag (layout locked, private-space app): the rest of
     * the stream is not a home gesture (no drawer, no swipe-down action). Reset at the next ACTION_DOWN.
     */
    var streamClaimed = false

    /** Edit mode starts drags on movement (DESIGN 6); returns true when it started one from [MotionEvent]. */
    var editDragStarter: ((MotionEvent) -> Boolean)? = null

    /** Pinch in (DESIGN 5): fired once per gesture when the fingers close to 80% of their starting span. */
    var onPinchIn: (() -> Unit)? = null
    private var pinchFired = false
    private val scaleDetector = android.view.ScaleGestureDetector(context,
        object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private var start = 0f
            override fun onScaleBegin(d: android.view.ScaleGestureDetector): Boolean {
                start = d.currentSpan
                pinchFired = false
                return true
            }
            override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                if (!pinchFired && start > 0f && d.currentSpan / start < 0.8f) {
                    pinchFired = true
                    onPinchIn?.invoke()
                }
                return false
            }
        })

    /** Last touch position in this view's coordinates (drag starts from a long-press). */
    var lastX = 0f
        private set
    var lastY = 0f
        private set

    /** Page-edge glow during a drag (DESIGN 4 "Page-edge scroll"): -1 left, 1 right, 0 none. */
    var edgeGlow = 0
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        // The window is edge-to-edge; insets are applied by hand.
        fitsSystemWindows = false
        setWillNotDraw(false)
    }

    override fun onApplyWindowInsets(windowInsets: WindowInsets): WindowInsets {
        val next = SystemInsets.from(windowInsets)
        if (next != insets) {
            insets = next
            router.insets = next
            onInsetsChanged?.invoke(next)
        }
        return windowInsets
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        router.width = w
        router.height = h
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) swallowing = onOutsideDown?.invoke(ev) == true
        if (swallowing) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) swallowing = false
            return true
        }
        router.onTouchEvent(ev)
        lastX = ev.x
        lastY = ev.y
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) streamClaimed = false
        moveWatcher?.let { w ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (router.decision != GestureRouter.Decision.NONE) {
                    moveWatcher = null
                    w()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> moveWatcher = null
            }
        }
        if (dragHandler?.isDragging != true && onPinchIn != null) scaleDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val drag = dragHandler
        if (drag != null && drag.isDragging) {
            // The event that starts the interception reaches no onTouchEvent: hand it over here, or a long-press
            // released without moving would leave the drag open (the UP would be lost).
            drag.onDragTouch(ev)
            return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && editDragStarter?.invoke(ev) == true) return true
        return touchHandler?.onInterceptTouch(ev) ?: false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val drag = dragHandler
        if (drag != null && drag.isDragging) {
            drag.onDragTouch(ev)
            return true
        }
        return touchHandler?.onTouch(ev) ?: (ev.actionMasked == MotionEvent.ACTION_DOWN)
    }

    override fun shouldDelayChildPressedState() = false

    private var glowKey = 0

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (edgeGlow != 0) {
            val w = dp(24f)
            val x0 = if (edgeGlow < 0) 0f else width - w
            val inner = if (edgeGlow < 0) w else width - w
            val outer = if (edgeGlow < 0) 0f else width.toFloat()
            // One gradient per side and width, not one per frame of the drag (efficiency review).
            val key = edgeGlow * 100_000 + width
            if (key != glowKey) {
                glowKey = key
                glowPaint.shader = LinearGradient(outer, 0f, inner, 0f, 0x55FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(x0, 0f, x0 + w, height.toFloat(), glowPaint)
        }
    }

    // ---- coordinate mapping (transform-aware: edit mode scales the pages) ---------------------------------------

    /** Maps [pt] from this view's coordinates into [descendant]'s. */
    fun mapToDescendant(descendant: View, pt: FloatArray) {
        val chain = ArrayList<View>()
        var v: View = descendant
        while (v !== this) {
            chain += v
            v = v.parent as? View ?: return
        }
        val inv = Matrix()
        for (i in chain.indices.reversed()) {
            val c = chain[i]
            val parent = c.parent as View
            pt[0] += parent.scrollX - c.left
            pt[1] += parent.scrollY - c.top
            if (!c.matrix.isIdentity) {
                c.matrix.invert(inv)
                inv.mapPoints(pt)
            }
        }
    }

    /** Maps [rect] from [descendant]'s coordinates into this view's. */
    fun mapFromDescendant(descendant: View, rect: RectF) {
        var v: View = descendant
        while (v !== this) {
            if (!v.matrix.isIdentity) v.matrix.mapRect(rect)
            val parent = v.parent as? View ?: return
            rect.offset((v.left - parent.scrollX).toFloat(), (v.top - parent.scrollY).toFloat())
            v = parent
        }
    }
}
