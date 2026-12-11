package dev.oneform.launcher.core.backup

/**
 * The `.oneform` format, version 1 (PLAN 08): `manifest.json`, `layout.json`, `settings.json`, `overrides.json` and
 * `icons/`. No widget ids, no user serial numbers, no pixel values. Plain Kotlin: the model converts to and from it.
 */
const val BACKUP_FORMAT = 1

class BackupException(val kind: Kind, val format: Int = 0, detail: String = "") : Exception(detail) {
    /** EMPTY: another launcher's backup with nothing on its home screen. */
    enum class Kind { NOT_ONEFORM, NEWER, INVALID, EMPTY }
}

data class BackupManifest(
    val format: Int = BACKUP_FORMAT,
    val appVersion: String = "",
    val appCode: Long = 0,
    val created: String = "",
    val device: Json.Obj = Json.Obj(emptyMap()),
    val cols: Int,
    val rows: Int,
    val dock: Int,
)

/**
 * One item. [ref] identifies it inside the file only (folders are referenced by children as `folder:<ref>`).
 * [type]: app, shortcut, folder, widget. [container]: workspace, dock or folder:<ref>. [user]: main, work, private.
 */
data class BackupItem(
    val ref: Long,
    val type: String,
    val container: String,
    val page: Int = 0,
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 2,
    val h: Int = 2,
    val rank: Int = 0,
    val user: String = USER_MAIN,
    val component: String? = null,
    val packageName: String? = null,
    val shortcutId: String? = null,
    val title: String? = null,
    val iconFile: String? = null,
    val provider: String? = null,
    val options: String? = null,
) {
    val folderRef: Long? get() = container.removePrefix("folder:").takeIf { container.startsWith("folder:") }?.toLongOrNull()

    companion object {
        const val APP = "app"
        const val SHORTCUT = "shortcut"
        const val FOLDER = "folder"
        const val WIDGET = "widget"
        const val WORKSPACE = "workspace"
        const val DOCK = "dock"
        const val USER_MAIN = "main"
        val TYPES = setOf(APP, SHORTCUT, FOLDER, WIDGET)
    }
}

data class BackupOverride(val component: String, val user: String, val label: String?, val icon: String?, val hidden: Boolean)

data class Backup(
    val manifest: BackupManifest,
    val pages: Int,
    val defaultPage: Int,
    val items: List<BackupItem>,
    /** Every preference with its typed value, in a stable order. */
    val settings: List<Pair<String, Json>>,
    val overrides: List<BackupOverride>,
    /** `icons/<name>` -> PNG bytes. */
    val icons: Map<String, ByteArray> = emptyMap(),
) {
    override fun equals(other: Any?): Boolean = other is Backup && manifest == other.manifest && pages == other.pages &&
        defaultPage == other.defaultPage && items == other.items && settings == other.settings &&
        overrides == other.overrides && icons.keys == other.icons.keys && icons.all { (k, v) -> other.icons[k]?.contentEquals(v) == true }

    override fun hashCode() = items.hashCode()
}

/**
 * Format migrations: step `n` turns the files of format `n` into format `n + 1`. Empty while only version 1 exists;
 * the runner and its test are in place for the first change.
 */
class Migrations(private val steps: Map<Int, (MutableMap<String, Json>) -> Unit> = emptyMap(), val current: Int = BACKUP_FORMAT) {
    fun run(from: Int, docs: MutableMap<String, Json>): MutableMap<String, Json> {
        var v = from
        while (v < current) {
            val step = steps[v] ?: throw BackupException(BackupException.Kind.INVALID, v, "no migration from format $v")
            step(docs)
            v++
        }
        return docs
    }
}

object BackupSchema {
    const val MANIFEST = "manifest.json"
    const val LAYOUT = "layout.json"
    const val SETTINGS = "settings.json"
    const val OVERRIDES = "overrides.json"
    const val ICONS = "icons/"

    // ---- write -----------------------------------------------------------------------------------------------------

    fun write(b: Backup): LinkedHashMap<String, ByteArray> {
        val m = b.manifest
        val files = LinkedHashMap<String, ByteArray>()
        files[MANIFEST] = Json.obj(
            "format" to BACKUP_FORMAT,
            "app" to Json.obj("version" to m.appVersion, "code" to m.appCode),
            "created" to m.created,
            "device" to m.device,
            "grid" to Json.obj("cols" to m.cols, "rows" to m.rows, "dock" to m.dock),
        ).print().toByteArray()
        files[LAYOUT] = Json.obj(
            "pages" to b.pages,
            "defaultPage" to b.defaultPage,
            "items" to b.items.map { itemJson(it) },
        ).print().toByteArray()
        files[SETTINGS] = Json.Obj(LinkedHashMap<String, Json>().apply { b.settings.forEach { (k, v) -> put(k, v) } }).print().toByteArray()
        files[OVERRIDES] = Json.obj(
            "apps" to b.overrides.map {
                Json.obj("component" to it.component, "user" to it.user, "label" to it.label, "icon" to it.icon,
                    "hidden" to if (it.hidden) true else null)
            },
        ).print().toByteArray()
        for ((name, bytes) in b.icons) files[ICONS + name] = bytes
        return files
    }

