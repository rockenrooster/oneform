package dev.oneform.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import dev.oneform.launcher.data.IconDb
import dev.oneform.launcher.data.UserSerials
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.ComponentKey
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Icons at the current size (PLAN 6.4): memory LRU -> `icons.db` -> rendered from the system icon. The model keeps
 * `icons.db` current (it knows package update times); this class only reads it. Views that show an icon hold their
 * own reference, so the LRU only bounds what is not on screen. Rendering (shape, pack, themed, overrides) is
 * [IconRenderer]'s (phase 09).
 */
class IconLoader(context: Context, private val serials: UserSerials) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val threadCount = AtomicInteger()
    private val executor = Executors.newFixedThreadPool(2) { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "of-icons-${threadCount.incrementAndGet()}")
    }
    private val cache = object : LruCache<ComponentKey, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: ComponentKey, value: Bitmap) = value.allocationByteCount
    }
    private val inFlight = HashSet<ComponentKey>()

    /** Set by the model after the unlock. */
    @Volatile var iconDb: IconDb? = null

    val packs = IconPackManager(app)
    val renderer = IconRenderer(app, packs)

    /** Set by the model from the settings and the palette. A change re-renders through the cache versions. */
    @Volatile var style = dev.oneform.launcher.core.icons.IconStyle()
        set(value) {
            if (field != value) {
                field = value
                cache.evictAll()
            }
        }

    /** The user's icon choices (`overrides.icon`) by app. */
    @Volatile var overrides: Map<ComponentKey, String> = emptyMap()

    /** Icons rendered since the process started (a cold start without changes renders none: `dump`). */
    val renders = AtomicInteger()
    val memoryBytes: Int get() = cache.size()

    /** The cache version for [entry] (`IconKeyTest`): app update, size, style, override, calendar day. */
    fun version(entry: AppEntry, appUpdate: Long): String {
        val o = overrides[entry.key]
        return dev.oneform.launcher.core.icons.IconStyle.version(appUpdate, sizePx, style, o, renderer.calendarDay(entry, style, o))
    }

    fun forget(key: ComponentKey) {
        cache.remove(key)
    }

    /** Edge length of rendered icons in px. Changing it drops the memory cache. */
    @Volatile var sizePx: Int = 0
        set(value) {
            if (field != value) {
                field = value
                cache.evictAll()
            }
        }

    fun peek(key: ComponentKey): Bitmap? = cache.get(key)

    /** Memory pressure: the LRU lets go; icons on screen stay with their views, the rest reload from `icons.db`. */
    fun trim() = cache.evictAll()

    /** Caches [bitmap] as a hardware bitmap. The caller hands it over: a software [bitmap] is recycled. */
    fun put(key: ComponentKey, bitmap: Bitmap) {
        cache.put(key, toHardware(bitmap))
    }

    /**
     * Hardware bitmaps live in graphics memory and are uploaded here, on a background thread, instead of on the render
     * thread the first time a page is drawn (that upload was a 46 ms frame on the first swipe to a page). They cannot
     * be drawn into a software canvas: icons.db is written from the software original before this. The software
     * original is recycled at once rather than left for the GC (its pixels are native memory).
     */
    private fun toHardware(bitmap: Bitmap): Bitmap {
        if (bitmap.config == Bitmap.Config.HARDWARE) return bitmap
        val hw = bitmap.copy(Bitmap.Config.HARDWARE, false) ?: return bitmap
        bitmap.recycle()
        return hw
    }

    fun dbKey(key: ComponentKey) = IconDb.Key(key.component.flattenToString(), serials.serial(key.user))

    /**
     * Decodes the cached bitmaps of [keys] from `icons.db` into memory. Returns the keys found. [hardware] false is for
     * the first frame: a hardware copy costs an allocation and upload per icon before the first draw (+120 ms for one
     * page on the emulator), while software bitmaps upload during that draw anyway. Everything else is hardware, so
     * later pages never upload on the render thread.
     */
    fun preload(keys: Collection<ComponentKey>, hardware: Boolean = true): Set<ComponentKey> {
        val db = iconDb ?: return emptySet()
        val wanted = keys.filter { cache.get(it) == null }
        if (wanted.isEmpty()) return keys.toSet()
        val byDbKey = wanted.associateBy { dbKey(it) }
        val found = HashSet<ComponentKey>(keys.size)
        keys.filterTo(found) { cache.get(it) != null }
        for ((k, entry) in db.get(byDbKey.keys)) {
            val bitmap = IconDb.decode(entry.bitmap) ?: continue
            if (bitmap.width != sizePx) continue
            val key = byDbKey.getValue(k)
            cache.put(key, if (hardware) toHardware(bitmap) else bitmap)
            found += key
        }
        return found
    }

    /** Memory, then `icons.db`, then rendered; on the calling thread (never main). */
    fun loadSync(entry: AppEntry): Bitmap {
        cache.get(entry.key)?.let { return it }
        if (preload(listOf(entry.key)).contains(entry.key)) cache.get(entry.key)?.let { return it }
        val bitmap = toHardware(render(entry))
        cache.put(entry.key, bitmap)
        return bitmap
    }

    /** Loads on an icon thread; [onLoaded] runs on the main thread. */
    fun loadAsync(entry: AppEntry, onLoaded: (ComponentKey, Bitmap) -> Unit) {
        cache.get(entry.key)?.let { onLoaded(entry.key, it); return }
        synchronized(inFlight) { if (!inFlight.add(entry.key)) return }
        executor.execute {
            val bitmap = runCatching { loadSync(entry) }.getOrNull()
            synchronized(inFlight) { inFlight.remove(entry.key) }
            if (bitmap != null) main.post { onLoaded(entry.key, bitmap) }
        }
    }

    /** Renders [entry] at [sizePx] through the current style; any background thread. */
    fun render(entry: AppEntry): Bitmap {
        renders.incrementAndGet()
        return renderer.render(entry, sizePx.coerceAtLeast(1), style, overrides[entry.key])
    }

    private companion object {
        const val CACHE_BYTES = 16 * 1024 * 1024
    }
}
