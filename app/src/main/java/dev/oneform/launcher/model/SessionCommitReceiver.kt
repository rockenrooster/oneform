package dev.oneform.launcher.model

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Process
import android.os.UserHandle
import dev.oneform.launcher.OneFormApp

/**
 * `PackageInstaller.ACTION_SESSION_COMMITTED` (R7): Android sends it to the default launcher when a session for a
 * **new** install commits. Exported because the system sends it; any app could send it too, so the model only acts on
 * installs that [dev.oneform.launcher.core.install.InstallTracker] confirms (user reason, a fresh never-updated
 * package, launchable, not on home). Not direct-boot aware.
 */
class SessionCommitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PackageInstaller.ACTION_SESSION_COMMITTED) return
        val graph = (context.applicationContext as? OneFormApp)?.graph ?: return
        @Suppress("DEPRECATION")
        val info = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(PackageInstaller.EXTRA_SESSION, PackageInstaller.SessionInfo::class.java)
        else intent.getParcelableExtra(PackageInstaller.EXTRA_SESSION)) ?: return
        @Suppress("DEPRECATION")
        val user = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_USER)) ?: Process.myUserHandle()
        val pkg = info.appPackageName ?: return
        if (!graph.unlockGate.isUnlocked) return
        graph.model.onSessionCommitted(pkg, user, info.installReason)
    }
}
