package dev.oneform.launcher.widgets

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import dev.oneform.launcher.core.grid.CellRect

/**
 * Adding a widget (PLAN 6.7, R5): allocate an id -> `bindAppWidgetIdIfAllowed` -> otherwise the system bind dialog ->
 * the configure activity unless the provider says configuration is optional -> done. A cancel or failure at any step
 * deletes the id, so none leaks.
 */
class WidgetFlow(
    private val activity: Activity,
    private val host: () -> WidgetHost,
    private val onDone: (Pending, Boolean) -> Unit,
) {
    /** [page] and [rect] null: place automatically. [itemId] >= 0: an existing placeholder being set up. */
    data class Pending(
        val appWidgetId: Int, val info: AppWidgetProviderInfo, val page: Int?, val rect: CellRect?,
        val w: Int, val h: Int, val itemId: Long = -1,
    )

    var pending: Pending? = null
        private set

    fun start(info: AppWidgetProviderInfo, page: Int?, rect: CellRect?, w: Int, h: Int, itemId: Long = -1) {
        val id = host().allocateAppWidgetId()
        val p = Pending(id, info, page, rect, w, h, itemId)
        pending = p
        val ok = runCatching {
            AppWidgetManager.getInstance(activity).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, Bundle())
        }.getOrDefault(false)
        if (ok) configure(p) else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            runCatching { activity.startActivityForResult(intent, REQ_BIND) }.onFailure { finish(p, false) }
        }
    }

    private fun needsConfigure(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        ) return false
        return true
    }

    private fun configure(p: Pending) {
        if (!needsConfigure(p.info)) {
            finish(p, true)
            return
        }
        runCatching { host().startAppWidgetConfigureActivityForResult(activity, p.appWidgetId, 0, REQ_CONFIGURE, options()) }
            .onFailure { finish(p, false) }
    }

    /** "Reconfigure" from the widget's menu (providers with `WIDGET_FEATURE_RECONFIGURABLE`). */
    fun reconfigure(appWidgetId: Int) {
        runCatching { host().startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, REQ_RECONFIGURE, options()) }
    }

    /** The configure activity is started through a PendingIntent we send: on target 34+ it needs our BAL grant. */
    private fun options(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else null

    /** From `HomeActivity.onActivityResult`; true when the result was ours. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode == REQ_RECONFIGURE) return true
        val p = pending ?: return requestCode == REQ_BIND || requestCode == REQ_CONFIGURE
        when (requestCode) {
            REQ_BIND -> if (resultCode == Activity.RESULT_OK) configure(p) else finish(p, false)
            REQ_CONFIGURE -> finish(p, resultCode == Activity.RESULT_OK)
            else -> return false
        }
        return true
    }

    private fun finish(p: Pending, ok: Boolean) {
        pending = null
        if (!ok) runCatching { host().deleteAppWidgetId(p.appWidgetId) }
        onDone(p, ok)
    }

    companion object {
        const val REQ_BIND = 0x0F11
        const val REQ_CONFIGURE = 0x0F12
        const val REQ_RECONFIGURE = 0x0F13
    }
}
