package dev.oneform.launcher.backup

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Process
import android.os.UserManager
import dev.oneform.launcher.core.backup.Backup
import dev.oneform.launcher.core.backup.BackupItem
import dev.oneform.launcher.core.backup.Json
import dev.oneform.launcher.core.importer.ForeignConverter
import dev.oneform.launcher.core.importer.ForeignLayout
import dev.oneform.launcher.core.importer.Launcher3Import
import dev.oneform.launcher.core.importer.PrefsXml
import dev.oneform.launcher.core.importer.Row
import dev.oneform.launcher.core.importer.SmartLauncherImport
import java.io.File

/**
 * Other launchers' backups and layouts (RC; docs/research/launcher-import.md): reads their SQLite tables into rows for
 * the pure readers in core/importer, and builds a OneForm [Backup] that keeps the owner's current settings. Any
 * thread but main.
 */
object ForeignBackup {
    private const val MAX_ROWS = 20_000

    /** [files]: the ZIP's entries. Null when it isn't a backup from a launcher OneForm knows. */
    fun read(context: Context, files: Map<String, ByteArray>): ForeignLayout? {
        fun named(name: String) = files.entries.firstOrNull { it.key.substringAfterLast('/').equals(name, ignoreCase = true) }
        fun prefs(match: (String) -> Boolean) = files.entries.firstOrNull { match(it.key.substringAfterLast('/')) && it.key.endsWith(".xml") }
            ?.let { PrefsXml.parse(it.value.toString(Charsets.UTF_8)) }.orEmpty()

        named("ginlemon.flower.db")?.let { db ->
            return withDb(context, db.key, files) { d ->
                SmartLauncherImport.layout(
                    table(d, "HomeItem"), table(d, "Launchable"), table(d, "Action"), table(d, "Widget"),
                    prefs { it.startsWith("ginlemon.flower") },
                )
            }
        }
        named("nova.db")?.let { db ->
            val p = prefs { it.startsWith("nova") }
            val (cols, rows, dock) = Launcher3Import.novaGrid(p)
            return withDb(context, db.key, files) { d ->
                Launcher3Import.layout("Nova Launcher", table(d, "favorites"), cols, rows, dock, Launcher3Import.novaSubgrid(p))
            }
        }
        named("launcher.db")?.let { db ->
            val (cols, rows, dock) = Launcher3Import.lawnchairGrid(prefs { it.contains("launcher3.prefs") || it.contains("lawnchair") }, named("info.pb")?.value)
            return withDb(context, db.key, files) { d -> Launcher3Import.layout("Lawnchair", table(d, "favorites"), cols, rows, dock) }
        }
        // Any other database with a Launcher3 favorites table.
        for (e in files.entries.filter { it.key.endsWith(".db") }) {
            val l = withDb(context, e.key, files) { d ->
                if (hasTable(d, "favorites")) Launcher3Import.layout("your previous launcher", table(d, "favorites"), null, null, null) else null
            }
            if (l != null && l.items.isNotEmpty()) return l
        }
        return null
    }

    /**
     * The installed home apps other than OneForm, with whether their layout can be read: most launchers keep it
     * private (the Pixel and OEM launchers guard it with a permission only system apps get).
     */
    data class Installed(val packageName: String, val label: String, val authority: String?)

