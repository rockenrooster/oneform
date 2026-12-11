package dev.oneform.launcher.core.importer

import dev.oneform.launcher.core.backup.BackupItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Imports from other launchers, with synthetic rows shaped like the real tables (docs/research/launcher-import.md). */
class ForeignImportTest {
    private fun fav(
        id: Long, type: Long, container: Long, screen: Long = 0, x: Int = 0, y: Int = 0, w: Int = 1, h: Int = 1,
        intent: String? = null, title: String? = null, provider: String? = null, rank: Long = 0, profile: Long = -1,
    ): Row = mapOf(
        "_id" to id, "itemtype" to type, "container" to container, "screen" to screen, "cellx" to x.toLong(), "celly" to y.toLong(),
        "spanx" to w.toLong(), "spany" to h.toLong(), "intent" to intent, "title" to title, "appwidgetprovider" to provider,
        "rank" to rank, "profileid" to profile,
    )

    private fun app(pkg: String, cls: String = ".Main") =
        "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;launchFlags=0x10200000;extendedLaunchFlags=0x1;component=$pkg/$cls;end"

    private val novaPrefs = PrefsXml.parse(
        """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
        <map>
            <string name="desktop_grid">6x5</string>
            <int name="dock_grid_cols" value="5" />
            <string name="note">Tom &amp; Jerry</string>
        </map>""",
    )

    private val nova = listOf(
        fav(1, 0, -100, screen = 0, x = 0, y = 0, intent = app("com.a"), title = "A"),
        fav(2, 0, -100, screen = 5, x = 4, y = 5, intent = app("com.b", "com.b.Start"), title = "B"),
        fav(3, 2, -100, screen = 0, x = 1, y = 0, title = "Games"),
        fav(4, 0, 3, intent = app("com.g1"), rank = 1),
        fav(5, 0, 3, intent = app("com.g2"), rank = 0),
        fav(6, 4, -100, screen = 0, x = 0, y = 2, w = 4, h = 2, provider = "com.clock/.Widget"),
        fav(7, 0, -101, x = 0, intent = app("com.phone")),
        fav(8, 0, -101, x = 4, intent = app("com.camera")),
        fav(9, 6, -100, screen = 0, x = 2, y = 0, intent = "#Intent;action=android.intent.action.MAIN;category=com.android.launcher3.DEEP_SHORTCUT;package=com.maps;S.shortcut_id=home%20route;end", title = "Home"),
        fav(10, 1, -100, screen = 0, x = 3, y = 0, intent = app("com.c")),
        fav(11, 1, -100, screen = 0, x = 4, y = 0, intent = "#Intent;action=android.intent.action.VIEW;data=https://example.com;end"),
        fav(12, 2, -200, title = "Drawer group folder"),
        fav(13, 0, 12, intent = app("com.hidden")),
        fav(14, 0, -100, screen = 0, x = 0, y = 0, intent = app("com.d"), title = "Same cell as A", profile = 10),
    )

    @Test
    fun novaLayout() {
        assertEquals("Tom & Jerry", novaPrefs["note"])
        val (cols, rows, dock) = Launcher3Import.novaGrid(novaPrefs)
        assertEquals(5, cols)
        assertEquals(6, rows)
        val l = Launcher3Import.layout("Nova Launcher", nova, cols, rows, dock, Launcher3Import.novaSubgrid(novaPrefs))
        assertFalse(l.halfCells)
        assertEquals(1, l.skipped) // the web link
        val r = ForeignConverter.convert(l)
        assertEquals(5, r.cols)
        assertEquals(6, r.rows)
        assertEquals(5, r.dock)
        assertEquals(2, r.pages) // screens 0 and 5 become pages 0 and 1
        assertFalse(r.subgrid)

        val byTitle = r.items.associateBy { it.title }
        assertEquals("com.a/com.a.Main", byTitle.getValue("A").component)
        assertEquals("com.a", byTitle.getValue("A").packageName)
        assertEquals(1, byTitle.getValue("B").page)
        assertEquals(8 to 10, byTitle.getValue("B").x to byTitle.getValue("B").y)
        assertEquals("com.b/com.b.Start", byTitle.getValue("B").component)

        // The folder keeps its contents in rank order.
        val folder = byTitle.getValue("Games")
        val kids = r.items.filter { it.container == "folder:${folder.ref}" }.sortedBy { it.rank }
        assertEquals(listOf("com.g2", "com.g1"), kids.map { it.packageName })

        val widget = r.items.single { it.type == BackupItem.WIDGET }
        assertEquals("com.clock/com.clock.Widget", widget.provider)
        assertEquals(listOf(0, 4, 8, 4), listOf(widget.x, widget.y, widget.w, widget.h))

        val dockItems = r.items.filter { it.container == BackupItem.DOCK }.sortedBy { it.x }
        assertEquals(listOf(0, 8), dockItems.map { it.x }) // slots 0 and 4 kept

        val shortcut = r.items.single { it.type == BackupItem.SHORTCUT }
        assertEquals("com.maps" to "home route", shortcut.packageName to shortcut.shortcutId)
        // An old-style shortcut that opens an app comes over as the app.
        assertTrue(r.items.any { it.type == BackupItem.APP && it.packageName == "com.c" })
        // Drawer groups are not home items and are not counted as left out.
        assertTrue(r.items.none { it.packageName == "com.hidden" })
        // Two items in one cell: the second moves to the nearest free cell; nothing overlaps.
        val d = byTitle.getValue("Same cell as A")
        assertEquals("work", d.user)
        assertNoOverlaps(r.items, r.cols, r.rows)
        assertEquals(1, r.skipped) // only the web link is left out
    }

