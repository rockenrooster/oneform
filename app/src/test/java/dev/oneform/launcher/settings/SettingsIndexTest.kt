package dev.oneform.launcher.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {
    /** Every Prefs key the settings screens may write (data/Settings.kt plus the device-protected ones). */
    private val prefKeys = listOf(
        "cols", "rows", "dockCount", "iconScale", "labelSizeSp", "showLabels", "subgrid", "showSearchPill",
        "dockLabels", "drawerSort", "frequentRow", "drawerKeyboard", "labelColor", "labelBacking", "haptics",
        "reduceMotion", "watchdog", "pageIndicator", "wallpaperScroll", "drawerColumns", "drawerIconScale",
        "searchShortcuts", "searchHandoff", "iconShape", "iconPack", "themedIcons", "lockHidden", "includeHidden",
        "sideMargin", "verticalMargin", "labelLines", "dockBackground", "drawerOpacity", "folderPreview", "folderColumns",
        "folderBackground", "searchContacts", "searchSettings", "searchCalculator",
    )

    @Test fun everyKeyOnExactlyOnePage() {
        for (k in prefKeys) assertEquals(k, 1, SettingsIndex.entries.count { it.key == k })
    }

    @Test fun everyPageHasRows() {
        for (p in SettingsIndex.Page.values()) assertTrue(p.name, SettingsIndex.entries.any { it.page == p })
    }

    @Test fun filterFindsTheAcceptanceWords() {
        assertEquals(SettingsIndex.Page.HOME, SettingsIndex.filter("subgrid").single().page)
        assertTrue(SettingsIndex.filter("columns").any { it.page == SettingsIndex.Page.HOME })
        assertEquals(SettingsIndex.Page.DRAWER, SettingsIndex.filter("keyboard").single().page)
    }
}