    fun installedLaunchers(context: Context): List<Installed> {
        val pm = context.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return pm.queryIntentActivities(home, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.distinct()
            .filter { it != context.packageName && it != "com.android.settings" }
            .mapNotNull { pkg ->
                val info = runCatching { pm.getPackageInfo(pkg, PackageManager.GET_PROVIDERS) }.getOrNull() ?: return@mapNotNull null
                val label = info.applicationInfo?.loadLabel(pm)?.toString() ?: pkg
                // A layout provider OneForm may read: exported, and its read permission (if any) granted to OneForm.
                val authority = info.providers.orEmpty().firstOrNull { p ->
                    p.exported && p.authority != null && (p.authority.endsWith(".settings") || p.authority.contains("favorites")) &&
                        (p.readPermission == null || context.checkSelfPermission(p.readPermission) == PackageManager.PERMISSION_GRANTED)
                }?.authority?.split(';')?.first()
                Installed(pkg, label, authority)
            }
            .sortedBy { it.label.lowercase() }
    }

    /** The layout of an installed launcher through its provider, or null when it refuses. */
    fun readInstalled(context: Context, l: Installed): ForeignLayout? {
        val authority = l.authority ?: return null
        val rows = runCatching {
            context.contentResolver.query(Uri.parse("content://$authority/favorites"), null, null, null, null)?.use { rows(it) }
        }.getOrNull() ?: return null
        if (rows.isEmpty()) return null
        return Launcher3Import.layout(l.label, rows, null, null, null).takeIf { it.items.isNotEmpty() }
    }

    /**
     * The OneForm backup for [layout]: its items and grid with the owner's [current] settings and app overrides.
     * Apps whose activity changed since the backup start the package's current one.
     */
    fun toBackup(context: Context, layout: ForeignLayout, current: Backup): Backup {
        val r = ForeignConverter.convert(layout)
        val apps = context.getSystemService(LauncherApps::class.java)
        val users = context.getSystemService(UserManager::class.java)
        val main = Process.myUserHandle()
        val work = users.userProfiles.firstOrNull { it != main }
        val cache = HashMap<Pair<String, String>, List<String>>()
        val items = r.items.map { i ->
            if (i.type != BackupItem.APP) return@map i
            val user = if (i.user == BackupItem.USER_MAIN) main else work ?: return@map i
            val pkg = i.packageName ?: return@map i
            val activities = cache.getOrPut(pkg to i.user) {
                runCatching { apps.getActivityList(pkg, user).map { it.componentName.flattenToString() } }.getOrDefault(emptyList())
            }
            if (activities.isEmpty() || i.component in activities) i else i.copy(component = activities.first())
        }
        val settings = if (!r.subgrid) current.settings
            else current.settings.map { (k, v) -> if (k == "subgrid") k to Json.Bool(true) else k to v }
        return current.copy(
            manifest = current.manifest.copy(
                cols = r.cols, rows = r.rows, dock = r.dock, created = "",
                device = Json.obj("model" to layout.source, "skipped" to r.skipped),
            ),
            pages = r.pages, defaultPage = 0, items = items, settings = settings,
        )
    }

    // ---- SQLite ----------------------------------------------------------------------------------------------------

    /** Opens a private copy of the database (with its -wal and -journal files, when the ZIP has them). */
    private fun <T> withDb(context: Context, entry: String, files: Map<String, ByteArray>, block: (SQLiteDatabase) -> T): T? {
        val dir = File(context.cacheDir, "foreign-import").apply { deleteRecursively(); mkdirs() }
        val db = File(dir, "import.db")
        return try {
            db.writeBytes(files.getValue(entry))
            files[entry + "-wal"]?.let { File(dir, "import.db-wal").writeBytes(it) }
            files[entry + "-journal"]?.let { File(dir, "import.db-journal").writeBytes(it) }
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE).use { block(it) }
        } catch (e: Exception) {
            android.util.Log.w("OneForm", "foreign import: $entry", e)
            null
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun hasTable(d: SQLiteDatabase, name: String) =
        d.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ? COLLATE NOCASE", arrayOf(name)).use { it.moveToFirst() }

    private fun table(d: SQLiteDatabase, name: String): List<Row> =
        if (!hasTable(d, name)) emptyList() else d.rawQuery("SELECT * FROM \"$name\"", null).use { rows(it) }

    private fun rows(c: Cursor): List<Row> {
        val names = c.columnNames.map { it.lowercase() }
        val out = ArrayList<Row>()
        while (c.moveToNext() && out.size < MAX_ROWS) {
            val r = HashMap<String, Any?>(names.size)
            for (n in names.indices) r[names[n]] = when (c.getType(n)) {
                Cursor.FIELD_TYPE_INTEGER -> c.getLong(n)
                Cursor.FIELD_TYPE_FLOAT -> c.getDouble(n)
                Cursor.FIELD_TYPE_STRING -> c.getString(n)
                else -> null // icons and other blobs are not needed
            }
            out += r
        }
        return out
    }
}
