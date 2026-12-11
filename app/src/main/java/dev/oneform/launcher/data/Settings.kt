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
    // RC (owner: "all the missing features"; DESIGN 12 rows that were "later", the prompt's "spacing").
    /** Space at the sides of the home grid: "none" 0, "small" 4, "normal" 8 (DESIGN 2.3), "large" 16 dp. */
    val sideMargin: String = "normal",
    /** Extra space above and below the home grid: "none" 0, "small" 8, "medium" 16, "large" 32 dp. */
    val verticalMargin: String = "none",
    /** Icon label lines on home and in folders: 1 or 2. */
    val labelLines: Int = 1,
    /** Dock background (DESIGN 2.3): "none" or "pill" (surface at 24%). */
    val dockBackground: String = "none",
    /** Drawer background opacity 0.5..1; negative: the theme default (DESIGN 2.5: 92% light, 88% dark). */
    val drawerOpacity: Float = -1f,
    /** Folder icon preview: "grid" (2 x 2) or "stack". */
    val folderPreview: String = "grid",
    /** Columns in an open folder: 3 to 5 (DESIGN 2.3: 4). */
    val folderColumns: Int = 4,
    /** The folder icon's plate (DESIGN 2.3: surface at 72%): "plate" or "none". */
    val folderBackground: String = "plate",
    /** Search (DESIGN 8 "What to search"): contacts (needs the contacts permission), Android settings, a calculator. */
    val searchContacts: Boolean = false,
    val searchSettings: Boolean = true,
    val searchCalculator: Boolean = true,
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
        "sideMargin" to sideMargin, "verticalMargin" to verticalMargin, "labelLines" to labelLines,
        "dockBackground" to dockBackground, "drawerOpacity" to drawerOpacity,
        "folderPreview" to folderPreview, "folderColumns" to folderColumns, "folderBackground" to folderBackground,
        "searchContacts" to searchContacts, "searchSettings" to searchSettings, "searchCalculator" to searchCalculator,
    )

    /** DESIGN 2.3 side padding by [sideMargin], in dp. */
    val sideMarginDp: Float get() = when (sideMargin) { "none" -> 0f; "small" -> 4f; "large" -> 16f; else -> 8f }

    /** Extra space above and below the grid by [verticalMargin], in dp. */
    val verticalMarginDp: Float get() = when (verticalMargin) { "small" -> 8f; "medium" -> 16f; "large" -> 32f; else -> 0f }

    companion object {
        const val MIN_GRID = 3
        const val MAX_GRID = 12
    }
}

/** One `SharedPreferences` file. Credential-encrypted storage: read on the model thread after the unlock. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun has(key: String): Boolean = sp.contains(key)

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

    /**
     * Every preference from [Settings.entries]: each stored key is parsed through [applyValue], which validates and
     * clamps it, so a damaged or out-of-range value falls back to the default. Keys never stored keep their default.
     */
    fun load(): Settings {
        var s = Settings()
        for ((key, default) in s.entries()) {
            if (!sp.contains(key)) continue
            val text = runCatching {
                when (default) {
                    is Int -> sp.getInt(key, default).toString()
                    is Float -> sp.getFloat(key, default).toString()
                    is Boolean -> sp.getBoolean(key, default).toString()
                    else -> sp.getString(key, default.toString())
                }
            }.getOrNull() ?: continue
            applyValue(s, key, text)?.let { s = it }
        }
        return s
    }

    /** [now]: written before returning (model thread only), for values that must match a database change just made. */
    fun save(s: Settings, now: Boolean = false) {
        val e = sp.edit()
        for ((key, value) in s.entries()) when (value) {
            is Int -> e.putInt(key, value)
            is Float -> e.putFloat(key, value)
            is Boolean -> e.putBoolean(key, value)
            else -> e.putString(key, value.toString())
        }
        if (now) e.commit() else e.apply()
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
            "sideMargin" -> if (value in SIDE_MARGINS) s.copy(sideMargin = value) else null
            "verticalMargin" -> if (value in VERTICAL_MARGINS) s.copy(verticalMargin = value) else null
            "labelLines" -> s.copy(labelLines = value.toInt().coerceIn(1, 2))
            "dockBackground" -> if (value in DOCK_BACKGROUNDS) s.copy(dockBackground = value) else null
            "drawerOpacity" -> s.copy(drawerOpacity = value.toFloat().let { if (it < 0f) -1f else it.coerceIn(0.5f, 1f) })
            "folderPreview" -> if (value in FOLDER_PREVIEWS) s.copy(folderPreview = value) else null
            "folderColumns" -> s.copy(folderColumns = value.toInt().coerceIn(3, 5))
            "folderBackground" -> if (value in FOLDER_BACKGROUNDS) s.copy(folderBackground = value) else null
            "searchContacts" -> s.copy(searchContacts = value.toBoolean())
            "searchSettings" -> s.copy(searchSettings = value.toBoolean())
            "searchCalculator" -> s.copy(searchCalculator = value.toBoolean())
            else -> null
        }

        private fun validGesture(v: String): String? = v.trim().takeIf { dev.oneform.launcher.gestures.GestureAction.parse(it) != null }
        private val SIDE_MARGINS = setOf("none", "small", "normal", "large")
        private val VERTICAL_MARGINS = setOf("none", "small", "medium", "large")
        private val DOCK_BACKGROUNDS = setOf("none", "pill")
        private val FOLDER_PREVIEWS = setOf("grid", "stack")
        private val FOLDER_BACKGROUNDS = setOf("plate", "none")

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
