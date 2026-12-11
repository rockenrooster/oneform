package dev.oneform.launcher.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import dev.oneform.launcher.home.ItemView
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp

/**
 * A widget that cannot show yet (DESIGN 3 "Placeholders", 11): `surface-container` at 88%, `r-lg`, the app icon at
 * 32 and one line of text ("Tap to set up", "App not installed").
 */
class WidgetPlaceholderView(context: Context) : View(context), ItemView {
    override var item: ItemInfo? = null
    private var icon: Bitmap? = null
    private var text = ""
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = context.dp(TypeScale.BODY) }
    private val rect = RectF()
    private val iconRect = RectF()

    init {
        isClickable = true
        isFocusable = true
        isLongClickable = true
    }

    fun bind(item: ItemInfo, icon: Bitmap?, text: String, palette: Palette) {
        this.item = item
        this.icon = icon
        this.text = text
        contentDescription = text
        fill.color = Palette.withAlpha(palette.surfaceContainer, 0.88f)
        textPaint.color = palette.onSurface
        background = StateLayerDrawable(dp(Dimens.R_LG), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = dp(8f)
        rect.set(inset, inset, width - inset, height - inset)
        val r = dp(Dimens.R_LG)
        canvas.drawRoundRect(rect, r, r, fill)
        val size = dp(32f)
        val fm = textPaint.fontMetrics
        val lineH = fm.descent - fm.ascent
        val total = size + dp(8f) + lineH
        val top = rect.centerY() - total / 2f
        icon?.let {
            iconRect.set(rect.centerX() - size / 2f, top, rect.centerX() + size / 2f, top + size)
            canvas.drawBitmap(it, null, iconRect, null)
        }
        val shown = TextUtils.ellipsize(text, textPaint, rect.width() - dp(16f), TextUtils.TruncateAt.END)
        val w = textPaint.measureText(shown, 0, shown.length)
        canvas.drawText(shown, 0, shown.length, rect.centerX() - w / 2f, top + size + dp(8f) - fm.ascent, textPaint)
    }
}
