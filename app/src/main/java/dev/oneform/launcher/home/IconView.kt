package dev.oneform.launcher.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import dev.oneform.launcher.model.ComponentKey
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp

/**
 * An app icon with an optional label (DESIGN 3 "IconView"): one class for workspace, dock and drawer. Draws the
 * interaction states of DESIGN 2.7 itself: pressed (icon scales to 0.92 in 80 ms and darkens 18%, fades out in
 * 150 ms), focused (cell fill + accent ring) and hover (cell fill).
 *
 * [onWallpaper]: labels are light (or dark) with a shadow; otherwise they sit on a panel in `on-surface`.
 */
class IconView(context: Context, private val onWallpaper: Boolean) : View(context), ItemView {
    var key: ComponentKey? = null
        private set
    override var item: ItemInfo? = null
    /** Ids of the TalkBack actions HomeActivity added for the bound item (DESIGN 10); replaced on rebind. */
    val a11yActions = ArrayList<Int>()
    private var pressFilter: PorterDuffColorFilter? = null
    private var pressFilterAlpha = -1

    private var icon: Bitmap? = null
    private var label: CharSequence = ""
    private var shownLabel: CharSequence = ""

    private var iconSize = 0
    private var labelGap = 0
    private var labelLine = 0
    private var showLabel = true

    private var darkText = false
    private var ringColor = Color.WHITE
    private var panelStateColor = Color.BLACK

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconRect = RectF()
    private val cellRect = RectF()
    private val tmp = Rect()

    /** Search: label chars to emphasise (indices into the label), and the best match's tonal tile (DESIGN 8). */
    private var emphasis: IntArray? = null
    private var tile = false
    private var tileColor = 0
    private var mutedColor = 0
    private var labelLayout: android.text.StaticLayout? = null

