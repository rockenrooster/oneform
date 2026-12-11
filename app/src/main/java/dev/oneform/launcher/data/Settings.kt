package dev.oneform.launcher.data

import android.content.Context
import android.content.SharedPreferences
import dev.oneform.launcher.ui.TypeScale

/**
 * Every preference as one immutable snapshot (PLAN 6.2): a change replaces the whole object. Grid sizes are in
 * cells; item coordinates in the database are units (2 per cell).
 */
data class Settings(
    val cols: Int = 5,
    val rows: Int = 6,
    val dockCount: Int = 5,
    val iconScale: Float = 1f,
    val labelSizeSp: Float = TypeScale.LABEL_ICON,
    val showLabels: Boolean = true,
    val subgrid: Boolean = false,
    val defaultPage: Int = 0,
    val showSearchPill: Boolean = true,
    val dockLabels: Boolean = false,
    /** Drawer (DESIGN 8): "az", "used" or "recent". */
    val drawerSort: String = "az",
    val frequentRow: Boolean = true,
    val drawerKeyboard: Boolean = false,
    // Phase 07 (DESIGN 12).
    val pageIndicator: Boolean = true,
    val wallpaperScroll: Boolean = false,
    /** Drawer columns; 0 = automatic (5, or 7 on wide screens). */
    val drawerColumns: Int = 0,
    val drawerIconScale: Float = 1f,
    /** DESIGN 2.6: "auto", "light" or "dark". */
    val labelColor: String = "auto",
    /** DESIGN 2.6: "shadow", "pill" or "none". */
    val labelBacking: String = "shadow",
    val searchShortcuts: Boolean = true,
    val searchHandoff: Boolean = true,
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
) {
    /** Snapping step in units: half cells with subgrid positioning, whole cells without. */
    val step: Int get() = if (subgrid) 1 else 2

    companion object {
        const val MIN_GRID = 3
        const val MAX_GRID = 12
    }
}

