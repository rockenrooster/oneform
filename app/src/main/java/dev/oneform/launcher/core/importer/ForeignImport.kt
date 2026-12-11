package dev.oneform.launcher.core.importer

import dev.oneform.launcher.core.backup.BackupItem
import dev.oneform.launcher.core.backup.Json
import dev.oneform.launcher.core.grid.CellRect
import dev.oneform.launcher.core.grid.Occupancy
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Home screens from other launchers (RC; research in docs/research/launcher-import.md): Nova Launcher, Lawnchair and
 * other Launcher3-based launchers, and Smart Launcher 6. Each reader turns the other launcher's tables into a
 * [ForeignLayout]; [ForeignConverter] turns that into OneForm backup items, which then go through the normal import
 * (ImportPlanner, the automatic backup first, Undo). Pure Kotlin: the app reads the SQLite files and passes rows.
 */

/** One database row; keys are lower-case column names, values Long, Double, String or null. */
typealias Row = Map<String, Any?>

internal fun Row.long(k: String): Long? = when (val v = this[k]) {
    is Number -> v.toLong()
    is String -> v.trim().toLongOrNull() ?: v.trim().toDoubleOrNull()?.toLong()
    else -> null
}

internal fun Row.num(k: String): Double? = when (val v = this[k]) {
    is Number -> v.toDouble()
    is String -> v.trim().toDoubleOrNull()
    else -> null
}

internal fun Row.str(k: String): String? = (this[k] as? String)?.takeIf { it.isNotBlank() }

/**
 * An item as the other launcher stored it. [x], [y], [w], [h] are in that launcher's cells (Smart Launcher allows
 * fractions). [container]: [DESKTOP], [DOCK] or `folder:<id of the folder item>`.
 */
data class ForeignItem(
    val id: Long,
    val type: String,
    val container: String,
    val screen: Long = 0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val w: Double = 1.0,
    val h: Double = 1.0,
    val rank: Int = 0,
    val user: String = BackupItem.USER_MAIN,
    val component: String? = null,
    val packageName: String? = null,
    val shortcutId: String? = null,
    val title: String? = null,
    val provider: String? = null,
) {
    companion object {
        const val DESKTOP = "desktop"
        const val DOCK = "dock"
    }
}

/**
 * [cols], [rows], [dock]: the other launcher's grid when its settings say so (null: worked out from the items).
 * [halfCells]: positions and spans are already half cells (Nova with subgrid positioning). [skipped]: rows that
 * cannot come over at all (shortcuts to things that are not apps, system actions), for the confirmation.
 */
data class ForeignLayout(
    val source: String,
    val cols: Int?,
    val rows: Int?,
    val dock: Int?,
    val items: List<ForeignItem>,
    val halfCells: Boolean = false,
    val skipped: Int = 0,
)

object ForeignConverter {
    data class Result(
        val cols: Int,
        val rows: Int,
        val dock: Int,
        val pages: Int,
        val items: List<BackupItem>,
        /** Items the file had that are not on the new home screen (bad rows, empty folders, dock widgets). */
        val skipped: Int,
        /** Some positions are half cells: subgrid positioning must be on. */
        val subgrid: Boolean,
    )

    private const val MIN = 3
    private const val MAX = 12
    private const val MAX_DOCK = 10

