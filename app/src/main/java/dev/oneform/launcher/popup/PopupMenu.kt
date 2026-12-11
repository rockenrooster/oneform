package dev.oneform.launcher.popup

import android.content.Context
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.oneform.launcher.R
import dev.oneform.launcher.home.DragLayer
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.GlyphDrawable.Glyph
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/**
 * The long-press menu (DESIGN 3, mockup F08): up to four app shortcuts (icon, label, drag handle), a hairline, then
 * an action bar of labelled buttons. 248 wide, rows 48, action bar 64, 8 from the screen edges and the icon; above
 * the icon when it fits, else below. Opaque `surface-container-high`, level-2 shadow (and a 1 px `outline-variant`
 * border in dark theme). In 140 ms `ease-out` scaling from 0.9 at the icon; out 100 ms linear.
 */
class PopupMenu(context: Context, private val dragLayer: DragLayer) : LinearLayout(context) {
    class Action(val glyph: Glyph, val label: String, val onClick: () -> Unit)

    interface ShortcutHandler {
        fun launch(info: ShortcutInfo, row: View)
        /** Long-press on a row: drag the shortcut out (pin it). [iconBounds] is in [row]'s coordinates. */
        fun drag(info: ShortcutInfo, icon: Bitmap?, row: View, iconBounds: RectF)
    }

    private val shortcutsBox = LinearLayout(context)
    private val hairline = View(context)
    private val actionBar = LinearLayout(context)
    private var palette = Palette.harbor(false)
    private var insets = SystemInsets.NONE
    private var anchorBounds = RectF()
    private var above = true
    var onDismissed: (() -> Unit)? = null
    val isShowing: Boolean get() = parent != null && visibility == View.VISIBLE

    private fun dpi(v: Float) = context.dp(v).roundToInt()

