package dev.oneform.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.ComponentKey
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * System icons rendered to bitmaps at the current icon size (PLAN 6.4; packs, shapes and the `icons.db` cache come in
 * phases 02 and 09). Bitmaps live in a byte-sized LRU; views that show an icon hold their own reference.
 */
class IconLoader(context: Context) {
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

    /** Edge length of rendered icons in px. Changing it drops the cache. */
    @Volatile var sizePx: Int = 0
        set(value) {
            if (field != value) {
                field = value
                cache.evictAll()
            }
        }

    fun peek(key: ComponentKey): Bitmap? = cache.get(key)

    /** Renders on the calling thread (never main) unless cached. */
    fun loadSync(entry: AppEntry): Bitmap {
        cache.get(entry.key)?.let { return it }
        val bitmap = render(entry)
        cache.put(entry.key, bitmap)
        return bitmap
    }

    /** Renders on an icon thread; [onLoaded] runs on the main thread. */
    fun loadAsync(entry: AppEntry, onLoaded: (ComponentKey, Bitmap) -> Unit) {
        cache.get(entry.key)?.let { onLoaded(entry.key, it); return }
        synchronized(inFlight) { if (!inFlight.add(entry.key)) return }
        executor.execute {
            val bitmap = runCatching { loadSync(entry) }.getOrNull()
            synchronized(inFlight) { inFlight.remove(entry.key) }
            if (bitmap != null) main.post { onLoaded(entry.key, bitmap) }
        }
    }

    private fun render(entry: AppEntry): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val metrics = app.resources.displayMetrics
        // Ask for a density whose 48 dp icon is at least as large as the bitmap.
        val dpi = maxOf(metrics.densityDpi, (size * 160f / 48f).toInt())
        val drawable = entry.info.getIcon(dpi) ?: entry.info.getBadgedIcon(dpi)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private companion object {
        const val CACHE_BYTES = 16 * 1024 * 1024
    }
}