    /**
     * An app that isn't installed yet (imported or restored, DESIGN 11): the icon greyed at 45%, or a grey disc with
     * the initial when there is no icon at all.
     */
    var pending = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    private val greyFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })

    /** A suspended app (DESIGN 11): the icon at 40% and desaturated; a tap shows the system's explanation. */
    var suspended = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** An install in progress for a pending icon (DESIGN 11): a ring of 0..1 around it; negative for none. */
    var progress = -1f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /**
     * Notification badge (DESIGN 2.3): 0 none; otherwise a dot, or with [badgeCounts] a count pill. [badgeTotal] is
     * the count for the pill and the content description ("Maps, 3 notifications").
     */
    private var badgeTotal = 0
    private var badgeCounts = false
    private var badgeColor = 0
    private var onBadgeColor = 0
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    fun setBadge(total: Int, counts: Boolean) {
        if (total == badgeTotal && counts == badgeCounts) return
        badgeTotal = total
        badgeCounts = counts
        updateDescription()
        invalidate()
    }

    val badge: Int get() = badgeTotal

    private fun updateDescription() {
        contentDescription = if (badgeTotal > 0) {
            resources.getQuantityString(dev.oneform.launcher.R.plurals.badge_description, badgeTotal, label, badgeTotal)
        } else baseDescription ?: label
    }

    /** A description set from outside (folder, pending app) that the badge text is appended to. */
    private var baseDescription: CharSequence? = null
    fun setBaseDescription(text: CharSequence?) {
        baseDescription = text
        updateDescription()
    }

    /** Label backing on the wallpaper (DESIGN 2.6): "shadow", "pill" or "none". */
    var labelBacking = "shadow"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    fun setSearchStyle(positions: IntArray?, best: Boolean) {
        emphasis = positions
        tile = best
        labelLayout = null
        invalidate()
    }

    private var pressProgress = 0f
    private var pressAnim: ValueAnimator? = null
    private var wasPressed = false

    init {
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false   // the focused state is drawn here (DESIGN 2.7)
        ringPaint.strokeWidth = dp(Dimens.RING)
    }

    /** Folder look (DESIGN 2.3 "Folder icon"): a plate with up to four mini icons instead of [icon]. */
    private var preview: List<Bitmap?>? = null
    private var plateColor = 0
    private val plateRect = RectF()

    fun bindFolder(label: CharSequence, previews: List<Bitmap?>) {
        key = null
        this.label = label
        icon = null
        preview = previews.take(4)
        baseDescription = null
        updateDescription()
        updateShownLabel()
        invalidate()
    }

    fun bind(key: ComponentKey?, label: CharSequence, icon: Bitmap?) {
        this.key = key
        this.label = label
        this.icon = icon
        preview = null
        labelLayout = null
        baseDescription = null
        updateDescription()
        updateShownLabel()
        invalidate()
    }

    /** Whether the artwork is there (a folder panel asks again for icons that never arrived). */
    val hasIcon: Boolean get() = icon != null

    fun setIcon(bitmap: Bitmap?) {
        icon = bitmap
        invalidate()
    }

    fun hasIcon() = icon != null || preview != null

    /** The icon as drawn (a hardware bitmap except on the first page at cold start). */
    val iconBitmap: Bitmap? get() = icon

    /** Sizes from [HomeMetrics]; [labelColor] is used on panels, [darkText] on the wallpaper. */
    fun applyStyle(
        iconPx: Int, labelTextPx: Float, labelLinePx: Int, labelGapPx: Int, showLabel: Boolean,
        palette: Palette, darkText: Boolean, labelLines: Int = 1,
    ) {
        iconSize = iconPx
        labelLine = labelLinePx
        labelGap = labelGapPx
        maxLabelLines = labelLines.coerceIn(1, 2)
        twoLineLayout = null
        wrapChecked = false
        this.showLabel = showLabel
        this.darkText = darkText
        labelPaint.textSize = labelTextPx
        labelPaint.color = when {
            !onWallpaper -> palette.onSurface
            darkText -> 0xFF1B1C1E.toInt()
            else -> Color.WHITE
        }
        // Focus ring (DESIGN 2.7): accent on panels; on the wallpaper the label colour, which is the one that contrasts
        // with it (phase 11: an accent ring vanished on dark wallpapers).
        ringColor = when {
            !onWallpaper -> palette.accent
            darkText -> 0xFF1B1C1E.toInt()
            else -> Color.WHITE
        }
        panelStateColor = palette.onSurface
        tileColor = palette.accentContainer
        mutedColor = palette.onSurfaceVariant
        badgeColor = palette.accent
        onBadgeColor = palette.onAccent
        labelLayout = null
        plateColor = Palette.withAlpha(palette.surface, 0.72f)
        ringPaint.color = ringColor
        updateShownLabel()
        requestLayout()
        invalidate()
    }

    /** The icon's bounds inside this view, for launch animations and drag views. */
    fun iconBounds(out: Rect) {
        computeIconRect()
        iconRect.round(out)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        updateShownLabel()
    }

    private fun updateShownLabel() {
        val avail = (width - dp(Dimens.LABEL_SIDE * 2)).coerceAtLeast(0f)
        shownLabel = if (avail <= 0f) label else TextUtils.ellipsize(label, labelPaint, avail, TextUtils.TruncateAt.END)
        twoLineLayout = null
        wrapChecked = false
    }

    /** Label lines (Settings > Icons and labels): 2 lets a long label wrap instead of ending in "…". */
    private var maxLabelLines = 1
    private var twoLineLayout: android.text.StaticLayout? = null
    /** Whether [twoLineLayout] is decided for the current label, width and size (not measured on every draw). */
    private var wrapChecked = false

    /** The wrapped label when two lines are allowed and one is not enough; null otherwise. */
    private fun wrappedLabel(): android.text.StaticLayout? {
        if (maxLabelLines < 2 || emphasis != null) return null
        if (wrapChecked) return twoLineLayout
        val avail = (width - dp(Dimens.LABEL_SIDE * 2)).toInt()
        if (avail <= 0) return null
        wrapChecked = true
        if (labelPaint.measureText(label, 0, label.length) <= avail) return null
        labelPaint.textAlign = Paint.Align.LEFT
        val l = android.text.StaticLayout.Builder.obtain(label, 0, label.length, labelPaint, avail)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        labelPaint.textAlign = Paint.Align.CENTER
        twoLineLayout = l
        return l
    }

    private fun contentHeight() = iconSize + if (showLabel) labelGap + labelLine * maxLabelLines else 0

    private fun computeIconRect() {
        val top = (height - contentHeight()) / 2f
        val left = (width - iconSize) / 2f
        iconRect.set(left, top, left + iconSize, top + iconSize)
    }

    /**
     * An app is opening over home: the press ends at once instead of animating back under the app's window, where
     * nobody sees it (efficiency review: 5 to 10 fewer frames per launch). Home is at rest when it shows again.
     */
    fun settlePress() {
        pressAnim?.cancel()
        pressAnim = null
        if (pressProgress != 0f) {
            pressProgress = 0f
            invalidate()
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val pressed = isPressed
        if (pressed != wasPressed) {
            wasPressed = pressed
            pressAnim?.cancel()
            pressAnim = ValueAnimator.ofFloat(pressProgress, if (pressed) 1f else 0f).apply {
                duration = if (pressed) Motion.PRESS_IN_MS else Motion.PRESS_OUT_MS
                interpolator = if (pressed) Motion.EASE_OUT else Motion.EASE_STD
                addUpdateListener { pressProgress = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        computeIconRect()
        if (tile) {
            fillPaint.color = tileColor
            val inset = dp(4f)
            cellRect.set(inset, inset, width - inset, height - inset)
            canvas.drawRoundRect(cellRect, dp(Dimens.R_MD), dp(Dimens.R_MD), fillPaint)
        }
        drawStateFill(canvas)

        if (icon != null || preview != null) {
            val s = 1f - (1f - Motion.PRESS_SCALE) * pressProgress
            val save = canvas.save()
            canvas.scale(s, s, iconRect.centerX(), iconRect.centerY())
            iconPaint.colorFilter = when {
                pending || suspended -> greyFilter
                pressProgress > 0f -> {
                    // One filter per darkness level, not one per frame of the press animation.
                    val a = (Motion.PRESS_DARKEN * 255 * pressProgress).toInt()
                    if (a != pressFilterAlpha) {
                        pressFilterAlpha = a
                        pressFilter = PorterDuffColorFilter(Color.argb(a, 0, 0, 0), PorterDuff.Mode.SRC_ATOP)
                    }
                    pressFilter
                }
                else -> null
            }
            iconPaint.alpha = when {
                pending -> 115
                suspended -> 102   // 40%
                else -> 255
            }
            drawIconInto(canvas, iconRect)
            if (progress >= 0f) drawProgress(canvas)
            if (badgeTotal > 0) drawBadge(canvas)
            canvas.restoreToCount(save)
            if (tile) drawEnterHint(canvas)
        } else if (pending) {
            fillPaint.color = Color.argb(150, 128, 128, 128)
            canvas.drawCircle(iconRect.centerX(), iconRect.centerY(), iconRect.width() / 2f, fillPaint)
            val initial = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
            val oldSize = labelPaint.textSize
            val oldColor = labelPaint.color
            labelPaint.textSize = iconRect.width() * 0.42f
            labelPaint.color = Color.WHITE
            val fm = labelPaint.fontMetrics
            canvas.drawText(initial, iconRect.centerX(), iconRect.centerY() - (fm.ascent + fm.descent) / 2f, labelPaint)
            labelPaint.textSize = oldSize
            labelPaint.color = oldColor
        }

        val marks = emphasis
        if (showLabel && marks != null && shownLabel.isNotEmpty()) {
            // Matched letters in on-surface medium, the rest in on-surface-variant (DESIGN 8).
            val layout = labelLayout ?: run {
                val span = android.text.SpannableString(label)
                span.setSpan(android.text.style.ForegroundColorSpan(mutedColor), 0, label.length, 0)
                for (i in marks) if (i in label.indices) {
                    span.setSpan(android.text.style.ForegroundColorSpan(labelPaint.color), i, i + 1, 0)
                    span.setSpan(android.text.style.StyleSpan(Typeface.BOLD), i, i + 1, 0)
                }
                val w = (width - dp(Dimens.LABEL_SIDE * 2)).toInt().coerceAtLeast(1)
                android.text.StaticLayout.Builder.obtain(span, 0, span.length, labelPaint, w)
                    .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setMaxLines(1)
                    .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
                    .also { labelLayout = it }
            }
            val save = canvas.save()
            canvas.translate(dp(Dimens.LABEL_SIDE), iconRect.bottom + labelGap + (labelLine - layout.height) / 2f)
            labelPaint.textAlign = Paint.Align.LEFT
            layout.draw(canvas)
            labelPaint.textAlign = Paint.Align.CENTER
            canvas.restoreToCount(save)
        } else if (showLabel && shownLabel.isNotEmpty() && wrappedLabel() != null) {
            drawWrappedLabel(canvas, wrappedLabel()!!)
        } else if (showLabel && shownLabel.isNotEmpty()) {
            val lineTop = iconRect.bottom + labelGap
            val fm = labelPaint.fontMetrics
            val baseline = lineTop + (labelLine - (fm.descent - fm.ascent)) / 2f - fm.ascent
            val x = width / 2f
            if (onWallpaper && labelBacking == "pill") {
                // Pill: black 38% (white 55% under dark text), r-sm, padding 2 x 6.
                val half = minOf(labelPaint.measureText(shownLabel, 0, shownLabel.length) / 2f + dp(6f), width / 2f)
                fillPaint.color = if (darkText) 0x8CFFFFFF.toInt() else 0x61000000
                cellRect.set(x - half, lineTop + dp(0f), x + half, lineTop + labelLine)
                canvas.drawRoundRect(cellRect, dp(Dimens.R_SM), dp(Dimens.R_SM), fillPaint)
                canvas.drawText(shownLabel, 0, shownLabel.length, x, baseline, labelPaint)
            } else if (onWallpaper && labelBacking == "shadow") {
                // Two-layer shadow (DESIGN 2.6), drawn as Launcher3 does: the text twice, one shadow each.
                if (darkText) {
                    labelPaint.setShadowLayer(dp(4f), 0f, 0f, 0x80FFFFFF.toInt())
                    canvas.drawText(shownLabel, 0, shownLabel.length, x, baseline, labelPaint)
                } else {
                    labelPaint.setShadowLayer(dp(4f), 0f, 0f, 0x59000000)
                    canvas.drawText(shownLabel, 0, shownLabel.length, x, baseline, labelPaint)
                    labelPaint.setShadowLayer(dp(2f), 0f, dp(1f), 0x73000000)
                    canvas.drawText(shownLabel, 0, shownLabel.length, x, baseline, labelPaint)
                }
                labelPaint.clearShadowLayer()
            } else {
                canvas.drawText(shownLabel, 0, shownLabel.length, x, baseline, labelPaint)
            }
        }
    }

    /** A two-line label, with the same backings as one line (DESIGN 2.6): shadow, pill (one per line) or none. */
    private fun drawWrappedLabel(canvas: Canvas, layout: android.text.StaticLayout) {
        val top = iconRect.bottom + labelGap + (labelLine * 2 - layout.height) / 2f
        val left = dp(Dimens.LABEL_SIDE)
        if (onWallpaper && labelBacking == "pill") {
            fillPaint.color = if (darkText) 0x8CFFFFFF.toInt() else 0x61000000
            for (i in 0 until layout.lineCount) {
                cellRect.set(left + layout.getLineLeft(i) - dp(6f), top + layout.getLineTop(i), left + layout.getLineRight(i) + dp(6f), top + layout.getLineBottom(i))
                canvas.drawRoundRect(cellRect, dp(Dimens.R_SM), dp(Dimens.R_SM), fillPaint)
            }
        }
        val save = canvas.save()
        canvas.translate(left, top)
        labelPaint.textAlign = Paint.Align.LEFT
        if (onWallpaper && labelBacking == "shadow") {
            if (darkText) {
                labelPaint.setShadowLayer(dp(4f), 0f, 0f, 0x80FFFFFF.toInt())
                layout.draw(canvas)
            } else {
                labelPaint.setShadowLayer(dp(4f), 0f, 0f, 0x59000000)
                layout.draw(canvas)
                labelPaint.setShadowLayer(dp(2f), 0f, dp(1f), 0x73000000)
                layout.draw(canvas)
            }
            labelPaint.clearShadowLayer()
        } else {
            layout.draw(canvas)
        }
        labelPaint.textAlign = Paint.Align.CENTER
        canvas.restoreToCount(save)
    }

    /** Folder icon style (Settings > Folders): previews as a 2 x 2 grid or a stack; the plate behind them or none. */
    private var folderStack = false
    private var folderPlate = true
    fun folderStyle(stack: Boolean, plate: Boolean) {
        if (stack == folderStack && plate == folderPlate) return
        folderStack = stack
        folderPlate = plate
        if (preview != null) invalidate()
    }

    /** Draws the icon (or the folder plate and previews) into [dst]; also used by the drag view. */
    fun drawIconInto(canvas: Canvas, dst: RectF) {
        val p = preview
        if (p == null) {
            icon?.let { canvas.drawBitmap(it, null, dst, iconPaint) }
            return
        }
        val size = dst.width()
        val r = size * Dimens.ICON_CORNER_FRACTION
        if (folderPlate) {
            fillPaint.color = plateColor
            canvas.drawRoundRect(dst, r, r, fillPaint)
        }
        if (folderStack) {
            // Stack: up to three icons fanned from the left, the first app in front.
            val mini = size * 0.56f
            val step = size * 0.13f
            val shown = p.take(3)
            val top = dst.top + (size - mini) / 2f
            val start = dst.left + (size - mini - step * (shown.size - 1)) / 2f
            for (i in shown.indices.reversed()) {
                val b = shown[i] ?: continue
                val left = start + i * step
                plateRect.set(left, top, left + mini, top + mini)
                canvas.drawBitmap(b, null, plateRect, iconPaint)
            }
            return
        }
        val mini = size * 20f / 54f
        val gap = size * 4f / 54f
        val start = (size - 2 * mini - gap) / 2f
        for (i in p.indices) {
            val b = p[i] ?: continue
            val left = dst.left + start + (i % 2) * (mini + gap)
            val top = dst.top + start + (i / 2) * (mini + gap)
            plateRect.set(left, top, left + mini, top + mini)
            canvas.drawBitmap(b, null, plateRect, iconPaint)
        }
    }

    fun isFolder() = preview != null

    /**
     * DESIGN 2.3: a dot of 12 (at the 54 icon; it scales with the icon) on the icon's top-right edge, or a count pill
     * at least 18 high in `label-small` bold; `accent` with `on-accent` text.
     */
    private fun drawBadge(canvas: Canvas) {
        val k = iconRect.width() / dp(Dimens.ICON)
        val cx = iconRect.right - iconRect.width() * 0.12f
        val cy = iconRect.top + iconRect.height() * 0.12f
        badgePaint.color = badgeColor
        if (!badgeCounts) {
            canvas.drawCircle(cx, cy, dp(6f) * k, badgePaint)
            return
        }
        val text = dev.oneform.launcher.core.badges.BadgeFilter.countText(badgeTotal)
        badgeText.textSize = dp(11f) * k.coerceAtLeast(0.85f)
        badgeText.color = onBadgeColor
        val h = dp(18f) * k.coerceAtLeast(0.85f)
        val w = maxOf(h, badgeText.measureText(text) + dp(10f) * k)
        cellRect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        canvas.drawRoundRect(cellRect, h / 2f, h / 2f, badgePaint)
        val fm = badgeText.fontMetrics
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, badgeText)
    }

    private val enterText: String by lazy { context.getString(dev.oneform.launcher.R.string.search_enter) }

    /** DESIGN 8 / mockup F07: the best match's "Enter" hint, a small accent chip on the tile's top edge. */
    private fun drawEnterHint(canvas: Canvas) {
        badgeText.textSize = dp(9f)
        badgeText.color = onBadgeColor
        val w = badgeText.measureText(enterText) + dp(10f)
        val h = dp(14f)
        val top = dp(4f) - h / 2f + dp(2f)
        cellRect.set(width / 2f - w / 2f, top.coerceAtLeast(0f), width / 2f + w / 2f, top.coerceAtLeast(0f) + h)
        badgePaint.color = badgeColor
        canvas.drawRoundRect(cellRect, h / 2f, h / 2f, badgePaint)
        val fm = badgeText.fontMetrics
        canvas.drawText(enterText, cellRect.centerX(), cellRect.centerY() - (fm.ascent + fm.descent) / 2f, badgeText)
    }

    /** DESIGN 11: an install in progress, a ring around the greyed icon. */
    private fun drawProgress(canvas: Canvas) {
        val stroke = dp(3f)
        val r = iconRect.width() / 2f + stroke
        cellRect.set(iconRect.centerX() - r, iconRect.centerY() - r, iconRect.centerX() + r, iconRect.centerY() + r)
        badgePaint.style = Paint.Style.STROKE
        badgePaint.strokeWidth = stroke
        badgePaint.strokeCap = Paint.Cap.ROUND
        badgePaint.color = Palette.withAlpha(Color.WHITE, 0.35f)
        canvas.drawOval(cellRect, badgePaint)
        badgePaint.color = badgeColor
        canvas.drawArc(cellRect, -90f, 360f * progress.coerceIn(0f, 1f), false, badgePaint)
        badgePaint.style = Paint.Style.FILL
    }

    private fun drawStateFill(canvas: Canvas) {
        val focused = isFocused
        val hovered = isHovered
        if (!focused && !hovered) return
        val inset = dp(2f)
        cellRect.set(inset, inset, width - inset, height - inset)
        val r = dp(Dimens.R_LG)
        fillPaint.color = when {
            !onWallpaper -> Palette.withAlpha(panelStateColor, if (focused) 0.12f else 0.08f)
            darkText -> Palette.withAlpha(Color.BLACK, 0.10f)
            else -> Palette.withAlpha(Color.WHITE, if (focused) 0.16f else 0.12f)
        }
        canvas.drawRoundRect(cellRect, r, r, fillPaint)
        if (focused) {
            val half = ringPaint.strokeWidth / 2f
            cellRect.inset(half, half)
            canvas.drawRoundRect(cellRect, r - half, r - half, ringPaint)
        }
    }
}
