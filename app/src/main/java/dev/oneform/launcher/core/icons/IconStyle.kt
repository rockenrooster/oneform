package dev.oneform.launcher.core.icons

/**
 * Everything that decides how every icon looks (PLAN 09 T1). Part of each icon's cache version in `icons.db`, so a
 * change re-renders exactly the icons it affects and nothing else. Plain Kotlin (`IconKeyTest`).
 */
data class IconStyle(
    /** "system", "circle", "squircle" or "rounded". */
    val shape: String = SYSTEM,
    /** Icon pack package, or null for system icons. */
    val pack: String? = null,
    /** The pack's `lastUpdateTime`: an update of the pack re-renders. */
    val packVersion: Long = 0,
    val themed: Boolean = false,
    /** Themed plate and glyph colours (only part of the key when [themed]). */
    val plate: Int = 0,
    val glyph: Int = 0,
) {
    /** Short, stable text for the cache version. */
    val key: String
        get() = buildString {
            append(shape)
            if (pack != null) append("|p=").append(pack).append('@').append(packVersion)
            if (themed) append("|t=").append(Integer.toHexString(plate)).append('/').append(Integer.toHexString(glyph))
        }

    companion object {
        const val SYSTEM = "system"
        val SHAPES = listOf("system", "circle", "squircle", "rounded")

        /**
         * One icon's cache version: the app's update time, the size, the style, the user's icon override for it, and
         * the day of the month for pack calendar icons. Equal versions mean the stored bitmap is current.
         */
        fun version(appUpdate: Long, sizePx: Int, style: IconStyle, override: String?, calendarDay: Int?): String =
            buildString {
                append(appUpdate).append(':').append(sizePx).append(':').append(style.key)
                if (override != null) append("|o=").append(override)
                if (calendarDay != null) append("|d=").append(calendarDay)
            }
    }
}
