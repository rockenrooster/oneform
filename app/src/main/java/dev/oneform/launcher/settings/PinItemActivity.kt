package dev.oneform.launcher.settings

import android.app.Activity
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.R

/**
 * `ShortcutManager.requestPinShortcut` from another app (R6): the system asks the default home app to confirm. OneForm
 * accepts at once and places the shortcut in the first free cell from the page after the home page ("Added to
 * home"). The widget variant comes in phase 05. No UI of its own.
 */
class PinItemActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        val graph = (application as OneFormApp).graph
        if (request != null && request.isValid && graph.unlockGate.isUnlocked &&
            request.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET
        ) {
            pinWidget(request)
            finish()
            return
        }
        val info = request?.shortcutInfo
        if (request == null || !request.isValid || request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || info == null) {
            finish()
            return
        }
        if (!graph.unlockGate.isUnlocked || !request.accept()) {
            finish()
            return
        }
        graph.model.addPinnedShortcut(info) { placed ->
            if (placed) Toast.makeText(applicationContext, R.string.added_to_home, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    /** `requestPinAppWidget` (phase 05): allocate and bind an id, accept with it, place the widget. */
    private fun pinWidget(request: LauncherApps.PinItemRequest) {
        val graph = (application as OneFormApp).graph
        val info = request.getAppWidgetProviderInfo(this) ?: return
        val host = graph.widgetHost
        val id = host.allocateAppWidgetId()
        val manager = android.appwidget.AppWidgetManager.getInstance(this)
        val bound = runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, request.extras ?: android.os.Bundle()) }
            .getOrDefault(false)
        val accepted = bound && request.accept(android.os.Bundle().apply { putInt(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id) })
        if (!accepted) {
            host.deleteAppWidgetId(id)
            return
        }
        val s = graph.model.currentSettings
        val spans = dev.oneform.launcher.widgets.WidgetSizes.spansApprox(this, info, s.cols, s.rows)
        graph.model.addWidget(id, info.provider, info.profile, null, null, spans.w, spans.h, s.defaultPage + 1, -1) {
            Toast.makeText(applicationContext, R.string.added_to_home, Toast.LENGTH_SHORT).show()
        }
    }
}
