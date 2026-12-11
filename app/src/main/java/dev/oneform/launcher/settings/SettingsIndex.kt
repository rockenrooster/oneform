package dev.oneform.launcher.settings

/**
 * Every setting with its page (DESIGN 12): the source for the pages' disabled rows, the filter and
 * `SettingsIndexTest`. Plain Kotlin. Titles are English (v1 is not localised) and are what the pages show.
 */
object SettingsIndex {
    enum class Page(val title: String) {
        HOME("Home screen"), DOCK("Dock"), DRAWER("App drawer"), ICONS("Icons and labels"), FOLDERS("Folders"),
        SEARCH("Search"), GESTURES("Gestures"), BADGES("Notification badges"), BACKUP("Backup and restore"),
        SYSTEM("System"),
    }

    /** [key]: the preference key (null for actions); [later]: shown disabled until a later phase. */
    data class Entry(val key: String?, val title: String, val page: Page, val later: Boolean = false)

    val entries = listOf(
        Entry("cols", "Columns", Page.HOME),
        Entry("rows", "Rows", Page.HOME),
        Entry("subgrid", "Subgrid positioning", Page.HOME),
        Entry("pageIndicator", "Page indicator", Page.HOME),
        Entry("wallpaperScroll", "Wallpaper scrolling", Page.HOME),
        Entry("addNewApps", "Add new apps to home", Page.HOME),
        Entry("lockLayout", "Lock layout", Page.HOME),
        Entry("sideMargin", "Side margins", Page.HOME),
        Entry("verticalMargin", "Top and bottom margins", Page.HOME),
        Entry("dockCount", "Dock icons", Page.DOCK),
        Entry("dockLabels", "Dock labels", Page.DOCK),
        Entry("showSearchPill", "Search pill", Page.DOCK),
        Entry("dockBackground", "Dock background", Page.DOCK),
        Entry("drawerColumns", "Columns", Page.DRAWER),
        Entry("drawerSort", "Sort apps", Page.DRAWER),
        Entry("frequentRow", "Frequent apps row", Page.DRAWER),
        Entry("drawerKeyboard", "Open keyboard with the drawer", Page.DRAWER),
        Entry(null, "Hidden apps", Page.DRAWER),
        Entry("lockHidden", "Lock hidden apps", Page.DRAWER),
        Entry("drawerOpacity", "Drawer background", Page.DRAWER),
        Entry("iconScale", "Icon size on home", Page.ICONS),
        Entry("drawerIconScale", "Icon size in the drawer", Page.ICONS),
        Entry("showLabels", "Show labels", Page.ICONS),
        Entry("labelSizeSp", "Label size", Page.ICONS),
        Entry("labelColor", "Label colour", Page.ICONS),
        Entry("labelBacking", "Label backing", Page.ICONS),
        Entry("iconShape", "Icon shape", Page.ICONS),
        Entry("iconPack", "Icon pack", Page.ICONS),
        Entry("themedIcons", "Themed icons", Page.ICONS),
        Entry("labelLines", "Label lines", Page.ICONS),
        Entry("folderPreview", "Preview style", Page.FOLDERS),
        Entry("folderColumns", "Folder columns", Page.FOLDERS),
        Entry("folderBackground", "Folder background", Page.FOLDERS),
        Entry("searchShortcuts", "App shortcuts in results", Page.SEARCH),
        Entry("searchHandoff", "Web and Play Store rows", Page.SEARCH),
        Entry("includeHidden", "Include hidden apps", Page.SEARCH),
        Entry("searchSettings", "Android settings", Page.SEARCH),
        Entry("searchCalculator", "Calculator", Page.SEARCH),
        Entry("searchContacts", "Contacts", Page.SEARCH),
        Entry("gestureUp", "Swipe up", Page.GESTURES),
        Entry("gestureDown", "Swipe down", Page.GESTURES),
        Entry("gestureDoubleTap", "Double-tap", Page.GESTURES),
        Entry("gesturePinch", "Pinch in", Page.GESTURES),
        Entry("gestureHome", "Home button on home", Page.GESTURES),
        Entry("badges", "Notification dots", Page.BADGES),
        Entry(null, "Notification access", Page.BADGES),
        Entry(null, "Export layout", Page.BACKUP),
        Entry(null, "Import layout", Page.BACKUP),
        Entry(null, "Import from another launcher", Page.BACKUP),
        Entry(null, "Daily copy to a folder", Page.BACKUP),
        Entry(null, "Automatic backups", Page.BACKUP),
        Entry(null, "Reset layout", Page.BACKUP),
        Entry(null, "Home app", Page.SYSTEM),
        Entry("watchdog", "Tell me if my home app changes", Page.SYSTEM),
        Entry("haptics", "Haptics", Page.SYSTEM),
        Entry("reduceMotion", "Reduce motion", Page.SYSTEM),
        Entry(null, "Diagnostics", Page.SYSTEM),
        Entry("checkUpdates", "Check for updates", Page.SYSTEM),
        Entry(null, "Check now", Page.SYSTEM),
        Entry(null, "Version", Page.SYSTEM),
        Entry(null, "Licences", Page.SYSTEM),
    )

    fun later(page: Page) = entries.filter { it.page == page && it.later }

    /** The filter (DESIGN 12): case-insensitive match on the title or the page name. */
    fun filter(q: String): List<Entry> {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        return entries.filter { it.title.lowercase().contains(t) || it.page.title.lowercase().contains(t) }
    }
}
