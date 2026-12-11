package dev.oneform.launcher

import android.app.Application

/**
 * The process. Direct-boot aware: it can start before the first unlock, so nothing here may touch
 * credential-encrypted storage. [AppGraph] creates everything lazily; see `UnlockGate` (phase 01).
 */
class OneFormApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
