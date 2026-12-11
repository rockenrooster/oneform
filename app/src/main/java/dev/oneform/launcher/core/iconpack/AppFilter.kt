package dev.oneform.launcher.core.iconpack

/**
 * An icon pack's `appfilter.xml` (R8): component -> drawable mappings, calendar prefixes, dynamic clocks, and the
 * fallback treatment for unmapped apps (`iconback`, `iconmask`, `iconupon`, `scale`). Plain Kotlin.
 */
data class AppFilter(
    /** "package/fully.qualified.Class" -> drawable name. */
    val items: Map<String, String> = emptyMap(),
    /** Component -> drawable prefix; the icon is `prefix + day` (calendar_1 .. calendar_31). */
    val calendars: Map<String, String> = emptyMap(),
    /** Component -> drawable of a dynamic clock (drawn static, R8). */
    val clocks: Map<String, String> = emptyMap(),
    val backs: List<String> = emptyList(),
    val masks: List<String> = emptyList(),
    val upons: List<String> = emptyList(),
    val scale: Float = 1f,
) {
    private val byPackage: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for ((c, d) in items) m.putIfAbsent(c.substringBefore('/'), d)
        m
    }

    /** The pack's drawable for [component] ("package/Class"): exact match first, then any entry of the same package. */
    fun drawableFor(component: String): String? = items[component] ?: byPackage[component.substringBefore('/')]

    fun calendarFor(component: String): String? = calendars[component]

    val hasFallback: Boolean get() = backs.isNotEmpty() || masks.isNotEmpty() || upons.isNotEmpty() || scale != 1f

    /** A stable pick from several backs or masks for one app (packs may offer variants). */
    fun pick(list: List<String>, component: String): String? =
        if (list.isEmpty()) null else list[Math.floorMod(component.hashCode(), list.size)]
}

/** The few pull-parser calls the parser needs; Android's XmlPullParser and the JDK's StAX both fit. */
interface XmlEvents {
    /** Advances; returns [START_TAG], [END_TAG], [END_DOCUMENT] or something else. */
    fun next(): Int
    val name: String?
    fun attr(name: String): String?

    companion object {
        const val START_TAG = 2
        const val END_TAG = 3
        const val END_DOCUMENT = 1
    }
}

object AppFilterParser {
    /** Tolerant: malformed components and unknown tags are skipped; the first mapping of a component wins. */
    fun parse(xml: XmlEvents): AppFilter {
        val items = LinkedHashMap<String, String>()
        val calendars = LinkedHashMap<String, String>()
        val clocks = LinkedHashMap<String, String>()
        val backs = ArrayList<String>()
        val masks = ArrayList<String>()
        val upons = ArrayList<String>()
        var scale = 1f
        while (true) {
            val e = runCatching { xml.next() }.getOrElse { break }
            if (e == XmlEvents.END_DOCUMENT) break
            if (e != XmlEvents.START_TAG) continue
            when (xml.name) {
                "item" -> {
                    val c = component(xml.attr("component")) ?: continue
                    val d = xml.attr("drawable")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    items.putIfAbsent(c, d)
                }
                "calendar" -> {
                    val c = component(xml.attr("component")) ?: continue
                    val p = xml.attr("prefix")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    calendars.putIfAbsent(c, p)
                }
                "dynamic-clock" -> {
                    val d = xml.attr("drawable")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    // A dynamic clock is tied to the item that uses the same drawable.
                    items.entries.firstOrNull { it.value == d }?.let { clocks.putIfAbsent(it.key, d) }
                }
                "iconback" -> backs += images(xml)
                "iconmask" -> masks += images(xml)
                "iconupon" -> upons += images(xml)
                "scale" -> xml.attr("factor")?.toFloatOrNull()?.takeIf { it > 0f && it <= 2f }?.let { scale = it }
            }
        }
        return AppFilter(items, calendars, clocks, backs, masks, upons, scale)
    }

    /** `img`, `img1` .. `img9` attributes of a back/mask/upon tag. */
    private fun images(xml: XmlEvents): List<String> =
        (listOf("img") + (1..9).map { "img$it" }).mapNotNull { xml.attr(it)?.trim()?.takeIf { s -> s.isNotEmpty() } }

    /**
     * `ComponentInfo{com.app/com.app.Main}` or `ComponentInfo{com.app/.Main}` -> "com.app/com.app.Main". Anything
     * else (":LAUNCHER_ACTION_APP_DRAWER", missing braces or slash) is null.
     */
    fun component(raw: String?): String? {
        val s = raw?.trim() ?: return null
        if (!s.startsWith("ComponentInfo{") || !s.endsWith("}")) return null
        val inner = s.substring("ComponentInfo{".length, s.length - 1).trim()
        val slash = inner.indexOf('/')
        if (slash <= 0 || slash == inner.length - 1) return null
        val pkg = inner.substring(0, slash).trim()
        var cls = inner.substring(slash + 1).trim()
        if (cls.startsWith(".")) cls = pkg + cls
        if (pkg.isEmpty() || cls.isEmpty() || pkg.contains(' ') || cls.contains(' ')) return null
        return "$pkg/$cls"
    }
}
