package dev.oneform.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import dev.oneform.launcher.core.icons.IconStyle
import dev.oneform.launcher.model.AppEntry
import java.io.File
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The four icon shapes (DESIGN 2.2) as paths in a [size] square. */
object IconShapes {
    fun path(shape: String, size: Float, out: Path = Path()): Path {
        out.reset()
        when (shape) {
            "circle" -> out.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            "rounded" -> out.addRoundRect(0f, 0f, size, size, size * 0.2f, size * 0.2f, Path.Direction.CW)
            "squircle" -> squircle(size, out)
            else -> {
                // The device's own mask (OxygenOS, Pixel, ...), from an adaptive icon in a 100 x 100 viewport.
                val mask = AdaptiveIconDrawable(ColorDrawable(Color.BLACK), ColorDrawable(Color.BLACK)).iconMask
                if (mask.isEmpty) squircle(size, out)
                else out.set(mask).also { out.transform(Matrix().apply { setScale(size / 100f, size / 100f) }) }
            }
        }
        return out
    }

    /** A superellipse, |x|^n + |y|^n = 1 with n = 5, sampled. */
    private fun squircle(size: Float, out: Path) {
        val r = size / 2f
        val n = 5.0
        val steps = 96
        for (i in 0..steps) {
            val t = 2 * Math.PI * i / steps
            val c = Math.cos(t)
            val s = Math.sin(t)
            val x = r + r * Math.signum(c) * Math.abs(c).pow(2.0 / n)
            val y = r + r * Math.signum(s) * Math.abs(s).pow(2.0 / n)
            if (i == 0) out.moveTo(x.toFloat(), y.toFloat()) else out.lineTo(x.toFloat(), y.toFloat())
        }
        out.close()
    }
}

/**
 * One icon through the whole pipeline (PLAN 09 T1, T2): the user's override, else the icon pack's mapping (calendar
 * icons follow the date), else the system icon shaped, normalised and optionally themed, with the pack's back, mask
 * and upon for unmapped apps. Any background thread; returns a software bitmap.
 */
class IconRenderer(context: Context, private val packs: IconPackManager) {
    private val app = context.applicationContext
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dstOut = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

    val overrideDir: File get() = File(app.filesDir, "icon-overrides")

    /** The calendar day an icon depends on (pack calendars), for the cache version; null when it doesn't. */
    fun calendarDay(entry: AppEntry, style: IconStyle, override: String?): Int? {
        if (override != null) return null
        val pack = style.pack ?: return null
        val filter = packs.filter(pack) ?: return null
        return if (filter.calendarFor(entry.key.component.flattenToString()) != null) Calendar.getInstance().get(Calendar.DAY_OF_MONTH) else null
    }

    /** [renderPlain], with Android's work or private profile badge on apps of other profiles (PLAN 10 T4). */
    fun render(entry: AppEntry, size: Int, style: IconStyle, override: String?): Bitmap {
        val plain = renderPlain(entry, size, style, override)
        if (entry.key.user == android.os.Process.myUserHandle()) return plain
        val badged = runCatching {
            app.packageManager.getUserBadgedIcon(android.graphics.drawable.BitmapDrawable(app.resources, plain), entry.key.user)
        }.getOrNull() ?: return plain
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        badged.setBounds(0, 0, size, size)
        badged.draw(Canvas(out))
        plain.recycle()
        return out
    }

    private fun renderPlain(entry: AppEntry, size: Int, style: IconStyle, override: String?): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val dpi = dpiFor(size)
        val component = entry.key.component.flattenToString()

        // 1. The user's choice for this app.
        if (override != null && drawOverride(canvas, override, size, style)) return out

        // 2. The icon pack.
        val pack = style.pack
        val filter = pack?.let { packs.filter(it) }
        if (pack != null && filter != null) {
            val calendar = filter.calendarFor(component)?.let { it + Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }
            val name = calendar ?: filter.drawableFor(component)
            val d = name?.let { packs.drawable(pack, it, dpi) }
            if (d != null) {
                d.setBounds(0, 0, size, size)
                d.draw(canvas)
                return out
            }
        }