    fun convert(l: ForeignLayout): Result {
        val u = if (l.halfCells) 1 else 2
        fun valid(i: ForeignItem) = when (i.type) {
            BackupItem.APP -> i.component?.contains('/') == true
            BackupItem.SHORTCUT -> !i.packageName.isNullOrEmpty() && !i.shortcutId.isNullOrEmpty()
            BackupItem.WIDGET -> i.provider?.contains('/') == true
            BackupItem.FOLDER -> true
            else -> false
        }
        // Folder contents: apps and shortcuts, in the folder's order.
        val children = l.items.filter { it.container.startsWith("folder:") }
            .groupBy { it.container.removePrefix("folder:").toLongOrNull() }
        val kids = HashMap<Long, List<ForeignItem>>()
        fun kidsOf(f: ForeignItem) = kids.getOrPut(f.id) {
            children[f.id].orEmpty().filter { (it.type == BackupItem.APP || it.type == BackupItem.SHORTCUT) && valid(it) }
                .sortedWith(compareBy({ it.rank }, { it.y }, { it.x }, { it.id }))
        }
        fun keep(i: ForeignItem) = valid(i) && (i.type != BackupItem.FOLDER || kidsOf(i).isNotEmpty())

        // Unit rectangles: icons take one cell; widgets keep their size in whole cells.
        fun rect(i: ForeignItem): CellRect {
            val x = (i.x * u).roundToInt().coerceAtLeast(0)
            val y = (i.y * u).roundToInt().coerceAtLeast(0)
            if (i.type != BackupItem.WIDGET) return CellRect(x, y, 2, 2)
            fun span(v: Double) = maxOf(2, ((v * u).roundToInt() + 1) / 2 * 2)
            return CellRect(x, y, span(i.w), span(i.h))
        }

        val desk = l.items.filter { it.container == ForeignItem.DESKTOP && keep(it) }
        val dockItems = l.items.filter { it.container == ForeignItem.DOCK && keep(it) && it.type != BackupItem.WIDGET }
            .sortedWith(compareBy({ it.y }, { it.x }, { it.rank }, { it.id }))
        val rects = desk.associate { it.id to rect(it) }
        fun extent(f: (CellRect) -> Int) = rects.values.maxOfOrNull(f)?.let { ceil(it / 2.0).toInt() }
        val cols = (l.cols ?: extent { it.right } ?: 5).coerceIn(MIN, MAX)
        val rows = (l.rows ?: extent { it.bottom } ?: 6).coerceIn(MIN, MAX)
        val cu = cols * 2
        val ru = rows * 2
        val subgrid = rects.values.any { it.x % 2 != 0 || it.y % 2 != 0 }
        val step = if (subgrid) 1 else 2

        val out = ArrayList<BackupItem>()
        var nextRef = 1L
        fun emit(i: ForeignItem, container: String, page: Int, r: CellRect, rank: Int = 0): Long {
            val ref = nextRef++
            out += BackupItem(
                ref = ref, type = i.type, container = container, page = page, x = r.x, y = r.y, w = r.w, h = r.h, rank = rank,
                user = i.user, component = i.component?.takeIf { i.type == BackupItem.APP },
                packageName = when (i.type) {
                    BackupItem.APP -> i.component!!.substringBefore('/')
                    BackupItem.SHORTCUT -> i.packageName
                    else -> null
                },
                shortcutId = i.shortcutId?.takeIf { i.type == BackupItem.SHORTCUT },
                title = i.title, provider = i.provider?.takeIf { i.type == BackupItem.WIDGET },
            )
            if (i.type == BackupItem.FOLDER) kidsOf(i).forEachIndexed { n, k -> emit(k, "folder:$ref", 0, CellRect(0, 0, 2, 2), n) }
            return ref
        }

        // Desktop: each page keeps its order; an item that does not fit where it was goes to the nearest free place on
        // its page, and anything still left over goes to new pages at the end.
        val screens = desk.map { it.screen }.distinct().sorted()
        val pageOf = screens.withIndex().associate { (n, s) -> s to n }
        val occ = ArrayList<Occupancy>()
        fun occFor(p: Int): Occupancy {
            while (occ.size <= p) occ += Occupancy(cu, ru)
            return occ[p]
        }
        val overflow = ArrayList<Pair<ForeignItem, CellRect>>()
        for (i in desk.sortedWith(compareBy({ pageOf.getValue(it.screen) }, { rects.getValue(it.id).y }, { rects.getValue(it.id).x }))) {
            val p = pageOf.getValue(i.screen)
            val r0 = rects.getValue(i.id)
            val r = CellRect(r0.x, r0.y, minOf(r0.w, cu), minOf(r0.h, ru))
            val o = occFor(p)
            val placed = if (r.fitsIn(cu, ru) && o.isFree(r)) r
                else o.nearestFree(r.w, r.h, r.x.coerceAtMost(cu - r.w), r.y.coerceAtMost(ru - r.h), step)
            if (placed == null) { overflow += i to r; continue }
            o.mark(placed)
            emit(i, BackupItem.WORKSPACE, p, placed)
        }

        // Dock: one row. A slot the item had is kept when it is free; otherwise the next free slot.
        val dock = (l.dock ?: dockItems.size).coerceAtLeast(minOf(dockItems.size, MAX_DOCK)).coerceIn(0, MAX_DOCK)
        val oneRow = dockItems.map { it.y.roundToInt() }.distinct().size <= 1
        val taken = BooleanArray(dock)
        for (i in dockItems) {
            val want = i.x.roundToInt()
            val slot = if (oneRow && want in 0 until dock && !taken[want]) want else taken.indexOfFirst { !it }
            if (slot < 0) { overflow += i to CellRect(0, 0, 2, 2); continue }
            taken[slot] = true
            emit(i, BackupItem.DOCK, 0, CellRect(slot * 2, 0, 2, 2))
        }

        var page = occ.size
        for ((i, r) in overflow) {
            var spot: CellRect? = null
            while (spot == null) {
                spot = occFor(page).firstFree(r.w, r.h, step)
                if (spot == null) page++
            }
            occFor(page).mark(spot)
            emit(i, BackupItem.WORKSPACE, page, spot)
        }

        val used = out.size
        val pages = maxOf(1, (out.filter { it.container == BackupItem.WORKSPACE }.maxOfOrNull { it.page } ?: 0) + 1)
        return Result(cols, rows, dock, pages, out, l.skipped + (l.items.size - used).coerceAtLeast(0), subgrid)
    }
}

