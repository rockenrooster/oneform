package dev.oneform.launcher.drag

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RectF
import android.view.View
import android.view.ViewOutlineProvider
import dev.oneform.launcher.ui.dp

/**
 * The item under the finger (DESIGN 6): the icon without its label, scaled to 1.12 with the level-2 drag shadow.
 * The shadow is the platform's elevation shadow on the icon's outline (circle until icon shapes come in phase 09),
 * drawn by the GPU, so hardware bitmaps can be used as they are.
 */
class DragView(
    context: Context,
    private val painter: (Canvas, RectF) -> Unit,
    val w: Int,
    val h: Int,
    private val oval: Boolean = true,
) : View(context) {
    private val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())

    init {
        elevation = dp(8f)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (oval) outline.setOval(0, 0, w, h) else outline.setRoundRect(0, 0, w, h, view.context.dp(20f))
                outline.alpha = 0.6f
            }
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(w, h)

    override fun onDraw(canvas: Canvas) {
        painter(canvas, dst)
    }
}
