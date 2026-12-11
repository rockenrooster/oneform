package dev.oneform.launcher.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

/**
 * The optional "OneForm actions" accessibility service (RC; PLAN 9 "double-tap-to-lock (needs an accessibility
 * service)", owner question 7). It asks for no events and no window content (res/xml/action_service.xml): it only
 * performs global actions for gestures (lock the screen, recent apps) and is the fallback for the notification shade
 * and quick settings where the status-bar call is refused. The owner switches it on in Android's accessibility
 * settings; nothing works through it until then.
 */
class ActionService : AccessibilityService() {
    override fun onServiceConnected() {
        current = WeakReference(this)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (current?.get() === this) current = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        @Volatile private var current: WeakReference<ActionService>? = null

        val isRunning: Boolean get() = current?.get() != null

        /** Whether the owner turned the service on in Android's settings (it may still be connecting). */
        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, ActionService::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            // Entries may be in the short form ("pkg/.Cls"): compare as component names, not text.
            return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == me }
        }

        /** Performs [action] (an `AccessibilityService.GLOBAL_ACTION_*`); false when the service is not running. */
        fun perform(action: Int): Boolean = current?.get()?.performGlobalAction(action) == true
    }
}
