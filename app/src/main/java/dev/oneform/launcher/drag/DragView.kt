package dev.oneform.launcher.drag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewOutlineProvider
import dev.oneform.launcher.ui.dp

/**
 * The item under the finger (DESIGN 6): the icon without its label, scaled to 1.12 with the level-2 drag shadow.
 * The shadow is the platform's elevation shadow on the icon's outline (circle until icon shapes come in phase 09),
 * drawn by the GPU, so hardware bitmaps can be used as they are.
 */
class DragView(context: Context, private val bitmap: Bitmap, val size: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect(0, 0, size, size)

    init {
        elevation = dp(8f)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, size, size)
                outline.alpha = 0.6f
            }
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(size, size)

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(bitmap, null, dst, paint)
    }
}
