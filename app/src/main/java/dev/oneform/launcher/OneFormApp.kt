package dev.oneform.launcher

import android.app.Application
import android.os.StrictMode

/**
 * The process. Direct-boot aware: it can start before the first unlock, so nothing here may touch
 * credential-encrypted storage. [AppGraph] creates everything lazily; see [UnlockGate].
 */
class OneFormApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().penaltyLog().build())
        }
        graph = AppGraph(this)
        graph.bootLog.event("process_start")
        graph.unlockGate   // registers for ACTION_USER_UNLOCKED when the process starts locked
        // The baseline profile (PLAN 12 T2): androidx.startup is removed (PLAN 6), so ProfileInstaller is called here,
        // well after the first frame and off the main thread. It writes once per app version.
        graph.unlockGate.whenUnlocked {
            android.os.Handler(mainLooper).postDelayed({
                graph.backupExecutor.execute { runCatching { androidx.profileinstaller.ProfileInstaller.writeProfile(this) } }
            }, PROFILE_DELAY_MS)
        }
    }

    private companion object {
        const val PROFILE_DELAY_MS = 10_000L
    }
}
