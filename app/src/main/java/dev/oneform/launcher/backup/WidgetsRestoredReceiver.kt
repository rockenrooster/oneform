package dev.oneform.launcher.backup

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.data.Prefs
import dev.oneform.launcher.widgets.WidgetHost

/**
 * APPWIDGET_HOST_RESTORED (R13): after a device restore the system gives the host's widgets new ids and sends the
 * old-to-new map. It is stored, then applied by the model (now, or at its next load). Only the system can send it:
 * the receiver requires BIND_APPWIDGET.
 */
class WidgetsRestoredReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED) return
        if (intent.getIntExtra(AppWidgetManager.EXTRA_HOST_ID, -1) != WidgetHost.HOST_ID) return
        val old = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS) ?: return
        val new = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS) ?: return
        if (old.size != new.size || old.isEmpty()) return
        fun store() {
            val prefs = Prefs(context)
            val merged = prefs.widgetIdMap.split(',').filter { it.contains(':') } + old.indices.map { "${old[it]}:${new[it]}" }
            prefs.widgetIdMap = merged.joinToString(",")
        }
        val app = context.applicationContext as? OneFormApp
        if (app == null) {   // restricted restore process: the model applies the map at its next load
            store()
            return
        }
        app.graph.bootLog.event("widgets_restored:${old.size}")
        val pending = goAsync()
        app.graph.modelHandler.post {
            store()
            app.graph.model.applyWidgetIdMap()
            pending.finish()
        }
    }
}
