package dev.oneform.launcher.home

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Label colour "Auto" (DESIGN 2.6): dark labels and status-bar icons when the wallpaper reports
 * `HINT_SUPPORTS_DARK_TEXT` (API 31+); white below that. Read off the main thread; [onChange] runs on main.
 */
class WallpaperHints(context: Context, private val background: Handler, private val onChange: (Boolean) -> Unit) {
    private val manager = WallpaperManager.getInstance(context)
    private val main = Handler(Looper.getMainLooper())
    var darkText = false
        private set

    private val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) publish(supportsDarkText(colors))
    }

    fun start() {
        background.post { publish(supportsDarkText(runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull())) }
        manager.addOnColorsChangedListener(listener, main)
    }

    fun stop() {
        manager.removeOnColorsChangedListener(listener)
    }

    private fun publish(dark: Boolean) {
        main.post {
            if (dark != darkText) {
                darkText = dark
                onChange(dark)
            }
        }
    }

    private fun supportsDarkText(colors: WallpaperColors?): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && colors != null &&
            (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
}