    @Test
    fun overflowGoesToNewPages() {
        // 20 apps on one 4 x 4 page (the last row given twice): the four that don't fit go to a new page.
        val rows = (0 until 20).map { n -> fav(n + 1L, 0, -100, screen = 0, x = n % 4, y = (n / 4).coerceAtMost(3), intent = app("com.p$n")) }
        val r = ForeignConverter.convert(Launcher3Import.layout("Test", rows, 4, 4, 4))
        assertEquals(20, r.items.size)
        assertEquals(2, r.pages)
        assertEquals(4, r.items.count { it.page == 1 })
        assertNoOverlaps(r.items, r.cols, r.rows)
    }

    @Test
    fun gridFromItemsWhenUnknown() {
        val rows = listOf(
            fav(1, 0, -100, x = 6, y = 7, intent = app("com.a")),
            fav(2, 4, -100, x = 0, y = 0, w = 30, h = 2, provider = "com.w/com.w.Big"),
        )
        val r = ForeignConverter.convert(Launcher3Import.layout("Test", rows, null, null, null))
        assertEquals(12, r.cols) // a 30-cell widget is clamped to the 12-column maximum
        assertEquals(8, r.rows)
        assertEquals(24, r.items.single { it.type == BackupItem.WIDGET }.w)
        assertEquals(0, r.dock)
    }

    @Test
    fun lawnchairGridFromInfoPb() {
        // BackupInfo { grid_state (7) { grid_size (1) = "6,7", hotseat_count (2) = 4 } }
        val grid = byteArrayOf(0x0A, 3, '6'.code.toByte(), ','.code.toByte(), '7'.code.toByte(), 0x10, 4)
        val info = byteArrayOf(0x08, 0x0F, 0x3A, grid.size.toByte()) + grid
        assertEquals(Triple(6, 7, 4), Launcher3Import.lawnchairGrid(emptyMap(), info))
        assertEquals(Triple(5, 6, 5), Launcher3Import.lawnchairGrid(mapOf("pref_workspaceColumns" to "5", "pref_workspaceRows" to "6", "pref_hotseatColumns" to "5"), info))
        assertEquals(Triple(null, null, null), Launcher3Import.lawnchairGrid(emptyMap(), byteArrayOf(0x3A, 0x7F)))
    }

