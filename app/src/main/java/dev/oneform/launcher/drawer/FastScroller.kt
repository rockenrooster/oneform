package dev.oneform.launcher.drawer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import dev.oneform.launcher.R
import dev.oneform.launcher.ui.Haptics
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.dp

/**
 * The drawer's letter rail (DESIGN 8): the letters present, drawn 20 wide inside a 48-wide touch zone. Touching it
 * scrolls by letter, shows a 56 bubble 64 to the left of the finger and ticks per letter. TalkBack sees a slider
 * ("Section G"). The bubble is drawn here too, so this view is as wide as the area it may appear in.
 */
class FastScroller(context: Context) : View(context) {
    var onSection: ((Int) -> Unit)? = null
    private var letters: List<String> = emptyList()
    private var current = -1
    private var touching = false
    private var bubbleY = 0f
    private var palette = Palette.harbor(false)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(11f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(24f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val hideBubble = Runnable { touching = false; invalidate() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true
        contentDescription = context.getString(R.string.fast_scroller)
    }

    fun setPalette(p: Palette) {
        palette = p
        invalidate()
    }

    fun setLetters(list: List<String>) {
        letters = list
        visibility = if (list.size < 2) INVISIBLE else VISIBLE
        invalidate()
    }

    /** Highlights the section the list shows (from scrolling). */
    fun setCurrent(i: Int) {
        if (i != current && !touching) {
            current = i
            invalidate()
        }
    }

    private val railX get() = width - context.dp(14f)
    private val rowH get() = if (letters.isEmpty()) 0f else minOf(context.dp(26f), (height - paddingTop - paddingBottom).toFloat() / letters.size)
    private val railTop get() = paddingTop.toFloat()

    override fun onDraw(canvas: Canvas) {
        if (letters.isEmpty()) return
        val h = rowH
        val fm = text.fontMetrics
        for (i in letters.indices) {
            val cy = railTop + h * (i + 0.5f)
            if (i == current) {
                fill.color = palette.accent
                canvas.drawCircle(railX, cy, context.dp(9f), fill)
                text.color = palette.onAccent
            } else {
                text.color = palette.onSurfaceVariant
            }
            canvas.drawText(letters[i], railX, cy - (fm.ascent + fm.descent) / 2f, text)
        }
        if (touching && current in letters.indices) {
            val size = context.dp(56f)
            val cx = railX - context.dp(64f)
            rect.set(cx - size / 2f, bubbleY - size / 2f, cx + size / 2f, bubbleY + size / 2f)
            fill.color = palette.accent
            canvas.drawRoundRect(rect, size / 2f, size / 2f, fill)
            bubbleText.color = palette.onAccent
            val bf = bubbleText.fontMetrics
            canvas.drawText(letters[current], cx, bubbleY - (bf.ascent + bf.descent) / 2f, bubbleText)
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (letters.isEmpty()) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x < width - context.dp(48f)) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                removeCallbacks(hideBubble)
                touching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                val i = ((ev.y - railTop) / rowH).toInt().coerceIn(0, letters.size - 1)
                bubbleY = ev.y.coerceIn(railTop + context.dp(28f), height - context.dp(28f))
                if (i != current) {
                    current = i
                    onSection?.invoke(i)
                    Haptics.tick(this)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> postDelayed(hideBubble, Motion.SNACKBAR_OUT_MS + 300)
        }
        return true
    }

    // ---- accessibility: a slider over the sections ----

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, (letters.size - 1).coerceAtLeast(0).toFloat(), current.coerceAtLeast(0).toFloat(),
        )
        val section = letters.getOrNull(current)?.let { context.getString(R.string.section, it) }
        // stateDescription is API 30; Android 10 reads the section from the content description (phase 12 lint).
        if (android.os.Build.VERSION.SDK_INT >= 30) info.stateDescription = section else info.contentDescription = section
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val next = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> current + 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> current - 1
            else -> return super.performAccessibilityAction(action, arguments)
        }.coerceIn(0, (letters.size - 1).coerceAtLeast(0))
        current = next
        onSection?.invoke(next)
        invalidate()
        return true
    }
}
