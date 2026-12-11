package dev.oneform.launcher.home

import android.content.Context
import android.view.MotionEvent
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.dp

/**
 * The root view (PLAN 6.1): hosts the home content, the drawer and (from phase 03) the dragged item, and owns touch
 * routing. Every event goes through [router] before any child sees it; [touchHandler] (the state controller) may
 * claim a stream for the drawer.
 */
class DragLayer(context: Context) : FrameLayout(context) {
    interface TouchHandler {
        fun onInterceptTouch(ev: MotionEvent): Boolean
        fun onTouch(ev: MotionEvent): Boolean
    }

    val router = GestureRouter(dp(Dimens.TOUCH_SLOP))
    var touchHandler: TouchHandler? = null
    var insets: SystemInsets = SystemInsets.NONE
        private set
    var onInsetsChanged: ((SystemInsets) -> Unit)? = null

    init {
        // The window is edge-to-edge; insets are applied by hand.
        fitsSystemWindows = false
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
        router.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        touchHandler?.onInterceptTouch(ev) ?: false

    override fun onTouchEvent(ev: MotionEvent): Boolean =
        touchHandler?.onTouch(ev) ?: (ev.actionMasked == MotionEvent.ACTION_DOWN)

    override fun shouldDelayChildPressedState() = false
}
