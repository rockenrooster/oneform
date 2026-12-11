package dev.oneform.launcher.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Picture
import android.graphics.RectF
import android.view.View
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.ui.dp
import kotlin.math.min

/**
 * A settings page's live preview (DESIGN 12): the real home content, recorded into a [Picture] and drawn scaled. The
 * settings window shows the wallpaper behind it, so the preview sits over the real wallpaper. Redrawn whenever home
 * re-binds ([AppGraph.homeListeners]). Hardware bitmaps are fine: a Picture may hold them and is drawn here on the
 * hardware canvas.
 */
class HomePreview(context: Context, private val graph: AppGraph, private val mode: Mode) : View(context) {
    /** FOLDER: the row of a folder on the current page or in the dock (Settings > Folders), else the first row. */
    enum class Mode { PAGE, DOCK, ICONS, FOLDER }

    private var picture: Picture? = null
    private val crop = RectF()
    private val listener: () -> Unit = {
        capture()
        postDelayed(recapture, dev.oneform.launcher.ui.Motion.PREVIEW_RECAPTURE_MS)   // after a grid change's 220 ms item moves
    }
    private val recapture = Runnable { capture() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        graph.homeListeners += listener
        post { capture() }
    }

    override fun onDetachedFromWindow() {
        graph.homeListeners -= listener
        removeCallbacks(recapture)
        picture = null
        super.onDetachedFromWindow()
    }

    fun capture() {
        val home = graph.home?.get()
        val src = home?.previewSource()
        if (src == null || src.width == 0 || src.height == 0) {
            picture = null
            invalidate()
            return
        }
        // Home's window is stopped while Settings is in front and does not lay out by itself; a settings change
        // also drops its metrics until the next measure.
        if (src.isLayoutRequested || home.previewMetrics() == null) {
            src.measure(
                MeasureSpec.makeMeasureSpec(src.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(src.height, MeasureSpec.EXACTLY),
            )
            src.layout(src.left, src.top, src.right, src.bottom)
        }
        val m2 = home.previewMetrics() ?: return
        if (mode == Mode.FOLDER && home.previewFolderBounds() == null) {
            // No folder on screen: a sample folder icon in the current style, at the scale of a row of icons.
            val sample = home.previewSampleFolder() ?: return
            val p = Picture()
            sample.draw(p.beginRecording(sample.width, sample.height))
            p.endRecording()
            picture = p
            val sw = sample.width.toFloat()
            crop.set(-sw * 2, -dp(4f), sw * 3, sample.height + dp(4f))
            invalidate()
            return
        }
        val p = Picture()
        val c = p.beginRecording(src.width, src.height)
        src.draw(c)
        p.endRecording()
        picture = p
        val w = src.width.toFloat()
        when (mode) {
            Mode.PAGE -> crop.set(0f, 0f, w, src.height.toFloat())
            Mode.DOCK -> crop.set(0f, m2.dockTop - dp(8f), w, (if (m2.showSearchPill) m2.pillBottom else m2.dockBottom) + dp(8f))
            Mode.ICONS -> crop.set(0f, m2.workspaceTop - dp(4f), w, m2.workspaceTop + m2.cellHeight + dp(4f))
            Mode.FOLDER -> home.previewFolderBounds()?.let { f -> crop.set(0f, f.top - dp(4f), w, f.bottom + dp(4f)) }
                ?: crop.set(0f, m2.workspaceTop - dp(4f), w, m2.workspaceTop + m2.cellHeight + dp(4f))
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val p = picture ?: return
        if (crop.isEmpty) return
        val scale = min(width / crop.width(), height / crop.height())
        val save = canvas.save()
        canvas.translate((width - crop.width() * scale) / 2f, (height - crop.height() * scale) / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-crop.left, -crop.top)
        canvas.clipRect(crop)
        canvas.drawPicture(p)
        canvas.restoreToCount(save)
    }
}
