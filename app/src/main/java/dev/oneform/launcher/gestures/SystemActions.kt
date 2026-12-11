package dev.oneform.launcher.gestures

import android.content.Context
import android.util.Log

/**
 * The notification shade and quick settings (R10, docs/research/status-bar.md). There is no public API: like
 * Lawnchair and Kvaesitso, OneForm calls `StatusBarManager.expandNotificationsPanel()` and `expandSettingsPanel()`
 * by reflection, with the normal permission `EXPAND_STATUS_BAR`. Both are on the "unsupported" (allowed) list on
 * API 35 (logcat shows "Accessing hidden method ... (unsupported, reflection, allowed)"); any failure returns false
 * and the caller shows "Not available on this device".
 */
object SystemActions {
    /** The reflective call, then the optional accessibility service ([ActionService]) where Android refuses it. */
    fun expandNotifications(context: Context): Boolean = call(context, "expandNotificationsPanel") ||
        ActionService.perform(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)

    fun expandQuickSettings(context: Context): Boolean = call(context, "expandSettingsPanel") ||
        ActionService.perform(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)

    fun lockScreen(): Boolean = ActionService.perform(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)

    fun recents(): Boolean = ActionService.perform(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)

    /** Debug command `fail_statusbar`: the fallback path (acceptance 3) without a device that refuses the call. */
    @Volatile var debugFail = false

    private fun call(context: Context, method: String): Boolean = try {
        if (debugFail) throw NoSuchMethodException("debug: $method")
        @Suppress("WrongConstant")
        val sbm = context.getSystemService("statusbar") ?: throw IllegalStateException("no status bar service")
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(sbm)
        true
    } catch (e: Throwable) {
        Log.w("OFGestures", "$method failed", e)
        false
    }
}