        val system = entry.info.getIcon(dpi) ?: entry.info.getBadgedIcon(dpi)

        // 3. Themed (system icons only, as Android does).
        if (style.themed) {
            drawThemed(canvas, system, size, style)
            return out
        }

        // 4. Unmapped app with the pack's treatment: back, the icon scaled and cut by the mask, upon.
        if (pack != null && filter != null && filter.hasFallback) {
            filter.pick(filter.backs, component)?.let { packs.drawable(pack, it, dpi) }?.let { it.setBounds(0, 0, size, size); it.draw(canvas) }
            val layer = canvas.saveLayer(0f, 0f, size.toFloat(), size.toFloat(), null)
            val inner = (size * filter.scale).roundToInt().coerceAtLeast(1)
            val off = (size - inner) / 2f
            canvas.save()
            canvas.translate(off, off)
            drawSystem(canvas, system, inner, style.shape)
            canvas.restore()
            filter.pick(filter.masks, component)?.let { packs.drawable(pack, it, dpi) }?.let { mask ->
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                mask.setBounds(0, 0, size, size)
                mask.draw(Canvas(b))
                canvas.drawBitmap(b, 0f, 0f, dstOut)
                b.recycle()
            }
            canvas.restoreToCount(layer)
            filter.pick(filter.upons, component)?.let { packs.drawable(pack, it, dpi) }?.let { it.setBounds(0, 0, size, size); it.draw(canvas) }
            return out
        }