/** One `SharedPreferences` file. Credential-encrypted storage: read on the model thread after the unlock. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("oneform", Context.MODE_PRIVATE)

    var layoutInitialized: Boolean
        get() = sp.getBoolean(KEY_INITIALIZED, false)
        set(value) = sp.edit().putBoolean(KEY_INITIALIZED, value).apply()

    fun load(): Settings {
        val d = Settings()
        return Settings(
            cols = sp.getInt("cols", d.cols).coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
            rows = sp.getInt("rows", d.rows).coerceIn(Settings.MIN_GRID, Settings.MAX_GRID),
            dockCount = sp.getInt("dockCount", d.dockCount).coerceIn(0, 10),
            iconScale = sp.getFloat("iconScale", d.iconScale).coerceIn(0.6f, 1.3f),
            labelSizeSp = sp.getFloat("labelSizeSp", d.labelSizeSp).coerceIn(10f, 15f),
            showLabels = sp.getBoolean("showLabels", d.showLabels),
            subgrid = sp.getBoolean("subgrid", d.subgrid),
            defaultPage = sp.getInt("defaultPage", d.defaultPage).coerceAtLeast(0),
            showSearchPill = sp.getBoolean("showSearchPill", d.showSearchPill),
            dockLabels = sp.getBoolean("dockLabels", d.dockLabels),
            drawerSort = sp.getString("drawerSort", d.drawerSort)?.takeIf { it in SORTS } ?: d.drawerSort,
            frequentRow = sp.getBoolean("frequentRow", d.frequentRow),
            drawerKeyboard = sp.getBoolean("drawerKeyboard", d.drawerKeyboard),
            pageIndicator = sp.getBoolean("pageIndicator", d.pageIndicator),
            wallpaperScroll = sp.getBoolean("wallpaperScroll", d.wallpaperScroll),
            drawerColumns = sp.getInt("drawerColumns", d.drawerColumns).let { if (it == 0) 0 else it.coerceIn(3, 8) },
            drawerIconScale = sp.getFloat("drawerIconScale", d.drawerIconScale).coerceIn(0.6f, 1.3f),
            labelColor = sp.getString("labelColor", d.labelColor)?.takeIf { it in LABEL_COLORS } ?: d.labelColor,
            labelBacking = sp.getString("labelBacking", d.labelBacking)?.takeIf { it in BACKINGS } ?: d.labelBacking,
            searchShortcuts = sp.getBoolean("searchShortcuts", d.searchShortcuts),
            searchHandoff = sp.getBoolean("searchHandoff", d.searchHandoff),
            haptics = sp.getBoolean("haptics", d.haptics),
            reduceMotion = sp.getBoolean("reduceMotion", d.reduceMotion),
        )
    }

    fun save(s: Settings) {
        sp.edit()
            .putInt("cols", s.cols).putInt("rows", s.rows).putInt("dockCount", s.dockCount)
            .putFloat("iconScale", s.iconScale).putFloat("labelSizeSp", s.labelSizeSp)
            .putBoolean("showLabels", s.showLabels).putBoolean("subgrid", s.subgrid)
            .putInt("defaultPage", s.defaultPage).putBoolean("showSearchPill", s.showSearchPill)
            .putBoolean("dockLabels", s.dockLabels)
            .putString("drawerSort", s.drawerSort).putBoolean("frequentRow", s.frequentRow)
            .putBoolean("drawerKeyboard", s.drawerKeyboard)
            .putBoolean("pageIndicator", s.pageIndicator).putBoolean("wallpaperScroll", s.wallpaperScroll)
            .putInt("drawerColumns", s.drawerColumns).putFloat("drawerIconScale", s.drawerIconScale)
            .putString("labelColor", s.labelColor).putString("labelBacking", s.labelBacking)
            .putBoolean("searchShortcuts", s.searchShortcuts).putBoolean("searchHandoff", s.searchHandoff)
            .putBoolean("haptics", s.haptics).putBoolean("reduceMotion", s.reduceMotion)
            .apply()
    }

    /** Applies one key from text (debug `set` command, backup import). Unknown keys return null. */
    fun withValue(s: Settings, key: String, value: String): Settings? = applyValue(s, key, value)

    companion object {
        /** Pure: [s] with one key set from text, or null for unknown keys and bad values. */
        fun applyValue(s: Settings, key: String, value: String): Settings? = runCatching { valueOf(s, key, value) }.getOrNull()

        private fun valueOf(s: Settings, key: String, value: String): Settings? = when (key) {
            "cols" -> s.copy(cols = value.toInt().coerceIn(Settings.MIN_GRID, Settings.MAX_GRID))
            "rows" -> s.copy(rows = value.toInt().coerceIn(Settings.MIN_GRID, Settings.MAX_GRID))
            "dockCount" -> s.copy(dockCount = value.toInt().coerceIn(0, 10))
            "iconScale" -> s.copy(iconScale = value.toFloat().coerceIn(0.6f, 1.3f))
            "labelSizeSp" -> s.copy(labelSizeSp = value.toFloat().coerceIn(10f, 15f))
            "showLabels" -> s.copy(showLabels = value.toBoolean())
            "subgrid" -> s.copy(subgrid = value.toBoolean())
            "defaultPage" -> s.copy(defaultPage = value.toInt().coerceAtLeast(0))
            "showSearchPill" -> s.copy(showSearchPill = value.toBoolean())
            "dockLabels" -> s.copy(dockLabels = value.toBoolean())
            "drawerSort" -> if (value in SORTS) s.copy(drawerSort = value) else null
            "frequentRow" -> s.copy(frequentRow = value.toBoolean())
            "drawerKeyboard" -> s.copy(drawerKeyboard = value.toBoolean())
            "pageIndicator" -> s.copy(pageIndicator = value.toBoolean())
            "wallpaperScroll" -> s.copy(wallpaperScroll = value.toBoolean())
            "drawerColumns" -> s.copy(drawerColumns = value.toInt().let { if (it == 0) 0 else it.coerceIn(3, 8) })
            "drawerIconScale" -> s.copy(drawerIconScale = value.toFloat().coerceIn(0.6f, 1.3f))
            "labelColor" -> if (value in LABEL_COLORS) s.copy(labelColor = value) else null
            "labelBacking" -> if (value in BACKINGS) s.copy(labelBacking = value) else null
            "searchShortcuts" -> s.copy(searchShortcuts = value.toBoolean())
            "searchHandoff" -> s.copy(searchHandoff = value.toBoolean())
            "haptics" -> s.copy(haptics = value.toBoolean())
            "reduceMotion" -> s.copy(reduceMotion = value.toBoolean())
            else -> null
        }

        private const val KEY_INITIALIZED = "layoutInitialized"
        private val SORTS = setOf("az", "used", "recent")
        private val LABEL_COLORS = setOf("auto", "light", "dark")
        private val BACKINGS = setOf("shadow", "pill", "none")
    }
}
