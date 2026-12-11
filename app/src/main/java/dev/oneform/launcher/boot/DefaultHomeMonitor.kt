package dev.oneform.launcher.boot

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.R

/**
 * Device-protected preferences: readable before the first unlock, so the watchdog can run at LOCKED_BOOT_COMPLETED.
 * Holds only flags, never layout data.
 */
class DpPrefs(context: Context) {
    private val sp: SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences("oneform-dp", Context.MODE_PRIVATE)

    var watchdog: Boolean
        get() = sp.getBoolean("watchdog", false)
        set(v) = sp.edit().putBoolean("watchdog", v).apply()
    var wasHomeRole: Boolean
        get() = sp.getBoolean("wasHomeRole", false)
        set(v) = sp.edit().putBoolean("wasHomeRole", v).apply()
    /** Debug override for the OxygenOS card (phase 07 acceptance 6). */
    var forceOplus: Boolean
        get() = sp.getBoolean("forceOplus", false)
        set(v) = sp.edit().putBoolean("forceOplus", v).apply()
    /** Home hint line after onboarding: 0 never asked, 1 show, 2 dismissed. */
    var homeHint: Int
        get() = sp.getInt("homeHint", 0)
        set(v) = sp.edit().putInt("homeHint", v).apply()
    /** Last cold start, process start to the first home frame, in ms (Settings > System > Diagnostics). */
    var lastColdStartMs: Long
        get() = sp.getLong("lastColdStartMs", -1L)
        set(v) = sp.edit().putLong("lastColdStartMs", v).apply()
}

/** OnePlus, OPPO and realme share ColorOS/OxygenOS (DESIGN 9). */
object OemInfo {
    fun isOplus(context: Context): Boolean =
        Build.MANUFACTURER.lowercase() in setOf("oneplus", "oppo", "realme") || DpPrefs(context).forceOplus
}

/**
 * PLAN 5.3 M2: remembers that OneForm held the HOME role and, if it is lost (OxygenOS reset, an update, or the user's
 * own choice), posts one notification when the user opted in. Never relaunches anything by itself.
 */
object DefaultHomeMonitor {
    private const val CHANNEL = "home_app"
    private const val NOTIFICATION_ID = 1

    fun isHome(context: Context): Boolean = runCatching {
        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }.getOrDefault(false)

    /** Any thread; cheap (one binder call, one prefs read). [reason] goes to the boot log. */
    fun check(context: Context, reason: String) {
        val app = context.applicationContext as? OneFormApp ?: return   // restricted restore process (R13)
        val prefs = DpPrefs(app)
        val d = WatchdogRules.decide(prefs.wasHomeRole, isHome(app), prefs.watchdog)
        if (d.wasHeldAfter != prefs.wasHomeRole) prefs.wasHomeRole = d.wasHeldAfter
        val log = app.graph.bootLog
        if (d.log) log.event(if (d.wasHeldAfter) "watchdog_home_gained:$reason" else "watchdog_home_lost:$reason")
        if (d.notify) notifyLost(app)
    }

    private fun notifyLost(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            (context.applicationContext as? OneFormApp)?.graph?.bootLog?.event("watchdog_no_notification_permission")
            return
        }
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_home), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val tap = PendingIntent.getActivity(
            context, 0, Intent(context, FixHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.home_lost_title))
            .setContentText(context.getString(R.string.home_lost_text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }

    fun cancel(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
}

/** The notification's target: asks for the HOME role at once (no UI of its own), then goes home if granted. */
class FixHomeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val intent = getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, 1)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        DefaultHomeMonitor.check(this, "fix_result")
        if (DefaultHomeMonitor.isHome(this)) {
            DefaultHomeMonitor.cancel(this)
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }
}
