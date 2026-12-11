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
    // Phase 09 (DESIGN 2.2, 2.4, 12).
    /** "system", "circle", "squircle" or "rounded". */
    val iconShape: String = "system",
    /** Icon pack package; empty for system icons. */
    val iconPack: String = "",
    val themedIcons: Boolean = false,
    val lockHidden: Boolean = false,
    val includeHidden: Boolean = false,
    /** The in-app updater asks GitHub for a newer release (docs/RELEASE_PIPELINE.md). */
    val checkUpdates: Boolean = true,
    // Phase 10 (DESIGN 5, 11, 12).
    /** Notification badges: "off", "dots" or "counts". */
    val badges: String = "dots",
    /** Gesture actions ([dev.oneform.launcher.gestures.GestureAction] values). */
    val gestureUp: String = "drawer",
    val gestureDown: String = "notifications",
    val gestureDoubleTap: String = "none",
    val gesturePinch: String = "edit",
    /** Home pressed on the default page with nothing open: "none" keeps the default (nothing). */
    val gestureHome: String = "none",
    /** Newly installed apps (user-initiated installs) get an icon on home (PLAN question 6: off by default). */
    val addNewApps: Boolean = false,
    /** Layout lock (DESIGN 11): no drags, no edit mode, no removals until unlocked. */
    val lockLayout: Boolean = false,
) {
    /** Snapping step in units: half cells with subgrid positioning, whole cells without. */
    val step: Int get() = if (subgrid) 1 else 2

    /**
     * Every preference in a stable order with its typed value (`settings.json`, PLAN 08). Each key is one that
     * [Prefs.applyValue] reads back; `SettingsBackupTest` checks the round trip.
     */
    fun entries(): List<Pair<String, Any>> = listOf(
        "cols" to cols, "rows" to rows, "dockCount" to dockCount, "subgrid" to subgrid, "defaultPage" to defaultPage,
        "pageIndicator" to pageIndicator, "wallpaperScroll" to wallpaperScroll,
        "iconScale" to iconScale, "drawerIconScale" to drawerIconScale, "showLabels" to showLabels,
        "labelSizeSp" to labelSizeSp, "labelColor" to labelColor, "labelBacking" to labelBacking,
        "dockLabels" to dockLabels, "showSearchPill" to showSearchPill,
        "drawerColumns" to drawerColumns, "drawerSort" to drawerSort, "frequentRow" to frequentRow,
        "drawerKeyboard" to drawerKeyboard, "searchShortcuts" to searchShortcuts, "searchHandoff" to searchHandoff,
        "haptics" to haptics, "reduceMotion" to reduceMotion,
        "iconShape" to iconShape, "iconPack" to iconPack, "themedIcons" to themedIcons,
        "lockHidden" to lockHidden, "includeHidden" to includeHidden, "checkUpdates" to checkUpdates,
        "badges" to badges, "gestureUp" to gestureUp, "gestureDown" to gestureDown,
        "gestureDoubleTap" to gestureDoubleTap, "gesturePinch" to gesturePinch, "gestureHome" to gestureHome,
        "addNewApps" to addNewApps, "lockLayout" to lockLayout,
    )

    companion object {
        const val MIN_GRID = 3
        const val MAX_GRID = 12
    }
}

