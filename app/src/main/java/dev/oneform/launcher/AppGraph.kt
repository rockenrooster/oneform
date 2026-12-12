package dev.oneform.launcher

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import dev.oneform.launcher.boot.BootLog
import dev.oneform.launcher.data.UserSerials
import dev.oneform.launcher.home.HomeActivity
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.model.AppsRepository
import dev.oneform.launcher.model.LauncherModel
import java.lang.ref.WeakReference

/**
 * Manual wiring: one instance per process, every member `lazy` so nothing is built before it is used. Members that
 * touch credential-encrypted storage, `LauncherApps` or widgets are only reached after [unlockGate] opens.
 */
class AppGraph(val app: Context) {
    val bootLog by lazy { BootLog(app) }
    val unlockGate by lazy { UnlockGate(app, bootLog) }

    /** The single writer thread (PLAN 6.3). */
    val modelHandler: Handler by lazy {
        val thread = HandlerThread("of-model", Process.THREAD_PRIORITY_DEFAULT)
        thread.start()
        Handler(thread.looper)
    }

    val userSerials by lazy { UserSerials(app) }
    val iconLoader by lazy { IconLoader(app, userSerials) }

    val appsRepository by lazy {
        unlockGate.assertUnlocked("LauncherApps")
        AppsRepository(app, modelHandler)
    }

    val shortcutRepository by lazy { dev.oneform.launcher.model.ShortcutRepository(app) }

    /** Widgets (phase 05): created only after the unlock (the widget service has nothing for a locked user, R3). */
    val widgetHost by lazy {
        unlockGate.assertUnlocked("AppWidgetHost")
        dev.oneform.launcher.widgets.WidgetHost(app)
    }

    val model by lazy {
        LauncherModel(app, modelHandler, unlockGate, iconLoader, userSerials, { appsRepository }, { shortcutRepository }, { widgetHost })
    }

    /** Notification badges (PLAN 10 T1): kept on the model thread, delivered on main. */
    val badges by lazy { dev.oneform.launcher.notify.BadgeRepository(modelHandler) { model.currentSettings.badges } }

    /** Main thread: run after home re-binds (settings previews redraw from the real home). */
    val homeListeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()

    /** Home window frame statistics from Settings > System > Measure (phase 07): count, janky %, p95 ms. */
    @Volatile var lastFrameStats: Triple<Int, Float, Float>? = null

    val dpPrefs by lazy { dev.oneform.launcher.boot.DpPrefs(app) }

    /** File reading and writing for backups (never the main thread, never the model thread's queue). */
    val backupExecutor: java.util.concurrent.ExecutorService by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "of-backup").apply { isDaemon = true } }
    }
    val backupStore by lazy { dev.oneform.launcher.backup.BackupStore(app) }

    /**
     * The in-app updater (GitHub releases; docs/RELEASE_PIPELINE.md). Credential-encrypted cache: used only after the
     * unlock. Builds without a build number (local, debug, staging) never ask.
     */
    val updater by lazy {
        unlockGate.assertUnlocked("Updater")
        dev.oneform.launcher.update.Updater(
            BuildConfig.BUILD_NUMBER, dev.oneform.launcher.update.Updater.REPO, { java.io.File(app.cacheDir, "updates") },
            dev.oneform.launcher.update.UrlHttp, { dev.oneform.launcher.update.Installer.verify(app, it) },
            System::currentTimeMillis,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
            // In OneForm's preferences, which the model has loaded by the time home checks (no disk read on main).
            object : dev.oneform.launcher.update.Updater.LastCheck {
                private val sp get() = app.getSharedPreferences(dev.oneform.launcher.data.Prefs.FILE, android.content.Context.MODE_PRIVATE)
                override fun get() = sp.getLong("lastUpdateCheck", 0L)
                override fun set(time: Long) = sp.edit().putLong("lastUpdateCheck", time).apply()
            },
        )
    }

    /** The update build the home screen already announced (one snackbar per build and process). */
    @Volatile var announcedUpdate = 0

    /** The live home activity, for the debug receiver. */
    @Volatile var home: WeakReference<HomeActivity>? = null
}
