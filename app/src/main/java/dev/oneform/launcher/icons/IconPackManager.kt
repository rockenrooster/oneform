package dev.oneform.launcher.icons

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import dev.oneform.launcher.core.iconpack.AppFilter
import dev.oneform.launcher.core.iconpack.AppFilterParser
import dev.oneform.launcher.core.iconpack.XmlEvents
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.ConcurrentHashMap

/**
 * Installed icon packs (R8): discovery through the intents launchers use, each pack's `appfilter.xml` parsed once and
 * cached per pack version, drawables by name. Any background thread; [installed] also on main (one PM query).
 */
class IconPackManager(context: Context) {
    private val app = context.applicationContext
    private val pm = app.packageManager

    data class Pack(val packageName: String, val label: String)

    private class Loaded(val version: Long, val res: Resources, val filter: AppFilter)

    private val loaded = ConcurrentHashMap<String, Loaded>()

    fun installed(): List<Pack> {
        val seen = LinkedHashMap<String, Pack>()
        for (action in ACTIONS) {
            val intent = Intent(action)
            for (ri in runCatching { pm.queryIntentActivities(intent, PackageManager.GET_META_DATA) }.getOrDefault(emptyList())) {
                val pkg = ri.activityInfo.packageName
                if (pkg !in seen) seen[pkg] = Pack(pkg, ri.loadLabel(pm).toString())
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun isInstalled(pkg: String): Boolean = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess

    fun version(pkg: String): Long = runCatching { pm.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(-1L)

    private fun load(pkg: String): Loaded? {
        val v = version(pkg)
        if (v < 0) {
            loaded.remove(pkg)
            return null
        }
        loaded[pkg]?.takeIf { it.version == v }?.let { return it }
        val res = runCatching { pm.getResourcesForApplication(pkg) }.getOrNull() ?: return null
        val filter = readFilter(res, pkg) ?: AppFilter()
        return Loaded(v, res, filter).also { loaded[pkg] = it }
    }

    fun filter(pkg: String): AppFilter? = load(pkg)?.filter

    fun drawable(pkg: String, name: String, dpi: Int): Drawable? {
        val l = load(pkg) ?: return null
        @Suppress("DiscouragedApi")
        val id = l.res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 }
            ?: l.res.getIdentifier(name, "mipmap", pkg).takeIf { it != 0 } ?: return null
        return runCatching { l.res.getDrawableForDensity(id, dpi, null) }.getOrNull()
    }

    /** The drawables a pack offers for "Choose icon": `drawable.xml` when present, else its mapped drawables. */
    fun allDrawables(pkg: String): List<String> {
        val l = load(pkg) ?: return emptyList()
        @Suppress("DiscouragedApi")
        val id = l.res.getIdentifier("drawable", "xml", pkg)
        val names = LinkedHashSet<String>()
        if (id != 0) runCatching {
            val p = l.res.getXml(id)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "item") p.getAttributeValue(null, "drawable")?.let { names += it }
            }
        }
        if (names.isEmpty()) names += l.filter.items.values
        return names.filter { n -> n.isNotBlank() }
    }

    /** `res/xml/appfilter.xml`, else `assets/appfilter.xml`. */
    private fun readFilter(res: Resources, pkg: String): AppFilter? {
        @Suppress("DiscouragedApi")
        val id = res.getIdentifier("appfilter", "xml", pkg)
        if (id != 0) return runCatching { res.getXml(id).use { AppFilterParser.parse(PullEvents(it)) } }.getOrNull()
        return runCatching {
            res.assets.open("appfilter.xml").use { input ->
                val p = Xml.newPullParser()
                p.setInput(input, null)
                AppFilterParser.parse(PullEvents(p))
            }
        }.getOrNull()
    }

    private class PullEvents(private val p: XmlPullParser) : XmlEvents {
        override fun next(): Int = p.next()   // same constants as XmlEvents
        override val name: String? get() = p.name
        override fun attr(name: String): String? = p.getAttributeValue(null, name)
    }

    companion object {
        /** The actions icon packs answer (R8; the set Lawnchair and Kvaesitso query). */
        val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "org.adw.launcher.icons.ACTION_PICK_ICON",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme",
            "com.fede.launcher.THEME_ICONPACK",
            "com.dlto.atom.launcher.THEME",
            "net.oneplus.launcher.icons.ACTION_PICK_ICON",
        )
    }
}