/** Launcher3 intent URIs: `#Intent;action=...;component=pkg/.Cls;S.shortcut_id=...;end`. */
object IntentUri {
    fun fields(uri: String?): Map<String, String> {
        if (uri == null) return emptyMap()
        val start = uri.indexOf("#Intent;")
        if (start < 0) return emptyMap()
        val body = uri.substring(start + 8).substringBefore(";end")
        val out = LinkedHashMap<String, String>()
        for (part in body.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            out.putIfAbsent(part.substring(0, eq), decode(part.substring(eq + 1)))
        }
        return out
    }

    /** `pkg/.Cls` becomes `pkg/pkg.Cls`, as ComponentName.flattenToString writes it. */
    fun component(uri: String?): String? {
        val c = fields(uri)["component"] ?: return null
        val pkg = c.substringBefore('/', "")
        val cls = c.substringAfter('/', "")
        if (pkg.isEmpty() || cls.isEmpty()) return null
        return "$pkg/" + if (cls.startsWith('.')) pkg + cls else cls
    }

    private fun decode(s: String): String {
        if ('%' !in s) return s
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { bytes.write(v); i += 3; continue }
            }
            bytes.write(c.toString().toByteArray())
            i++
        }
        return bytes.toString("UTF-8")
    }
}

/** Android SharedPreferences XML (`<int name="x" value="5" />`, `<string name="y">text</string>`). */
object PrefsXml {
    private val ENTRY = Regex(
        "<(string|int|long|float|boolean)\\s+name=\"([^\"]*)\"\\s*(?:value=\"([^\"]*)\"\\s*)?(?:/>|>(.*?)</\\1>)",
        RegexOption.DOT_MATCHES_ALL,
    )

    fun parse(xml: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (m in ENTRY.findAll(xml)) {
            out[unescape(m.groupValues[2])] = unescape(m.groups[3]?.value ?: m.groups[4]?.value ?: "")
        }
        return out
    }

    private fun unescape(s: String): String = if ('&' !in s) s else Regex("&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos);").replace(s) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
            else -> (if (e.startsWith("#x")) e.substring(2).toIntOrNull(16) else e.substring(1).toIntOrNull())
                ?.let { String(Character.toChars(it)) } ?: m.value
        }
    }
}

/** Launcher3's `favorites` table: Nova Launcher, Lawnchair, and launchers that share their layout provider. */
object Launcher3Import {
    private const val DESKTOP = -100L
    private const val HOTSEAT = -101L
    private const val APP = 0L
    private const val LEGACY_SHORTCUT = 1L
    private const val FOLDER = 2L
    private const val WIDGET = 4L
    private const val DEEP_SHORTCUT = 6L

