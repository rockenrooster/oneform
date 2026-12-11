package dev.oneform.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context

/** OneForm's widget host (PLAN 6.7): id 1024; listens only while the home screen is started and the user unlocked. */
class WidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    var onProvidersChangedListener: (() -> Unit)? = null

    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        WidgetHostView(context)

    override fun onProvidersChanged() {
        onProvidersChangedListener?.invoke()
    }

    companion object {
        const val HOST_ID = 1024
    }
}
