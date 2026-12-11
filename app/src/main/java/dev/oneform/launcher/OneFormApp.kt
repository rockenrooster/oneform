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
    }
}