    private fun itemJson(i: BackupItem): Json = Json.obj(
        "ref" to i.ref, "type" to i.type, "container" to i.container, "page" to i.page,
        "x" to i.x, "y" to i.y, "w" to i.w, "h" to i.h, "rank" to i.rank, "user" to i.user,
        "component" to i.component, "package" to i.packageName, "shortcutId" to i.shortcutId, "title" to i.title,
        "iconFile" to i.iconFile, "provider" to i.provider, "options" to i.options,
    )

    // ---- read ------------------------------------------------------------------------------------------------------

    /** Validates and reads [files] (ZIP entries by name). Throws [BackupException]; unknown keys are ignored. */
    fun read(files: Map<String, ByteArray>, migrations: Migrations = Migrations()): Backup {
        val manifestBytes = files[MANIFEST] ?: throw BackupException(BackupException.Kind.NOT_ONEFORM, detail = "no manifest")
        val manifestJson = parse(manifestBytes, MANIFEST, notOneForm = true).let {
            it as? Json.Obj ?: throw BackupException(BackupException.Kind.NOT_ONEFORM, detail = "manifest is not an object")
        }
        val format = (manifestJson["format"] as? Json.Num)?.value?.toInt()
            ?: throw BackupException(BackupException.Kind.NOT_ONEFORM, detail = "no format")
        if (format > migrations.current) throw BackupException(BackupException.Kind.NEWER, format)
        if (format < 0) throw BackupException(BackupException.Kind.INVALID, format, "format $format")

        val docs = LinkedHashMap<String, Json>()
        docs[MANIFEST] = manifestJson
        for (name in listOf(LAYOUT, SETTINGS, OVERRIDES)) files[name]?.let { docs[name] = parse(it, name, notOneForm = false) }
        migrations.run(format, docs)

        return invalidOnError {
            val man = docs.getValue(MANIFEST).obj(MANIFEST)
            val grid = man["grid"]?.obj("grid") ?: throw JsonException("grid: object expected")
            val app = man["app"] as? Json.Obj
            val manifest = BackupManifest(
                format = migrations.current,
                appVersion = app?.strOrNull("version") ?: "",
                appCode = (app?.get("code") as? Json.Num)?.value?.toLong() ?: 0,
                created = man.strOrNull("created") ?: "",
                device = man["device"] as? Json.Obj ?: Json.Obj(emptyMap()),
                cols = grid.int("cols"),
                rows = grid.int("rows"),
                dock = grid.intOr("dock", 5),
            )
            if (manifest.cols !in 1..20 || manifest.rows !in 1..20 || manifest.dock !in 0..20) throw JsonException("grid out of range")

            val layout = docs[LAYOUT]?.obj(LAYOUT) ?: throw JsonException("$LAYOUT missing")
            val items = layout["items"]?.arr("items")?.items.orEmpty().mapIndexed { n, j -> readItem(j, n) }
            val refs = items.map { it.ref }
            if (refs.size != refs.toSet().size) throw JsonException("items: duplicate ref")

            val settings = (docs[SETTINGS] as? Json.Obj)?.fields?.map { (k, v) -> k to v }.orEmpty()
            val overrides = (docs[OVERRIDES] as? Json.Obj)?.get("apps")?.arr("apps")?.items.orEmpty().map { j ->
                val o = j.obj("overrides")
                BackupOverride(o.str("component"), o.strOrNull("user") ?: BackupItem.USER_MAIN, o.strOrNull("label"),
                    o.strOrNull("icon"), o.boolOr("hidden", false))
            }
            val icons = files.filterKeys { it.startsWith(ICONS) && it.length > ICONS.length }.mapKeys { it.key.removePrefix(ICONS) }
            Backup(
                manifest, pages = layout.intOr("pages", 1).coerceIn(1, 50), defaultPage = layout.intOr("defaultPage", 0).coerceAtLeast(0),
                items = items, settings = settings, overrides = overrides, icons = icons,
            )
        }
    }

    private fun readItem(j: Json, n: Int): BackupItem {
        val o = j.obj("items[$n]")
        val type = o.str("type")
        if (type !in BackupItem.TYPES) throw JsonException("items[$n].type: unknown \"$type\"")
        val container = o.str("container")
        if (container != BackupItem.WORKSPACE && container != BackupItem.DOCK && !container.matches(Regex("folder:-?\\d+"))) {
            throw JsonException("items[$n].container: unknown \"$container\"")
        }
        val item = BackupItem(
            ref = o.long("ref"), type = type, container = container,
            page = o.intOr("page", 0), x = o.intOr("x", 0), y = o.intOr("y", 0), w = o.intOr("w", 2), h = o.intOr("h", 2),
            rank = o.intOr("rank", 0), user = o.strOrNull("user") ?: BackupItem.USER_MAIN,
            component = o.strOrNull("component"), packageName = o.strOrNull("package"), shortcutId = o.strOrNull("shortcutId"),
            title = o.strOrNull("title"), iconFile = o.strOrNull("iconFile"), provider = o.strOrNull("provider"),
            options = o.strOrNull("options"),
        )
        if (item.w !in 1..40 || item.h !in 1..40 || item.x < 0 || item.y < 0 || item.page < 0) throw JsonException("items[$n]: bad position")
        when (type) {
            BackupItem.APP -> if (item.component.isNullOrEmpty()) throw JsonException("items[$n].component missing")
            BackupItem.SHORTCUT -> if (item.packageName.isNullOrEmpty() || item.shortcutId.isNullOrEmpty()) throw JsonException("items[$n]: package and shortcutId needed")
            BackupItem.WIDGET -> if (item.provider.isNullOrEmpty()) throw JsonException("items[$n].provider missing")
        }
        return item
    }

