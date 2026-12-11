package dev.oneform.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.util.Log
import androidx.core.content.ContextCompat
import dev.oneform.launcher.boot.BootLog

/**
 * Process-wide unlock state (PLAN 6.3). OneForm is direct-boot aware, so the process can start before the first
 * unlock after a reboot. Until the gate opens, nothing may touch credential-encrypted storage (preferences,
 * databases), `LauncherApps`, shortcuts or `AppWidgetHost`. Work that needs them waits in [whenUnlocked].
 */
class UnlockGate(private val context: Context, private val bootLog: BootLog) {
    private val userManager = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val pending = ArrayList<() -> Unit>()
    private var receiver: BroadcastReceiver? = null

    @Volatile var isUnlocked: Boolean = userManager.isUserUnlocked
        private set

    /** True when this process started before the first unlock. */
    val startedLocked: Boolean = !isUnlocked

    init {
        if (!isUnlocked) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = open()
            }
            receiver = r
            ContextCompat.registerReceiver(
                context, r, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            // The user may have unlocked between the check and the registration.
            if (userManager.isUserUnlocked) main.post { open() }
        }
    }

    /** Runs [action] on the main thread now if unlocked, otherwise right after the unlock. Main thread only. */
    fun whenUnlocked(action: () -> Unit) {
        if (isUnlocked) action() else pending += action
    }

    /** Debug builds throw when credential-encrypted state is touched before the unlock (PLAN 10). */
    fun assertUnlocked(what: String) {
        if (isUnlocked || userManager.isUserUnlocked) return
        val message = "$what touched before the first unlock"
        if (BuildConfig.DEBUG) throw IllegalStateException(message)
        Log.w(TAG, message)
    }

    private fun open() {
        if (isUnlocked && receiver == null) return
        isUnlocked = true
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        bootLog.event("user_unlocked")
        val actions = ArrayList(pending)
        pending.clear()
        actions.forEach { it() }
    }

    private companion object {
        const val TAG = "OFGate"
    }
}
