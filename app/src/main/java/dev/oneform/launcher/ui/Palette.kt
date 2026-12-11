package dev.oneform.launcher.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.annotation.ColorInt

/**
 * Colour tokens (DESIGN 2.4): the system's dynamic palette on API 31+, otherwise the "Harbor" fallback. Light or
 * dark follows the system setting. Immutable: [resolve] again after a configuration or wallpaper change.
 */
class Palette(
    val dark: Boolean,
    @ColorInt val accent: Int,
    @ColorInt val onAccent: Int,
    @ColorInt val accentContainer: Int,
    @ColorInt val onAccentContainer: Int,
    @ColorInt val surface: Int,
    @ColorInt val surfaceContainer: Int,
    @ColorInt val surfaceContainerHigh: Int,
    @ColorInt val onSurface: Int,
    @ColorInt val onSurfaceVariant: Int,
    @ColorInt val outline: Int,
    @ColorInt val outlineVariant: Int,
    @ColorInt val danger: Int,
    @ColorInt val onDanger: Int,
) {
    /** Drawer sheet: surface at 92% (light) or 88% (dark) (DESIGN 2.5). */
    @ColorInt val drawerSheet: Int = withAlpha(surface, if (dark) 0.88f else 0.92f)

    companion object {
        fun isNight(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        fun resolve(context: Context, dynamic: Boolean = true): Palette {
            val dark = isNight(context)
            return if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamic(context, dark)
            else harbor(dark)
        }

        private fun dynamic(context: Context, dark: Boolean): Palette {
            fun c(id: Int) = context.getColor(id)
            return if (!dark) Palette(
                dark = false,
                accent = c(android.R.color.system_accent1_600),
                onAccent = c(android.R.color.system_accent1_0),
                accentContainer = c(android.R.color.system_accent1_100),
                onAccentContainer = c(android.R.color.system_accent1_900),
                surface = c(android.R.color.system_neutral1_10),
                surfaceContainer = c(android.R.color.system_neutral1_50),
                surfaceContainerHigh = c(android.R.color.system_neutral1_100),
                onSurface = c(android.R.color.system_neutral1_900),
                onSurfaceVariant = c(android.R.color.system_neutral2_700),
                outline = c(android.R.color.system_neutral2_500),
                outlineVariant = c(android.R.color.system_neutral2_200),
                danger = 0xFFB3261E.toInt(), onDanger = Color.WHITE,
            ) else Palette(
                dark = true,
                accent = c(android.R.color.system_accent1_200),
                onAccent = c(android.R.color.system_accent1_800),
                accentContainer = c(android.R.color.system_accent1_700),
                onAccentContainer = c(android.R.color.system_accent1_100),
                surface = c(android.R.color.system_neutral1_900),
                surfaceContainer = c(android.R.color.system_neutral1_800),
                surfaceContainerHigh = c(android.R.color.system_neutral1_700),
                onSurface = c(android.R.color.system_neutral1_50),
                onSurfaceVariant = c(android.R.color.system_neutral2_200),
                outline = c(android.R.color.system_neutral2_400),
                outlineVariant = c(android.R.color.system_neutral2_700),
                danger = 0xFFFFB4AB.toInt(), onDanger = 0xFF690005.toInt(),
            )
        }

        fun harbor(dark: Boolean): Palette = if (!dark) Palette(
            dark = false,
            accent = 0xFF0B6B60.toInt(), onAccent = 0xFFFFFFFF.toInt(),
            accentContainer = 0xFFBDEBE2.toInt(), onAccentContainer = 0xFF00201C.toInt(),
            surface = 0xFFF7FAF9.toInt(), surfaceContainer = 0xFFECF1EF.toInt(),
            surfaceContainerHigh = 0xFFE0E7E4.toInt(),
            onSurface = 0xFF171D1B.toInt(), onSurfaceVariant = 0xFF404946.toInt(),
            outline = 0xFF707975.toInt(), outlineVariant = 0xFFBFC9C5.toInt(),
            danger = 0xFFB3261E.toInt(), onDanger = 0xFFFFFFFF.toInt(),
        ) else Palette(
            dark = true,
            accent = 0xFF86D6C8.toInt(), onAccent = 0xFF003730.toInt(),
            accentContainer = 0xFF00504A.toInt(), onAccentContainer = 0xFFA2F2E4.toInt(),
            surface = 0xFF101413.toInt(), surfaceContainer = 0xFF1B211F.toInt(),
            surfaceContainerHigh = 0xFF262B2A.toInt(),
            onSurface = 0xFFE0E3E1.toInt(), onSurfaceVariant = 0xFFBFC9C5.toInt(),
            outline = 0xFF89938F.toInt(), outlineVariant = 0xFF404946.toInt(),
            danger = 0xFFFFB4AB.toInt(), onDanger = 0xFF690005.toInt(),
        )

        @ColorInt
        fun withAlpha(@ColorInt color: Int, alpha: Float): Int =
            (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24)
    }
}