    private fun parse(bytes: ByteArray, name: String, notOneForm: Boolean): Json = try {
        Json.parse(bytes.toString(Charsets.UTF_8))
    } catch (e: JsonException) {
        throw BackupException(if (notOneForm) BackupException.Kind.NOT_ONEFORM else BackupException.Kind.INVALID, detail = "$name: ${e.message}")
    }

    private inline fun <T> invalidOnError(block: () -> T): T = try {
        block()
    } catch (e: JsonException) {
        throw BackupException(BackupException.Kind.INVALID, BACKUP_FORMAT, e.message ?: "")
    }
}

/** What an import will create, keep greyed, drop, and the sentence for the result (DESIGN 11). */
data class ImportPlan(
    /** Items to create with their `restore` bits (apps: [APP_PENDING]; widgets: setup bits). */
    val items: List<Pair<BackupItem, Int>>,
    val missingApps: List<String>,
    val widgetsToSetUp: Int,
    val droppedShortcuts: List<String>,
    val droppedOther: Int,
) {
    fun summary(): String {
        val parts = ArrayList<String>()
        if (missingApps.isNotEmpty()) parts += count(missingApps.size, "app isn't installed", "apps aren't installed")
        if (widgetsToSetUp > 0) parts += count(widgetsToSetUp, "widget needs setup", "widgets need setup")
        if (droppedShortcuts.isNotEmpty()) parts += count(droppedShortcuts.size, "shortcut no longer exists", "shortcuts no longer exist")
        return if (parts.isEmpty()) "Imported." else "Imported. " + parts.joinToString(", ") + "."
    }

    /** The "Details" text: names, one per line. */
    fun details(): String = buildString {
        if (missingApps.isNotEmpty()) append("Not installed: ").append(missingApps.joinToString(", ")).append('\n')
        if (droppedShortcuts.isNotEmpty()) append("Shortcuts left out: ").append(droppedShortcuts.joinToString(", ")).append('\n')
        if (droppedOther > 0) append("Other items left out: $droppedOther\n")
    }.trim()

    private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

    /** What the device has, asked by [ImportPlanner]. */
    interface Env {
        fun hasUser(user: String): Boolean
        fun isInstalled(packageName: String, user: String): Boolean
        fun shortcutExists(packageName: String, shortcutId: String, user: String): Boolean
    }

    companion object {
        /** `restore` bit of an app that isn't installed: greyed, tap opens the store. */
        const val APP_PENDING = 2
        const val WIDGET_BIND = 1
        const val WIDGET_NOT_INSTALLED = 4
    }
}

object ImportPlanner {
    fun plan(b: Backup, env: ImportPlan.Env): ImportPlan {
        val out = ArrayList<Pair<BackupItem, Int>>()
        val missing = LinkedHashSet<String>()
        val droppedShortcuts = ArrayList<String>()
        var widgets = 0
        var other = 0
        val folders = b.items.filter { it.type == BackupItem.FOLDER && it.folderRef == null && env.hasUser(it.user) }.map { it.ref }.toSet()
        for (i in b.items) {
            if (!env.hasUser(i.user)) { other++; continue }
            val parent = i.folderRef
            if (parent != null && (parent !in folders || i.type == BackupItem.FOLDER || i.type == BackupItem.WIDGET)) { other++; continue }
            when (i.type) {
                BackupItem.FOLDER -> if (parent == null) out += i to 0
                BackupItem.APP -> {
                    val pkg = i.packageName ?: i.component!!.substringBefore('/')
                    if (env.isInstalled(pkg, i.user)) out += i to 0
                    else {
                        missing += i.title ?: pkg
                        out += i to ImportPlan.APP_PENDING
                    }
                }
                BackupItem.SHORTCUT -> if (env.shortcutExists(i.packageName!!, i.shortcutId!!, i.user)) out += i to 0
                    else droppedShortcuts += i.title ?: i.shortcutId
                BackupItem.WIDGET -> {
                    val pkg = i.provider!!.substringBefore('/')
                    widgets++
                    out += i to (ImportPlan.WIDGET_BIND or if (env.isInstalled(pkg, i.user)) 0 else ImportPlan.WIDGET_NOT_INSTALLED)
                }
            }
        }
        return ImportPlan(out, missing.toList(), widgets, droppedShortcuts, other)
    }
}
