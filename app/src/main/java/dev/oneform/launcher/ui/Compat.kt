package dev.oneform.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.Window
import android.view.WindowInsetsController

/** Every SDK_INT branch that is not local to one class lives here (PLAN 10). */
object Compat {
    /** Edge-to-edge: OneForm lays out under the system bars and applies insets itself. */
    fun edgeToEdge(window: Window) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Dark status and navigation bar icons when [light] (light content behind them). */
    fun setLightSystemBars(window: Window, light: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            val decor = window.decorView
            @Suppress("DEPRECATION")
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = if (light) decor.systemUiVisibility or flags
            else decor.systemUiVisibility and flags.inv()
        }
    }

    /** Reduced motion (DESIGN 4): animator duration scale 0, or the "remove animations" accessibility setting. */
    /** Settings > System > Reduce motion. */
    @Volatile var reduceMotionSetting = false

    fun reducedMotion(context: Context): Boolean {
        if (reduceMotionSetting || !ValueAnimator.areAnimatorsEnabled()) return true
        return Settings.Global.getFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
    }
}