    init {
        orientation = VERTICAL
        isClickable = true
        elevation = context.dp(6f)
        shortcutsBox.orientation = VERTICAL
        addView(shortcutsBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(hairline, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply { setMargins(dpi(8f), 0, dpi(8f), 0) })
        actionBar.orientation = HORIZONTAL
        actionBar.gravity = Gravity.CENTER
        addView(actionBar, LayoutParams(LayoutParams.MATCH_PARENT, dpi(64f)))
    }

    fun applyPalette(p: Palette, i: SystemInsets) {
        palette = p
        insets = i
        background = GradientDrawable().apply {
            setColor(p.surfaceContainerHigh)
            cornerRadius = context.dp(Dimens.R_LG)
            if (p.dark) setStroke(1, p.outlineVariant)
        }
        hairline.setBackgroundColor(p.outlineVariant)
    }

    /** Shows the menu for an icon whose bounds in [dragLayer] coordinates are [iconBounds]. */
    fun show(iconBounds: RectF, actions: List<Action>) {
        anchorBounds = RectF(iconBounds)
        shortcutsBox.removeAllViews()
        notificationRow?.let { removeView(it) }
        notificationRow = null
        hairline.visibility = View.GONE
        actionBar.removeAllViews()
        for (a in actions) actionBar.addView(actionButton(a), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        if (parent == null) dragLayer.addView(this, FrameLayout.LayoutParams(dpi(248f), FrameLayout.LayoutParams.WRAP_CONTENT))
        visibility = View.VISIBLE
        bringToFront()
        position()
        alpha = 0f
        scaleX = 0.9f
        scaleY = 0.9f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.POPUP_IN_MS).setInterpolator(Motion.EASE_OUT)
            .withLayer().withEndAction(null).start()
    }

    private var notificationRow: View? = null

    /**
     * The app's newest notification as the menu's first row (PLAN 10 T1): its title and text; a tap opens it.
     * Call after [show] and before [setShortcuts].
     */
    fun setNotification(title: CharSequence, text: CharSequence?, count: Int, onClick: () -> Unit) {
        notificationRow?.let { removeView(it) }
        val row = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpi(56f)
            setPadding(dpi(16f), dpi(8f), dpi(12f), dpi(8f))
            background = StateLayerDrawable(context.dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, context.dp(Dimens.RING))
            isFocusable = true
            contentDescription = listOfNotNull(title, text).joinToString(", ")
            setOnClickListener { onClick() }
        }
        row.addView(TextView(context).apply {
            this.text = if (count > 1) "$title  ·  $count" else title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.onSurface)
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (!text.isNullOrEmpty()) row.addView(TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL + 1f)
            setTextColor(palette.onSurfaceVariant)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        addView(row, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        notificationRow = row
        hairline.visibility = View.VISIBLE
        if (isShowing) position()
    }

    fun setShortcuts(list: List<Pair<ShortcutInfo, Bitmap?>>, handler: ShortcutHandler) {
        shortcutsBox.removeAllViews()
        for ((info, icon) in list) shortcutsBox.addView(shortcutRow(info, icon, handler), LayoutParams(LayoutParams.MATCH_PARENT, dpi(48f)))
        hairline.visibility = if (list.isEmpty() && notificationRow == null) View.GONE else View.VISIBLE
        if (isShowing) position()
    }

    fun dismiss(animate: Boolean = true) {
        if (parent == null) return
        animate().cancel()
        if (!animate) {
            removeSelf()
            return
        }
        animate().alpha(0f).setDuration(Motion.POPUP_OUT_MS).setInterpolator(null).withEndAction { removeSelf() }.start()
    }

    private fun removeSelf() {
        dragLayer.removeView(this)
        onDismissed?.invoke()
    }

    /** True when ([x], [y]) in [dragLayer] coordinates is on the menu. */
    fun contains(x: Float, y: Float): Boolean =
        isShowing && x >= translationX && x <= translationX + width && y >= translationY && y <= translationY + height

    private fun position() {
        val w = dpi(248f)
        measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = measuredHeight
        val gap = dpi(8f)
        val x = (anchorBounds.centerX() - w / 2f).coerceIn(
            (insets.left + gap).toFloat(), (dragLayer.width - insets.right - gap - w).toFloat(),
        )
        val topY = anchorBounds.top - gap - h
        above = topY >= insets.top + gap
        val y = if (above) topY else minOf(anchorBounds.bottom + gap, (dragLayer.height - insets.bottom - gap - h).toFloat())
        translationX = x
        translationY = y
        pivotX = (anchorBounds.centerX() - x).coerceIn(0f, w.toFloat())
        pivotY = if (above) h.toFloat() else 0f
    }

    private fun shortcutRow(info: ShortcutInfo, icon: Bitmap?, handler: ShortcutHandler): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(12f), 0, dpi(8f), 0)
            background = StateLayerDrawable(context.dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, context.dp(Dimens.RING))
            isFocusable = true
            contentDescription = info.shortLabel
        }
        val iconView = ImageView(context).apply {
            if (icon != null) setImageBitmap(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(iconView, LayoutParams(dpi(28f), dpi(28f)))
        row.addView(TextView(context).apply {
            text = info.shortLabel
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            setTextColor(palette.onSurface)
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpi(12f); marginEnd = dpi(8f) })
        row.addView(ImageView(context).apply {
            setImageDrawable(GlyphDrawable(Glyph.HANDLE, dpi(20f), palette.onSurfaceVariant))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dpi(24f), dpi(24f)))
        row.setOnClickListener { handler.launch(info, row) }
        row.setOnLongClickListener {
            val b = RectF(iconView.left.toFloat(), iconView.top.toFloat(), iconView.right.toFloat(), iconView.bottom.toFloat())
            handler.drag(info, icon, row, b)
            true
        }
        return row
    }

    /**
     * Action labels follow the font scale up to 130% (DESIGN 10, as icon labels), then shrink to fit their fifth of
     * the 248 dp bar only when a word still doesn't fit (phase 11: at 200% "Uninstall" was cut). The full label stays
     * the content description; the shortcut rows above follow the full scale.
     */
    private fun actionButton(a: Action): View = TextView(context).apply {
        text = a.label
        contentDescription = a.label
        val scale = resources.configuration.fontScale.coerceAtMost(TypeScale.LABEL_MAX_FONT_SCALE)
        val maxPx = context.dp(TypeScale.LABEL_SMALL * scale)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, maxPx)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(palette.onSurface)
        gravity = Gravity.CENTER
        maxLines = 1
        setAutoSizeTextTypeUniformWithConfiguration(context.dp(8f).roundToInt(), maxPx.roundToInt().coerceAtLeast(context.dp(8f).roundToInt() + 1), 1, TypedValue.COMPLEX_UNIT_PX)
        val g = GlyphDrawable(a.glyph, dpi(20f), palette.onSurface).apply { setBounds(0, 0, dpi(20f), dpi(20f)) }
        setCompoundDrawablesRelative(null, g, null, null)
        compoundDrawablePadding = dpi(4f)
        background = StateLayerDrawable(context.dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, context.dp(Dimens.RING))
        isFocusable = true
        setOnClickListener { a.onClick() }
    }
}
