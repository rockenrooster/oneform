package dev.oneform.launcher.ui

import android.os.Build
import android.view.WindowInsets

/**
 * The window's system insets, applied by hand (edge-to-edge). [left]..[bottom] are system bars plus the display
 * cut-out; the gesture insets are where the system's back and home gestures start: OneForm never claims a touch
 * that begins there (DESIGN 5).
 */
data class SystemInsets(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val gestureLeft: Int,
    val gestureTop: Int,
    val gestureRight: Int,
    val gestureBottom: Int,
    val ime: Int,
) {
    companion object {
        val NONE = SystemInsets(0, 0, 0, 0, 0, 0, 0, 0, 0)

        fun from(insets: WindowInsets): SystemInsets =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val g = insets.getInsets(WindowInsets.Type.systemGestures())
                val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                SystemInsets(bars.left, bars.top, bars.right, bars.bottom, g.left, g.top, g.right, g.bottom, ime)
            } else {
                @Suppress("DEPRECATION")
                val g = insets.systemGestureInsets
                @Suppress("DEPRECATION")
                SystemInsets(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
                    g.left, g.top, g.right, g.bottom, 0,
                )
            }
    }
}
