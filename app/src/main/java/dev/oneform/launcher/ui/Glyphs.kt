package dev.oneform.launcher.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt

/**
 * The few line glyphs OneForm draws (24 dp grid, stroke 1.8, round caps, as the mockup's `svg.u`): no icon font or
 * vector resources on the home screen's start path.
 */
class GlyphDrawable(private val glyph: Glyph, private val sizePx: Int, @ColorInt color: Int) : Drawable() {
    enum class Glyph { WIDGETS, WALLPAPER, GRID, SETTINGS, HOME, TRASH, PLUS, MINUS, CHECK, CLOSE, INFO, EDIT, HANDLE, SEARCH, MORE,
        DOCK, APPS, SHAPES, FOLDER, GESTURE, BELL, ARCHIVE, BACK, CHEVRON, HIDE, SHOW, LOCK, EQUALS, PERSON, IMPORT }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }
    private val path = Path()
    private val r = RectF()

    fun setColor(@ColorInt color: Int) {
        paint.color = color
        invalidateSelf()
    }

    override fun getIntrinsicWidth() = sizePx
    override fun getIntrinsicHeight() = sizePx

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = minOf(b.width(), b.height()) / 24f
        val ox = b.left + (b.width() - 24f * s) / 2f
        val oy = b.top + (b.height() - 24f * s) / 2f
        paint.strokeWidth = 1.8f * s
        fun x(v: Float) = ox + v * s
        fun y(v: Float) = oy + v * s
        path.reset()
        when (glyph) {
            Glyph.WIDGETS -> {
                for ((cx, cy) in listOf(4f to 4f, 13f to 4f, 4f to 13f)) {
                    r.set(x(cx), y(cy), x(cx + 7f), y(cy + 7f)); canvas.drawRoundRect(r, 1.5f * s, 1.5f * s, paint)
                }
                path.moveTo(x(16.5f), y(13f)); path.lineTo(x(16.5f), y(20f))
                path.moveTo(x(13f), y(16.5f)); path.lineTo(x(20f), y(16.5f))
            }
            Glyph.WALLPAPER -> {
                r.set(x(3f), y(4f), x(21f), y(20f)); canvas.drawRoundRect(r, 2f * s, 2f * s, paint)
                path.moveTo(x(3.5f), y(17f)); path.lineTo(x(9f), y(11f)); path.lineTo(x(13f), y(15f))
                path.lineTo(x(16f), y(12.5f)); path.lineTo(x(20.5f), y(17f))
                canvas.drawCircle(x(15.5f), y(8.5f), 1.5f * s, paint)
            }
            Glyph.GRID -> {
                r.set(x(4f), y(4f), x(20f), y(20f)); canvas.drawRoundRect(r, 2f * s, 2f * s, paint)
                path.moveTo(x(9.33f), y(4f)); path.lineTo(x(9.33f), y(20f))
                path.moveTo(x(14.67f), y(4f)); path.lineTo(x(14.67f), y(20f))
                path.moveTo(x(4f), y(9.33f)); path.lineTo(x(20f), y(9.33f))
                path.moveTo(x(4f), y(14.67f)); path.lineTo(x(20f), y(14.67f))
            }
            Glyph.SETTINGS -> {
                canvas.drawCircle(x(12f), y(12f), 3f * s, paint)
                canvas.drawCircle(x(12f), y(12f), 7f * s, paint)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val c = Math.cos(a).toFloat()
                    val sn = Math.sin(a).toFloat()
                    path.moveTo(x(12f + 7f * c), y(12f + 7f * sn)); path.lineTo(x(12f + 9.5f * c), y(12f + 9.5f * sn))
                }
            }
            Glyph.HOME -> {
                path.moveTo(x(4f), y(11f)); path.lineTo(x(12f), y(4f)); path.lineTo(x(20f), y(11f))
                path.moveTo(x(6f), y(9.5f)); path.lineTo(x(6f), y(20f)); path.lineTo(x(18f), y(20f)); path.lineTo(x(18f), y(9.5f))
            }
            Glyph.TRASH -> {
                path.moveTo(x(4f), y(7f)); path.lineTo(x(20f), y(7f))
                path.moveTo(x(9f), y(7f)); path.lineTo(x(9f), y(4f)); path.lineTo(x(15f), y(4f)); path.lineTo(x(15f), y(7f))
                path.moveTo(x(6f), y(7f)); path.lineTo(x(7f), y(20f)); path.lineTo(x(17f), y(20f)); path.lineTo(x(18f), y(7f))
            }
            Glyph.PLUS -> {
                path.moveTo(x(12f), y(5f)); path.lineTo(x(12f), y(19f)); path.moveTo(x(5f), y(12f)); path.lineTo(x(19f), y(12f))
            }
            Glyph.MINUS -> { path.moveTo(x(5f), y(12f)); path.lineTo(x(19f), y(12f)) }
            Glyph.CHECK -> { path.moveTo(x(5f), y(12.5f)); path.lineTo(x(10f), y(17.5f)); path.lineTo(x(19f), y(7f)) }
            Glyph.INFO -> {
                canvas.drawCircle(x(12f), y(12f), 9f * s, paint)
                path.moveTo(x(12f), y(11f)); path.lineTo(x(12f), y(16.5f))
                canvas.drawCircle(x(12f), y(7.8f), 0.6f * s, paint)
            }
            Glyph.EDIT -> {
                path.moveTo(x(4f), y(20f)); path.lineTo(x(8f), y(19f)); path.lineTo(x(19f), y(8f))
                path.lineTo(x(16f), y(5f)); path.lineTo(x(5f), y(16f)); path.close()
                path.moveTo(x(14f), y(7f)); path.lineTo(x(17f), y(10f))
            }
            Glyph.SEARCH -> {
                canvas.drawCircle(x(10.5f), y(10.5f), 6.5f * s, paint)
                path.moveTo(x(15.5f), y(15.5f)); path.lineTo(x(20f), y(20f))
            }
            Glyph.MORE -> for (cy in listOf(6f, 12f, 18f)) canvas.drawCircle(x(12f), y(cy), 1f * s, paint)
            Glyph.HANDLE -> for (cx in listOf(9f, 15f)) for (cy in listOf(7f, 12f, 17f)) canvas.drawCircle(x(cx), y(cy), 0.9f * s, paint)
            Glyph.DOCK -> {
                r.set(x(3f), y(15f), x(21f), y(20.5f)); canvas.drawRoundRect(r, 2.5f * s, 2.5f * s, paint)
                for (cx in listOf(5f, 10.5f, 16f)) { r.set(x(cx), y(5.5f), x(cx + 3.5f), y(9f)); canvas.drawRoundRect(r, 1f * s, 1f * s, paint) }
            }
            Glyph.APPS -> for (cx in listOf(6f, 12f, 18f)) for (cy in listOf(6f, 12f, 18f)) canvas.drawCircle(x(cx), y(cy), 1.6f * s, paint)
            Glyph.SHAPES -> {
                canvas.drawCircle(x(8.5f), y(8.5f), 4.5f * s, paint)
                r.set(x(12.5f), y(12.5f), x(20.5f), y(20.5f)); canvas.drawRoundRect(r, 2f * s, 2f * s, paint)
            }
            Glyph.FOLDER -> {
                path.moveTo(x(3.5f), y(6.5f)); path.lineTo(x(9.5f), y(6.5f)); path.lineTo(x(11.5f), y(8.5f)); path.lineTo(x(20.5f), y(8.5f))
                path.lineTo(x(20.5f), y(18.5f)); path.lineTo(x(3.5f), y(18.5f)); path.close()
            }
            Glyph.GESTURE -> {
                path.moveTo(x(12f), y(20f)); path.lineTo(x(12f), y(5f))
                path.moveTo(x(7f), y(10f)); path.lineTo(x(12f), y(5f)); path.lineTo(x(17f), y(10f))
            }
            Glyph.BELL -> {
                path.moveTo(x(5f), y(17f)); path.lineTo(x(19f), y(17f))
                path.moveTo(x(7f), y(17f)); path.lineTo(x(7f), y(10.5f))
                r.set(x(7f), y(5.5f), x(17f), y(15.5f)); path.arcTo(r, 180f, 180f)
                path.lineTo(x(17f), y(17f))
                path.moveTo(x(10.5f), y(20f)); path.lineTo(x(13.5f), y(20f))
            }
            Glyph.ARCHIVE -> {
                r.set(x(3f), y(4f), x(21f), y(8f)); canvas.drawRoundRect(r, 1f * s, 1f * s, paint)
                path.moveTo(x(5f), y(8f)); path.lineTo(x(5f), y(20f)); path.lineTo(x(19f), y(20f)); path.lineTo(x(19f), y(8f))
                path.moveTo(x(10f), y(12f)); path.lineTo(x(14f), y(12f))
            }
            Glyph.BACK -> {
                path.moveTo(x(19f), y(12f)); path.lineTo(x(5f), y(12f))
                path.moveTo(x(11f), y(6f)); path.lineTo(x(5f), y(12f)); path.lineTo(x(11f), y(18f))
            }
            Glyph.SHOW, Glyph.HIDE -> {
                path.moveTo(x(2.5f), y(12f))
                path.quadTo(x(12f), y(3.5f), x(21.5f), y(12f))
                path.quadTo(x(12f), y(20.5f), x(2.5f), y(12f))
                canvas.drawCircle(x(12f), y(12f), 3f * s, paint)
                if (glyph == Glyph.HIDE) { path.moveTo(x(4f), y(4f)); path.lineTo(x(20f), y(20f)) }
            }
            Glyph.CHEVRON -> { path.moveTo(x(9f), y(6f)); path.lineTo(x(15f), y(12f)); path.lineTo(x(9f), y(18f)) }
            Glyph.EQUALS -> {
                r.set(x(4f), y(4f), x(20f), y(20f)); canvas.drawRoundRect(r, 3f * s, 3f * s, paint)
                path.moveTo(x(8f), y(10f)); path.lineTo(x(16f), y(10f))
                path.moveTo(x(8f), y(14f)); path.lineTo(x(16f), y(14f))
            }
            Glyph.PERSON -> {
                canvas.drawCircle(x(12f), y(8.5f), 3.5f * s, paint)
                r.set(x(5f), y(14f), x(19f), y(26f)); path.arcTo(r, 180f, 180f)
            }
            Glyph.IMPORT -> {
                path.moveTo(x(12f), y(4f)); path.lineTo(x(12f), y(15f))
                path.moveTo(x(7.5f), y(10.5f)); path.lineTo(x(12f), y(15f)); path.lineTo(x(16.5f), y(10.5f))
                path.moveTo(x(5f), y(16f)); path.lineTo(x(5f), y(20f)); path.lineTo(x(19f), y(20f)); path.lineTo(x(19f), y(16f))
            }
            Glyph.LOCK -> {
                r.set(x(5f), y(10.5f), x(19f), y(20f)); canvas.drawRoundRect(r, 2f * s, 2f * s, paint)
                r.set(x(8f), y(4f), x(16f), y(12f)); path.arcTo(r, 180f, 180f)
                path.moveTo(x(8f), y(8f)); path.lineTo(x(8f), y(10.5f)); path.moveTo(x(16f), y(8f)); path.lineTo(x(16f), y(10.5f))
            }
            Glyph.CLOSE -> {
                path.moveTo(x(6f), y(6f)); path.lineTo(x(18f), y(18f)); path.moveTo(x(18f), y(6f)); path.lineTo(x(6f), y(18f))
            }
        }
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
