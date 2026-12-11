package dev.oneform.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import dev.oneform.launcher.R
import dev.oneform.launcher.home.ItemView
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.ui.dp
import java.util.concurrent.Executors
import kotlin.math.hypot

/**
 * A hosted widget. Long-press is detected without stealing the widget's own taps and scrolls (DESIGN 5): it fires only
 * if the finger stays within the touch slop for the long-press timeout. Inset 8 dp on every side (DESIGN 2.3).
 * RemoteViews inflate on a background executor (API 29+).
 */
class WidgetHostView(context: Context) : AppWidgetHostView(context), ItemView {
    override var item: ItemInfo? = null

    /** Edit mode: taps select the widget (resize frame) instead of reaching its content. */
    var interceptTaps = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var armed = false
    private val longPress = Runnable {
        if (armed) {
            armed = false
            performLongClick()
        }
    }

    init {
        setExecutor(INFLATER)
        isLongClickable = true
    }

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        val p = context.dp(8f).toInt()
        setPadding(p, p, p, p)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return interceptTaps
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return ev.actionMasked == MotionEvent.ACTION_DOWN || super.onTouchEvent(ev)
    }

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                if (!armed) {
                    armed = true
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }
            MotionEvent.ACTION_MOVE -> if (hypot(ev.x - downX, ev.y - downY) > slop) cancelLongPress()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> cancelLongPress()
        }
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        armed = false
        removeCallbacks(longPress)
    }

    override fun getErrorView(): View = TextView(context).apply {
        setText(R.string.widget_error)
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
    }

    private companion object {
        val INFLATER = Executors.newSingleThreadExecutor { r -> Thread(r, "of-widgets").apply { isDaemon = true } }
    }
}
