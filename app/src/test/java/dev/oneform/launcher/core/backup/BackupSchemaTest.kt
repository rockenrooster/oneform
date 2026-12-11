package dev.oneform.launcher.core.backup

import dev.oneform.launcher.data.Prefs
import dev.oneform.launcher.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Golden files under `src/test/resources/backups/<case>/` (PLAN 08 "How to test"). */
class BackupSchemaTest {
    private fun files(case: String): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        for (name in listOf("manifest.json", "layout.json", "settings.json", "overrides.json")) {
            javaClass.getResourceAsStream("/backups/$case/$name")?.use { out[name] = it.readBytes() }
        }
        out["icons/s5.png"] = byteArrayOf(1, 2, 3)
        return out
    }

    private fun expectError(kind: BackupException.Kind, files: Map<String, ByteArray>, migrations: Migrations = Migrations()): BackupException {
        try {
            BackupSchema.read(files, migrations)
        } catch (e: BackupException) {
            assertEquals(e.message, kind, e.kind)
            return e
        }
        fail("expected $kind")
        throw AssertionError()
    }

    @Test fun readsValidV1() {
        val b = BackupSchema.read(files("valid"))
        assertEquals(5, b.manifest.cols)
        assertEquals(6, b.manifest.rows)
        assertEquals(2, b.pages)
        assertEquals(6, b.items.size)
        assertEquals(2L, b.items.first { it.ref == 3L }.folderRef)
        assertEquals("Post", b.overrides.single().label)
        assertEquals(3, b.icons["s5.png"]!!.size)
        assertEquals(Json.Bool(true), b.settings.toMap()["subgrid"])
    }

    @Test fun unknownKeysAreIgnored() {
        val b = BackupSchema.read(files("unknown-keys"))
        assertEquals(6, b.items.size)
        assertEquals(5, b.manifest.dock)
    }

    @Test fun missingGridIsInvalid() {
        expectError(BackupException.Kind.INVALID, files("missing-grid"))
    }

    @Test fun badTypesAreInvalid() {
        val e = expectError(BackupException.Kind.INVALID, files("bad-types"))
        assertTrue(e.message!!, e.message!!.contains("x"))
    }

    @Test fun acceptanceFour() {
        // A text file renamed to .oneform, a ZIP without a manifest, a newer format.
        expectError(BackupException.Kind.NOT_ONEFORM, emptyMap())
        expectError(BackupException.Kind.NOT_ONEFORM, mapOf("layout.json" to "{}".toByteArray()))
        expectError(BackupException.Kind.NOT_ONEFORM, mapOf("manifest.json" to "hello".toByteArray()))
        val newer = files("valid") + ("manifest.json" to """{"format": 99, "grid": {"cols": 5, "rows": 6}}""".toByteArray())
        assertEquals(99, expectError(BackupException.Kind.NEWER, newer).format)
    }

    @Test fun roundTrip() {
        val b = BackupSchema.read(files("valid"))
        val again = BackupSchema.read(BackupSchema.write(b))
        assertEquals(b, again)
    }

    @Test fun layoutIsReadable() {
        // Acceptance 7: pretty-printed, stable key order, one item per line.
        val text = String(BackupSchema.write(BackupSchema.read(files("valid")))["layout.json"]!!)
        val itemLines = text.lines().filter { it.trimStart().startsWith("{\"ref\"") }
        assertEquals(6, itemLines.size)
        assertTrue(itemLines[0].indexOf("\"ref\"") < itemLines[0].indexOf("\"type\""))
        assertEquals(text, String(BackupSchema.write(BackupSchema.read(files("valid")))["layout.json"]!!))
    }
}

class MigrationsTest {
    @Test fun chainRunsInOrder() {
        val seen = ArrayList<Int>()
        val m = Migrations(
            mapOf(
                0 to { d: MutableMap<String, Json> -> seen += 0; d["step0"] = Json.Bool(true) },
                1 to { d: MutableMap<String, Json> -> seen += 1; d["step1"] = Json.Bool(true) },
            ),
            current = 2,
        )
        val out = m.run(0, LinkedHashMap())
        assertEquals(listOf(0, 1), seen)
        assertTrue(out.containsKey("step0") && out.containsKey("step1"))
        assertTrue(m.run(2, LinkedHashMap()).isEmpty())
    }

    @Test fun missingStepIsInvalid() {
        try {
            Migrations(emptyMap(), current = 2).run(1, LinkedHashMap())
            fail()
        } catch (e: BackupException) {
            assertEquals(BackupException.Kind.INVALID, e.kind)
        }
    }