    /** [favorites]: the table's rows. Rows outside the home screen (Nova's drawer groups, predictions) are ignored. */
    fun layout(source: String, favorites: List<Row>, cols: Int?, rows: Int?, dock: Int?, subgrid: Boolean = false): ForeignLayout {
        val items = ArrayList<ForeignItem>()
        var skipped = 0
        // Folders on the home screen or dock; folders in Nova's drawer groups are not home items.
        val folderIds = favorites.filter { it.long("itemtype") == FOLDER && it.long("container").let { c -> c == DESKTOP || c == HOTSEAT } }
            .mapNotNull { it.long("_id") }.toSet()
        for (r in favorites) {
            val id = r.long("_id") ?: continue
            val c = r.long("container") ?: continue
            val container = when {
                c == DESKTOP -> ForeignItem.DESKTOP
                c == HOTSEAT -> ForeignItem.DOCK
                c >= 0 && c in folderIds -> "folder:$c"
                else -> continue
            }
            val profile = r.long("profileid")
            val user = if (profile == null || profile <= 0L) BackupItem.USER_MAIN else "work"
            val intent = r.str("intent")?.replace(Regex("extendedLaunchFlags=0x[0-9a-fA-F]+;"), "")
            val fields = IntentUri.fields(intent)
            val base = ForeignItem(
                id = id, type = "", container = container, screen = r.long("screen") ?: 0,
                x = r.num("cellx") ?: 0.0, y = r.num("celly") ?: 0.0, w = r.num("spanx") ?: 1.0, h = r.num("spany") ?: 1.0,
                rank = r.long("rank")?.toInt() ?: 0, user = user, title = r.str("title"),
            )
            val item = when (r.long("itemtype")) {
                APP -> IntentUri.component(intent)?.let { base.copy(type = BackupItem.APP, component = it) }
                // An old-style shortcut that just starts an app comes over as that app; any other is left out.
                LEGACY_SHORTCUT -> IntentUri.component(intent)
                    ?.takeIf { fields["action"].let { a -> a == null || a == "android.intent.action.MAIN" } }
                    ?.let { base.copy(type = BackupItem.APP, component = it) }
                FOLDER -> base.copy(type = BackupItem.FOLDER)
                WIDGET -> r.str("appwidgetprovider")?.let { p ->
                    val pkg = p.substringBefore('/')
                    val cls = p.substringAfter('/', "")
                    base.copy(type = BackupItem.WIDGET, provider = if (cls.startsWith('.')) "$pkg/$pkg$cls" else p)
                }
                DEEP_SHORTCUT -> {
                    val pkg = fields["package"] ?: IntentUri.component(intent)?.substringBefore('/')
                    val sid = fields["S.shortcut_id"]
                    if (pkg != null && sid != null) base.copy(type = BackupItem.SHORTCUT, packageName = pkg, shortcutId = sid) else null
                }
                else -> null
            }
            if (item == null) skipped++ else items += item
        }
        // Nova with subgrid positioning stores half cells: icons then span two.
        val halfCells = subgrid && items.filter { it.type == BackupItem.APP && it.container == ForeignItem.DESKTOP }
            .let { apps -> apps.isNotEmpty() && apps.count { it.w >= 2.0 } * 2 > apps.size }
        return ForeignLayout(source, cols, rows, dock, items, halfCells, skipped)
    }

    /** Nova's `desktop_grid` is "ROWSxCOLS", sometimes followed by " subgrid"; the dock is `dock_grid_cols`. */
    fun novaGrid(prefs: Map<String, String>): Triple<Int?, Int?, Int?> {
        val m = Regex("(\\d+)x(\\d+)").find(prefs["desktop_grid"].orEmpty())
        val rows = m?.groupValues?.get(1)?.toIntOrNull() ?: prefs["desktop_grid_rows"]?.toIntOrNull()
        val cols = m?.groupValues?.get(2)?.toIntOrNull() ?: prefs["desktop_grid_cols"]?.toIntOrNull()
        return Triple(cols, rows, prefs["dock_grid_cols"]?.toIntOrNull())
    }

    fun novaSubgrid(prefs: Map<String, String>): Boolean =
        prefs["desktop_grid"]?.contains("subgrid", ignoreCase = true) == true || prefs["desktop_subgrid"] == "true"

