package dev.oneform.launcher.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.oneform.launcher.OneFormApp

/** Records boot milestones in [BootLog]. Direct-boot aware, so LOCKED_BOOT_COMPLETED arrives before the unlock. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> "locked_boot"
            Intent.ACTION_BOOT_COMPLETED -> "boot_completed"
            else -> return
        }
        val pending = goAsync()
        (context.applicationContext as OneFormApp).graph.bootLog.event(event) {
            // PLAN M2: the role check runs on the log's thread, then the broadcast finishes.
            runCatching { DefaultHomeMonitor.check(context, event) }
            pending.finish()
        }
    }
}