    @Test fun oldFormatIsMigratedOnRead() {
        // A fake format 0 that called the grid "size": the chain renames it, then format 1 reads normally.
        val v0 = mapOf(
            "manifest.json" to """{"format": 0, "size": {"cols": 4, "rows": 5}}""".toByteArray(),
            "layout.json" to """{"items": []}""".toByteArray(),
        )
        val m = Migrations(mapOf(0 to { d: MutableMap<String, Json> ->
            val man = d.getValue("manifest.json") as Json.Obj
            d["manifest.json"] = Json.Obj(LinkedHashMap(man.fields).apply { put("grid", remove("size")!!) })
        }), current = 1)
        val b = BackupSchema.read(v0, m)
        assertEquals(4, b.manifest.cols)
        assertEquals(1, b.manifest.format)
    }
}

class ImportPlanTest {
    private fun backup(vararg items: BackupItem) =
        Backup(BackupManifest(cols = 5, rows = 6, dock = 5), 1, 0, items.toList(), emptyList(), emptyList())

    private val env = object : ImportPlan.Env {
        override fun hasUser(user: String) = user == "main"
        override fun isInstalled(packageName: String, user: String) = packageName != "gone.app" && packageName != "gone.widget"
        override fun shortcutExists(packageName: String, shortcutId: String, user: String) = shortcutId != "old"
    }

    @Test fun plan() {
        val p = ImportPlanner.plan(
            backup(
                BackupItem(1, "app", "workspace", component = "a.b/.C", title = "Here"),
                BackupItem(2, "app", "workspace", component = "gone.app/.Main", title = "Gone"),
                BackupItem(3, "widget", "workspace", w = 4, h = 4, provider = "x.y/.W"),
                BackupItem(4, "widget", "workspace", w = 4, h = 4, provider = "gone.widget/.W"),
                BackupItem(5, "shortcut", "workspace", packageName = "a.b", shortcutId = "old", title = "Old"),
                BackupItem(6, "app", "workspace", user = "work", component = "a.b/.C"),
                BackupItem(7, "app", "folder:99", component = "a.b/.C"),
            ),
            env,
        )
        val restore = p.items.associate { it.first.ref to it.second }
        assertEquals(0, restore[1])
        assertEquals(ImportPlan.APP_PENDING, restore[2])
        assertEquals(ImportPlan.WIDGET_BIND, restore[3])
        assertEquals(ImportPlan.WIDGET_BIND or ImportPlan.WIDGET_NOT_INSTALLED, restore[4])
        assertFalse(5L in restore)
        assertNull(restore[6])
        assertNull(restore[7])
        assertEquals(listOf("Gone"), p.missingApps)
        assertEquals(2, p.widgetsToSetUp)
        assertEquals(listOf("Old"), p.droppedShortcuts)
        assertEquals(2, p.droppedOther)
        assertEquals("Imported. 1 app isn't installed, 2 widgets need setup, 1 shortcut no longer exists.", p.summary())
    }

    @Test fun cleanImportSaysImported() {
        assertEquals("Imported.", ImportPlanner.plan(backup(BackupItem(1, "app", "dock", component = "a.b/.C")), env).summary())
    }
}

class JsonTest {
    @Test fun parsesAndPrints() {
        val text = """{"a": [1, 2.5, -3e2, "x\n\"y\"", true, null, {"b": {}}], "c": "éé"}"""
        val j = Json.parse(text)
        assertEquals(j, Json.parse(j.print()))
        val a = (j as Json.Obj)["a"] as Json.Arr
        assertEquals(Json.Num(-300.0), a.items[2])
        assertEquals(Json.Str("x\n\"y\""), a.items[3])
    }

    @Test fun rejectsBadJson() {
        for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "tru", "\"open", "{} x")) {
            try {
                Json.parse(bad)
                fail("accepted: $bad")
            } catch (_: JsonException) {
            }
        }
    }

    @Test fun numbersPrintAsWritten() {
        assertEquals("[1, 1.1, 0.95, -2]\n", Json.of(listOf(1, 1.1f, 0.95f, -2L)).print())
    }
}

class SettingsBackupTest {
    @Test fun everyEntryReadsBack() {
        val s = Settings(
            cols = 6, rows = 7, dockCount = 4, subgrid = true, defaultPage = 1, pageIndicator = false, wallpaperScroll = true,
            iconScale = 1.15f, drawerIconScale = 0.85f, showLabels = false, labelSizeSp = 13f, labelColor = "dark",
            labelBacking = "pill", dockLabels = true, showSearchPill = false, drawerColumns = 6, drawerSort = "recent",
            frequentRow = false, drawerKeyboard = true, searchShortcuts = false, searchHandoff = false, haptics = false,
            reduceMotion = true, iconShape = "squircle", iconPack = "com.example.pack", themedIcons = true,
            lockHidden = true, includeHidden = true,
        )
        var back = Settings()
        for ((k, v) in s.entries()) {
            val text = when (val j = Json.of(v)) {
                is Json.Num -> if (j.value == Math.rint(j.value)) j.value.toLong().toString() else j.value.toString()
                is Json.Bool -> j.value.toString()
                is Json.Str -> j.value
                else -> error("unexpected")
            }
            back = Prefs.applyValue(back, k, text) ?: error("not read back: $k")
        }
        assertEquals(s, back)
    }
}