    /** Lawnchair: the preferences, or the grid in `info.pb` (GridState.grid_size "cols,rows", hotseat_count). */
    fun lawnchairGrid(prefs: Map<String, String>, infoPb: ByteArray?): Triple<Int?, Int?, Int?> {
        var cols = prefs["pref_workspaceColumns"]?.toIntOrNull()
        var rows = prefs["pref_workspaceRows"]?.toIntOrNull()
        var dock = prefs["pref_hotseatColumns"]?.toIntOrNull()
        if (infoPb != null && (cols == null || rows == null)) {
            Protobuf.field(infoPb, 7)?.let { grid ->
                Protobuf.field(grid, 1)?.toString(Charsets.UTF_8)?.split(',')?.let { p ->
                    cols = cols ?: p.getOrNull(0)?.trim()?.toIntOrNull()
                    rows = rows ?: p.getOrNull(1)?.trim()?.toIntOrNull()
                }
                if (dock == null) dock = Protobuf.varint(grid, 2)?.toInt()
            }
        }
        return Triple(cols, rows, dock)
    }
}

/** Just enough protobuf to read one field. */
internal object Protobuf {
    /** The bytes of the first length-delimited field [n], or null. */
    fun field(b: ByteArray, n: Int): ByteArray? = walk(b) { num, wire, start, len -> if (num == n && wire == 2) b.copyOfRange(start, start + len) else null }

    fun varint(b: ByteArray, n: Int): Long? = walk(b) { num, wire, start, _ -> if (num == n && wire == 0) readVarint(b, start).first else null }

    private fun <T> walk(b: ByteArray, f: (Int, Int, Int, Int) -> T?): T? {
        var i = 0
        try {
            while (i < b.size) {
                val (tag, a) = readVarint(b, i)
                i = a
                val num = (tag ushr 3).toInt()
                when (val wire = (tag and 7).toInt()) {
                    0 -> { f(num, 0, i, 0)?.let { return it }; i = readVarint(b, i).second }
                    1 -> i += 8
                    2 -> {
                        val (len, s) = readVarint(b, i)
                        if (s + len > b.size) return null
                        f(num, wire, s, len.toInt())?.let { return it }
                        i = s + len.toInt()
                    }
                    5 -> i += 4
                    else -> return null
                }
            }
        } catch (_: IndexOutOfBoundsException) {
        }
        return null
    }

    private fun readVarint(b: ByteArray, from: Int): Pair<Long, Int> {
        var r = 0L
        var shift = 0
        var i = from
        while (true) {
            val v = b[i++].toInt() and 0xFF
            r = r or ((v and 0x7F).toLong() shl shift)
            if (v < 0x80) return r to i
            shift += 7
            if (shift > 63) throw IndexOutOfBoundsException()
        }
    }
}

/**
 * Smart Launcher 6 (`.slbk`): tables HomeItem, Launchable, Action and Widget in `ginlemon.flower.db`; the grid in
 * the `launcher_profile_#0` JSON preference. Each `configId` in HomeItem is a separate layout (the home grid, the dock,
 * other profiles): the home grid is the layout with the most items and the dock the other layout that fits the dock
 * grid on one screen.
 */
object SmartLauncherImport {
    private const val TYPE_APP = 7L
    private const val TYPE_FOLDER = 9L