/** One `SharedPreferences` file. Credential-encrypted storage: read on the model thread after the unlock. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var layoutInitialized: Boolean
        get() = sp.getBoolean(KEY_INITIALIZED, false)
        set(value) = sp.edit().putBoolean(KEY_INITIALIZED, value).apply()

    /** Set by the backup agent after Android restored this app's data (R13); cleared by the model's next load. */
    var restorePending: Boolean
        get() = sp.getBoolean(KEY_RESTORE_PENDING, false)
        set(value) = sp.edit().putBoolean(KEY_RESTORE_PENDING, value).apply()

    /** Widget ids from APPWIDGET_HOST_RESTORED, "old:new,old:new", applied by the model (R13). */
    var widgetIdMap: String
        get() = sp.getString("widgetIdMap", "") ?: ""
        set(value) = sp.edit().putString("widgetIdMap", value).commit().let { }

    /** The last automatic backup: time and a hash of what it held (daily backups only when something changed). */
    var lastAutoBackup: Long
        get() = sp.getLong("lastAutoBackup", 0L)
        set(value) = sp.edit().putLong("lastAutoBackup", value).apply()
    var lastAutoHash: Int
        get() = sp.getInt("lastAutoHash", 0)
        set(value) = sp.edit().putInt("lastAutoHash", value).apply()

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
            iconShape = sp.getString("iconShape", d.iconShape)?.takeIf { it in SHAPES } ?: d.iconShape,
            iconPack = sp.getString("iconPack", d.iconPack) ?: d.iconPack,
            themedIcons = sp.getBoolean("themedIcons", d.themedIcons),
            lockHidden = sp.getBoolean("lockHidden", d.lockHidden),
            includeHidden = sp.getBoolean("includeHidden", d.includeHidden),
            checkUpdates = sp.getBoolean("checkUpdates", d.checkUpdates),
            badges = sp.getString("badges", d.badges)?.takeIf { it in BADGES } ?: d.badges,
            gestureUp = gesture(sp.getString("gestureUp", null), d.gestureUp),
            gestureDown = gesture(sp.getString("gestureDown", null), d.gestureDown),
            gestureDoubleTap = gesture(sp.getString("gestureDoubleTap", null), d.gestureDoubleTap),
            gesturePinch = gesture(sp.getString("gesturePinch", null), d.gesturePinch),
            gestureHome = gesture(sp.getString("gestureHome", null), d.gestureHome),
            addNewApps = sp.getBoolean("addNewApps", d.addNewApps),
            lockLayout = sp.getBoolean("lockLayout", d.lockLayout),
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
            .putString("iconShape", s.iconShape).putString("iconPack", s.iconPack).putBoolean("themedIcons", s.themedIcons)
            .putBoolean("lockHidden", s.lockHidden).putBoolean("includeHidden", s.includeHidden)
            .putBoolean("checkUpdates", s.checkUpdates)
            .putString("badges", s.badges)
            .putString("gestureUp", s.gestureUp).putString("gestureDown", s.gestureDown)
            .putString("gestureDoubleTap", s.gestureDoubleTap).putString("gesturePinch", s.gesturePinch)
            .putString("gestureHome", s.gestureHome)
            .putBoolean("addNewApps", s.addNewApps).putBoolean("lockLayout", s.lockLayout)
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
            "iconShape" -> if (value in SHAPES) s.copy(iconShape = value) else null
            "iconPack" -> s.copy(iconPack = value.trim())
            "themedIcons" -> s.copy(themedIcons = value.toBoolean())
            "lockHidden" -> s.copy(lockHidden = value.toBoolean())
            "includeHidden" -> s.copy(includeHidden = value.toBoolean())
            "checkUpdates" -> s.copy(checkUpdates = value.toBoolean())
            "badges" -> if (value in BADGES) s.copy(badges = value) else null
            "gestureUp" -> validGesture(value)?.let { s.copy(gestureUp = it) }
            "gestureDown" -> validGesture(value)?.let { s.copy(gestureDown = it) }
            "gestureDoubleTap" -> validGesture(value)?.let { s.copy(gestureDoubleTap = it) }
            "gesturePinch" -> validGesture(value)?.let { s.copy(gesturePinch = it) }
            "gestureHome" -> validGesture(value)?.let { s.copy(gestureHome = it) }
            "addNewApps" -> s.copy(addNewApps = value.toBoolean())
            "lockLayout" -> s.copy(lockLayout = value.toBoolean())
            else -> null
        }

        private fun validGesture(v: String): String? = v.trim().takeIf { dev.oneform.launcher.gestures.GestureAction.parse(it) != null }
        private fun gesture(v: String?, default: String): String = v?.let { validGesture(it) } ?: default

        private const val KEY_INITIALIZED = "layoutInitialized"
        const val FILE = "oneform"
        const val KEY_RESTORE_PENDING = "restorePending"
        private val SORTS = setOf("az", "used", "recent")
        private val LABEL_COLORS = setOf("auto", "light", "dark")
        private val BACKINGS = setOf("shadow", "pill", "none")
        private val SHAPES = setOf("system", "circle", "squircle", "rounded")
        private val BADGES = setOf("off", "dots", "counts")
    }
}
