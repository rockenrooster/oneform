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
        Entry(null, "Add new apps to home", Page.HOME, later = true),
        Entry(null, "Lock layout", Page.HOME, later = true),
        Entry("dockCount", "Dock icons", Page.DOCK),
        Entry("dockLabels", "Dock labels", Page.DOCK),
        Entry("showSearchPill", "Search pill", Page.DOCK),
        Entry(null, "Dock background", Page.DOCK, later = true),
        Entry("drawerColumns", "Columns", Page.DRAWER),
        Entry("drawerSort", "Sort apps", Page.DRAWER),
        Entry("frequentRow", "Frequent apps row", Page.DRAWER),
        Entry("drawerKeyboard", "Open keyboard with the drawer", Page.DRAWER),
        Entry(null, "Drawer background", Page.DRAWER, later = true),
        Entry(null, "Hidden apps", Page.DRAWER, later = true),
        Entry("iconScale", "Icon size on home", Page.ICONS),
        Entry("drawerIconScale", "Icon size in the drawer", Page.ICONS),
        Entry("showLabels", "Show labels", Page.ICONS),
        Entry("labelSizeSp", "Label size", Page.ICONS),
        Entry("labelColor", "Label colour", Page.ICONS),
        Entry("labelBacking", "Label backing", Page.ICONS),
        Entry(null, "Icon shape", Page.ICONS, later = true),
        Entry(null, "Icon pack", Page.ICONS, later = true),
        Entry(null, "Themed icons", Page.ICONS, later = true),
        Entry(null, "Label lines", Page.ICONS, later = true),
        Entry(null, "Preview style", Page.FOLDERS, later = true),
        Entry(null, "Folder columns", Page.FOLDERS, later = true),
        Entry(null, "Folder background", Page.FOLDERS, later = true),
        Entry("searchShortcuts", "App shortcuts in results", Page.SEARCH),
        Entry("searchHandoff", "Web and Play Store rows", Page.SEARCH),
        Entry(null, "Include hidden apps", Page.SEARCH, later = true),
        Entry(null, "Swipe up", Page.GESTURES, later = true),
        Entry(null, "Swipe down", Page.GESTURES, later = true),
        Entry(null, "Double-tap", Page.GESTURES, later = true),
        Entry(null, "Pinch", Page.GESTURES, later = true),
        Entry(null, "Notification dots", Page.BADGES, later = true),
        Entry(null, "Export layout", Page.BACKUP, later = true),
        Entry(null, "Import layout", Page.BACKUP, later = true),
        Entry(null, "Automatic backups", Page.BACKUP, later = true),
        Entry(null, "Reset layout", Page.BACKUP, later = true),
        Entry(null, "Home app", Page.SYSTEM),
        Entry("watchdog", "Tell me if my home app changes", Page.SYSTEM),
        Entry("haptics", "Haptics", Page.SYSTEM),
        Entry("reduceMotion", "Reduce motion", Page.SYSTEM),
        Entry(null, "Diagnostics", Page.SYSTEM),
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