    fun layout(homeItems: List<Row>, launchables: List<Row>, actions: List<Row>, widgets: List<Row>, prefs: Map<String, String>): ForeignLayout {
        val profile = prefs["launcher_profile_#0"]?.let { runCatching { Json.parse(it) }.getOrNull() }
        val grid = profile?.let { find(it, "gridUserSettings") }
        val dockGrid = profile?.let { find(it, "dockSettings") }
        val cols = grid?.let { intIn(it, "columns") }
        val rows = grid?.let { intIn(it, "rows") }
        val dockCols = dockGrid?.let { intIn(it, "columns") }
        val dockRows = dockGrid?.let { intIn(it, "rows") } ?: 1

        val action = actions.filter { (it.long("actionid") ?: 1L) == 1L }.associateBy { it.long("idlaunchable") }
        val byParent = launchables.groupBy { it.long("idparentfolderlaunchable") }
        val widgetById = widgets.associateBy { it.long("id") }

        // Which layout is the home grid and which the dock.
        val byConfig = homeItems.groupBy { it.long("configid") ?: 0L }
        val home = byConfig.maxByOrNull { it.value.size }?.key
        val dock = if (dockCols == null) null else byConfig.filter { (k, v) ->
            k != home && v.map { it.long("screen") ?: 0 }.distinct().size == 1 &&
                v.all { (it.num("cellx") ?: 0.0) + (it.num("spanx") ?: 1.0) <= dockCols + 0.01 && (it.num("celly") ?: 0.0) + (it.num("spany") ?: 1.0) <= dockRows + 0.01 }
        }.maxByOrNull { it.value.size }?.key

        val items = ArrayList<ForeignItem>()
        var skipped = 0
        var synthetic = -1L
        fun user(a: Row) = a.long("userid").let { if (it == null || it <= 0L) BackupItem.USER_MAIN else "work" }
        fun launchable(a: Row?, base: ForeignItem): ForeignItem? {
            a ?: return null
            val uri = a.str("intenturi")
            val component = IntentUri.component(uri)
            val sid = a.str("deepshortcutid")
            return when {
                sid != null -> (component?.substringBefore('/') ?: IntentUri.fields(uri)["package"])
                    ?.let { base.copy(type = BackupItem.SHORTCUT, packageName = it, shortcutId = sid, user = user(a), title = a.str("label")) }
                a.long("type") == TYPE_APP && component != null -> base.copy(type = BackupItem.APP, component = component, user = user(a), title = a.str("label"))
                else -> null
            }
        }
        for ((config, container) in listOfNotNull(home?.let { it to ForeignItem.DESKTOP }, dock?.let { it to ForeignItem.DOCK })) {
            for (h in byConfig[config].orEmpty()) {
                val base = ForeignItem(
                    id = synthetic--, type = "", container = container, screen = h.long("screen") ?: 0,
                    x = h.num("cellx") ?: 0.0, y = h.num("celly") ?: 0.0, w = h.num("spanx") ?: 1.0, h = h.num("spany") ?: 1.0,
                )
                val widgetId = h.long("idwidget")?.takeIf { it > 0 }
                val launchableId = h.long("idlaunchable")?.takeIf { it > 0 }
                when {
                    widgetId != null -> {
                        val provider = widgetById[widgetId]?.let(::widgetProvider)
                        if (provider != null) items += base.copy(type = BackupItem.WIDGET, provider = provider) else skipped++
                    }
                    launchableId != null -> {
                        val a = action[launchableId]
                        if (a?.long("type") == TYPE_FOLDER) {
                            items += base.copy(id = launchableId, type = BackupItem.FOLDER, title = a.str("label"))
                            for (k in byParent[launchableId].orEmpty()) {
                                val kid = launchable(action[k.long("id")], ForeignItem(synthetic--, "", "folder:$launchableId", rank = k.long("position")?.toInt() ?: 0))
                                if (kid != null) items += kid else skipped++
                            }
                        } else {
                            val item = launchable(a, base)
                            if (item != null) items += item else skipped++
                        }
                    }
                    else -> skipped++
                }
            }
        }
        return ForeignLayout("Smart Launcher", cols, rows, dockCols?.let { it * dockRows }, items, halfCells = false, skipped = skipped)
    }

    /** The widget's provider from whichever column holds a component name. */
    private fun widgetProvider(w: Row): String? {
        val preferred = listOf("provider", "providername", "component", "componentname", "appwidgetprovider")
        val text = preferred.firstNotNullOfOrNull { w.str(it) } ?: w.values.filterIsInstance<String>().firstOrNull { COMPONENT.matches(it) }
        val c = text?.let { IntentUri.component(it) ?: it.removePrefix("ComponentInfo{").removeSuffix("}") } ?: return null
        if (!COMPONENT.matches(c)) return null
        val pkg = c.substringBefore('/')
        val cls = c.substringAfter('/')
        return if (cls.startsWith('.')) "$pkg/$pkg$cls" else c
    }

    private val COMPONENT = Regex("[A-Za-z][\\w.]*/[\\w.$]+")

    private fun find(j: Json, key: String): Json.Obj? {
        when (j) {
            is Json.Obj -> {
                (j[key] as? Json.Obj)?.let { return it }
                for (v in j.fields.values) find(v, key)?.let { return it }
            }
            is Json.Arr -> for (v in j.items) find(v, key)?.let { return it }
            else -> {}
        }
        return null
    }

    private fun intIn(o: Json.Obj, key: String): Int? = (o[key] as? Json.Num)?.value?.toInt()
}