        // 5. The system icon in the chosen shape.
        drawSystem(canvas, system, size, style.shape)
        return out
    }

    /** A system drawable through the shape and normalisation only (instrumented `IconNormalizerTest`). */
    fun renderDrawable(d: Drawable, size: Int, shape: String): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawSystem(Canvas(out), d, size, shape)
        return out
    }

    private fun dpiFor(size: Int): Int = max(app.resources.displayMetrics.densityDpi, (size * 160f / 48f).toInt())

    /** "pack:<package>:<drawable>" or "file:<name>". */
    private fun drawOverride(canvas: Canvas, spec: String, size: Int, style: IconStyle): Boolean {
        when {
            spec.startsWith("pack:") -> {
                val rest = spec.removePrefix("pack:")
                val pkg = rest.substringBefore(':')
                val name = rest.substringAfter(':', "")
                val d = packs.drawable(pkg, name, dpiFor(size)) ?: return false
                d.setBounds(0, 0, size, size)
                d.draw(canvas)
                return true
            }
            spec.startsWith("file:") -> {
                val file = File(overrideDir, spec.removePrefix("file:"))
                val b = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() ?: return false
                val path = IconShapes.path(style.shape, size.toFloat())
                canvas.save()
                canvas.clipPath(path)
                // Centre-crop into the square.
                val side = min(b.width, b.height)
                val src = Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2)
                canvas.drawBitmap(b, src, RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
                canvas.restore()
                b.recycle()
                return true
            }
        }
        return false
    }

    /** Adaptive icons through the shape (the system shape uses the drawable's own mask); legacy icons normalised. */
    private fun drawSystem(canvas: Canvas, d: Drawable, size: Int, shape: String) {
        if (d is AdaptiveIconDrawable) {
            if (shape == IconStyle.SYSTEM) {
                d.setBounds(0, 0, size, size)
                d.draw(canvas)
                return
            }
            canvas.save()
            canvas.clipPath(IconShapes.path(shape, size.toFloat()))
            val inset = size / 4   // layers are 108 dp for a 72 dp viewport: 1.5 x the icon
            d.background?.let { it.setBounds(-inset, -inset, size + inset, size + inset); it.draw(canvas) }
            d.foreground?.let { it.setBounds(-inset, -inset, size + inset, size + inset); it.draw(canvas) }
            canvas.restore()
            return
        }
        drawLegacy(canvas, d, size, shape)
    }

    /**
     * Legacy icons: drawn so their visible bounds match adaptive icons (bounds scan). With a chosen shape they sit on
     * a plate of their own lightened dominant colour, as Pixel and OxygenOS do.
     */
    private fun drawLegacy(canvas: Canvas, d: Drawable, size: Int, shape: String) {
        val tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(tmp))
        val vis = visibleBounds(tmp) ?: run { canvas.drawBitmap(tmp, 0f, 0f, paint); tmp.recycle(); return }
        val plate = shape != IconStyle.SYSTEM
        val target = size * (if (plate) 0.70f else 0.92f)
        val scale = target / max(vis.width(), vis.height())
        val dst = RectF(0f, 0f, vis.width() * scale, vis.height() * scale)
        dst.offset((size - dst.width()) / 2f, (size - dst.height()) / 2f)
        if (plate) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighten(dominant(tmp)) }
            canvas.drawPath(IconShapes.path(shape, size.toFloat()), p)
        }
        canvas.drawBitmap(tmp, vis, dst, paint)
        tmp.recycle()
    }

    /** Themed (DESIGN 2.4): the monochrome layer on an accent-container plate; a silhouette when there is none. */
    private fun drawThemed(canvas: Canvas, d: Drawable, size: Int, style: IconStyle) {
        val shape = if (style.shape == IconStyle.SYSTEM) IconStyle.SYSTEM else style.shape
        val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.plate }
        canvas.drawPath(IconShapes.path(shape, size.toFloat()), plate)
        val inset = size / 4
        val mono = if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) d.monochrome else null
        if (mono != null) {
            canvas.save()
            canvas.clipPath(IconShapes.path(shape, size.toFloat()))
            mono.mutate()
            mono.setTint(style.glyph)
            mono.setBounds(-inset, -inset, size + inset, size + inset)
            mono.draw(canvas)
            canvas.restore()
            return
        }
        // Fallback: the foreground (or the whole legacy icon) as a single-tone silhouette, a little smaller.
        val tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(tmp)
        if (d is AdaptiveIconDrawable && d.foreground != null) {
            d.foreground.setBounds(-inset, -inset, size + inset, size + inset)
            d.foreground.draw(c)
        } else {
            val s = (size * 0.6f).roundToInt()
            val o = (size - s) / 2
            d.setBounds(o, o, o + s, o + s)
            d.draw(c)
        }
        val tint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(style.glyph, PorterDuff.Mode.SRC_IN)
        }
        canvas.save()
        canvas.clipPath(IconShapes.path(shape, size.toFloat()))
        canvas.scale(0.8f, 0.8f, size / 2f, size / 2f)
        canvas.drawBitmap(tmp, 0f, 0f, tint)
        canvas.restore()
        tmp.recycle()
    }

    private fun visibleBounds(b: Bitmap): Rect? {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var btm = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (px[y * w + x] ushr 24 > 24) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > btm) btm = y
            }
        }
        return if (r < 0) null else Rect(l, t, r + 1, btm + 1)
    }

    private fun dominant(b: Bitmap): Int {
        var r = 0L; var g = 0L; var bl = 0L; var n = 0L
        val step = max(1, b.width / 24)
        for (y in 0 until b.height step step) for (x in 0 until b.width step step) {
            val c = b.getPixel(x, y)
            if (Color.alpha(c) < 200) continue
            r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
        }
        return if (n == 0L) Color.WHITE else Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }

    private fun lighten(c: Int): Int {
        fun ch(v: Int) = (v + (255 - v) * 0.82f).roundToInt()
        return Color.rgb(ch(Color.red(c)), ch(Color.green(c)), ch(Color.blue(c)))
    }
}
