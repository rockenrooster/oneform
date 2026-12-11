package dev.oneform.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews

/** Debug-only widget (phase 05 tests): shows its id and the size the host last reported. */
open class DebugWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id, manager.getAppWidgetOptions(id))
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id, options)
    }

    private fun render(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val views = RemoteViews(context.packageName, R.layout.debug_widget)
        views.setTextViewText(R.id.debug_text, "${javaClass.simpleName} #$id\n${w} x ${h} dp")
        manager.updateAppWidget(id, views)
    }
}

class DebugConfigWidgetProvider : DebugWidgetProvider()
