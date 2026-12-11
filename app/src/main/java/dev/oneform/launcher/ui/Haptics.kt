package dev.oneform.launcher.ui

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * The haptics table of DESIGN 6. One switch ([enabled], Settings > System); the system haptics setting is respected
 * because no flag overrides it.
 */
object Haptics {
    @Volatile var enabled = true
    private var lastTick = 0L

    fun longPress(v: View) = perform(v, HapticFeedbackConstants.LONG_PRESS)

    /** Snaps, reorder previews, folder rings, fast-scroller letters: at most one per 30 ms. */
    fun tick(v: View) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTick < 30) return
        lastTick = now
        perform(v, HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirm(v: View) = perform(
        v,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY,
    )

    fun reject(v: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) perform(v, HapticFeedbackConstants.REJECT)
    }

    private fun perform(v: View, constant: Int) {
        if (enabled) v.performHapticFeedback(constant)
    }
}