    @Test
    fun smartLauncherLayout() {
        val prefs = mapOf(
            "launcher_profile_#0" to """{"name":"Default","gridUserSettings":{"columns":4,"rows":5},"dockSettings":{"columns":5,"rows":1}}""",
        )
        fun home(id: Long, launchable: Long?, config: Long, x: Double, y: Double, screen: Long = 0, widget: Long? = null, w: Long = 1, h: Long = 1): Row =
            mapOf("id" to id, "idlaunchable" to launchable, "idwidget" to widget, "configid" to config, "screen" to screen, "cellx" to x, "celly" to y, "spanx" to w, "spany" to h)
        fun act(launchable: Long, type: Long, uri: String, label: String? = null, user: Long = 0, deep: String? = null): Row =
            mapOf("idlaunchable" to launchable, "actionid" to 1L, "type" to type, "intenturi" to uri, "label" to label, "userid" to user, "deepshortcutid" to deep)
        val homeItems = listOf(
            home(1, 100, 1, 0.0, 0.0), home(2, 101, 1, 1.5, 0.0), home(3, 102, 1, 0.0, 1.0), home(4, null, 1, 0.0, 2.0, widget = 7, w = 4, h = 2),
            home(5, 103, 1, 2.0, 0.0, screen = 1), home(6, 105, 1, 3.0, 0.0),
            home(10, 110, 2, 0.0, 0.0), home(11, 111, 2, 4.0, 0.0),
        )
        val launchables = listOf(
            mapOf("id" to 102L, "idparentfolderlaunchable" to null, "position" to -1L),
            mapOf("id" to 104L, "idparentfolderlaunchable" to 102L, "position" to 1L),
            mapOf("id" to 106L, "idparentfolderlaunchable" to 102L, "position" to 0L),
        )
        val actions = listOf(
            act(100, 7, app("com.a")), act(101, 7, app("com.b"), label = "Bee"), act(102, 9, "#Intent;action=ginlemon.flower.openFolder;i.ginlemon.flower.folderId=102;end", label = "Work"),
            act(103, 7, app("com.c"), user = 11), act(104, 7, app("com.f1")), act(106, 7, app("com.f2")),
            act(105, 3, "#Intent;action=android.media.action.STILL_IMAGE_CAMERA;end"),
            act(110, 7, app("com.phone")), act(111, 7, app("com.sms")),
        )
        val widgets = listOf(mapOf("id" to 7L, "appwidgetid" to 55L, "provider" to "ComponentInfo{com.weather/com.weather.Widget}"))
        val l = SmartLauncherImport.layout(homeItems, launchables, actions, widgets, prefs)
        assertEquals(1, l.skipped) // the camera system action
        val r = ForeignConverter.convert(l)
        assertEquals(4 to 5, r.cols to r.rows)
        assertEquals(5, r.dock)
        assertTrue(r.subgrid) // 1.5 is a half cell
        val b = r.items.single { it.packageName == "com.b" }
        assertEquals(3 to "Bee", b.x to b.title)
        assertEquals("work", r.items.single { it.packageName == "com.c" }.user)
        assertEquals(1, r.items.single { it.packageName == "com.c" }.page)
        val folder = r.items.single { it.type == BackupItem.FOLDER }
        assertEquals("Work", folder.title)
        assertEquals(listOf("com.f2", "com.f1"), r.items.filter { it.container == "folder:${folder.ref}" }.sortedBy { it.rank }.map { it.packageName })
        assertEquals("com.weather/com.weather.Widget", r.items.single { it.type == BackupItem.WIDGET }.provider)
        assertEquals(listOf(0 to "com.phone", 8 to "com.sms"), r.items.filter { it.container == BackupItem.DOCK }.sortedBy { it.x }.map { it.x to it.packageName })
        assertNoOverlaps(r.items, r.cols, r.rows)
    }

    @Test
    fun intents() {
        assertEquals("com.x/com.x.ui.Main", IntentUri.component("#Intent;component=com.x/.ui.Main;end"))
        assertEquals("com.x/org.y.Act", IntentUri.component("intent:#Intent;launchFlags=0x1;component=com.x/org.y.Act;end"))
        assertNull(IntentUri.component("#Intent;action=android.intent.action.VIEW;end"))
        assertNull(IntentUri.component("https://example.com"))
        assertEquals("a;b é", IntentUri.fields("#Intent;S.x=a%3Bb%20%C3%A9;end")["S.x"])
    }

    private fun assertNoOverlaps(items: List<BackupItem>, cols: Int, rows: Int) {
        val desk = items.filter { it.container == BackupItem.WORKSPACE }
        for (i in desk) assertTrue("${i.title} outside the grid", i.x >= 0 && i.y >= 0 && i.x + i.w <= cols * 2 && i.y + i.h <= rows * 2)
        for (p in desk.groupBy { it.page }.values) for (a in p) for (b in p) if (a !== b) {
            assertFalse("${a.title} overlaps ${b.title}", a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h)
        }
    }
}
