package dev.oneform.launcher.gestures

import android.view.MotionEvent
import dev.oneform.launcher.ui.SystemInsets
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Decides once per touch stream what it is (DESIGN 5 "Conflicts and rules"): after [slopPx] of movement, horizontal
 * if |dx| > 1.5 |dy|, else vertical up or down. Streams that start inside the system gesture insets are [Decision.IGNORED]
 * and never claimed. Fed by `DragLayer.dispatchTouchEvent` before any child sees the event.
 */
class GestureRouter(private val slopPx: Float) {
    enum class Decision { NONE, IGNORED, HORIZONTAL, UP, DOWN }

    var decision = Decision.NONE
        private set
    var downX = 0f
        private set
    var downY = 0f
        private set

    var insets: SystemInsets = SystemInsets.NONE
    var width = 0
    var height = 0

    fun onTouchEvent(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                decision = if (inSystemGestureZone(ev.x, ev.y)) Decision.IGNORED else Decision.NONE
            }
            // A second finger (pinch) is never a page swipe or a drawer drag.
            MotionEvent.ACTION_POINTER_DOWN -> if (decision == Decision.NONE) decision = Decision.IGNORED
            MotionEvent.ACTION_MOVE -> if (decision == Decision.NONE) {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (hypot(dx, dy) >= slopPx) {
                    decision = when {
                        abs(dx) > 1.5f * abs(dy) -> Decision.HORIZONTAL
                        dy < 0 -> Decision.UP
                        else -> Decision.DOWN
                    }
                }
            }
        }
    }

    private fun inSystemGestureZone(x: Float, y: Float): Boolean =
        x < insets.gestureLeft || x > width - insets.gestureRight ||
            y > height - insets.gestureBottom || y < insets.gestureTop
}
