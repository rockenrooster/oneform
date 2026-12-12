package dev.oneform.launcher.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.core.badges.BadgeFilter
import dev.oneform.launcher.core.badges.BadgeTable
import java.lang.ref.WeakReference

/**
 * Notification badges (PLAN 10 T1, R9): Android binds this listener once the user grants notification access.
 * Not direct-boot aware. Every callback is handed to [BadgeRepository] on the model thread. With badges Off the
 * listener asks to be unbound ([requestUnbind]); turning them on again asks for a rebind.
 */
class BadgeListenerService : NotificationListenerService() {
    private val repo: BadgeRepository? get() = (application as? OneFormApp)?.graph?.badges

    override fun onListenerConnected() {
        Log.i(TAG, "connected")
        current = WeakReference(this)
        val graph = (application as? OneFormApp)?.graph ?: return
        val r = graph.badges
        // The model loads first (the setting must be the saved one); the repository then unbinds if badges are Off.
        graph.model.ensureLoaded()
        val active = runCatching { activeNotifications }.getOrNull() ?: emptyArray()
        r.replaceAll(active.toList(), runCatching { currentRanking }.getOrNull())
    }

    override fun onListenerDisconnected() {
        Log.i(TAG, "disconnected")
        if (current?.get() === this) current = null
        repo?.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        repo?.posted(sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap) {
        repo?.removed(sbn.key)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) {
        repo?.rankingChanged(rankingMap)
    }

    companion object {
        private const val TAG = "OFBadges"
        @Volatile private var current: WeakReference<BadgeListenerService>? = null

        fun component(context: Context) = ComponentName(context, BadgeListenerService::class.java)

        fun hasAccess(context: Context): Boolean =
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))

        /** True while Android has the listener bound (dump; acceptance 1). */
        val isConnected: Boolean get() = current?.get() != null

        /** Settings "Off": the bound listener lets go. */
        fun unbind() {
            current?.get()?.let { runCatching { it.requestUnbind() } }
        }

        /** Settings "Dots"/"Counts" again: Android binds the listener again (only if access is granted). */
        fun rebind(context: Context) {
            if (!hasAccess(context)) return
            runCatching { requestRebind(component(context)) }
        }

        /** The menu's notification row: cancels it when it auto-cancels. */
        fun cancel(key: String) {
            current?.get()?.let { runCatching { it.cancelNotification(key) } }
        }
    }
}

/**
 * The counted notifications ([BadgeTable]) and their per-app badges, kept on the model thread; [listeners] get the
 * badges on the main thread. The menu's newest-notification row reads [newest].
 */
class BadgeRepository(private val handler: Handler, private val settings: () -> String) {
    /** What the home screen needs for one app. */
    data class Badge(val count: Int, val notifications: Int, val title: CharSequence?, val text: CharSequence?,
                     val key: String, val contentIntent: PendingIntent?, val autoCancel: Boolean)

    private val main = Handler(Looper.getMainLooper())
    private val table = BadgeTable<UserHandle>()
    private val intents = HashMap<String, Pair<PendingIntent?, Boolean>>()
    /** The current badges by (package, user): written on the model thread, read anywhere (an immutable snapshot). */
    @Volatile var badges: Map<BadgeTable.App<UserHandle>, Badge> = emptyMap()
        private set
    val listeners = java.util.concurrent.CopyOnWriteArraySet<(Map<BadgeTable.App<UserHandle>, Badge>) -> Unit>()

    /** "dots", "counts" or "off" (the setting); the listener unbinds itself when this is "off". */
    fun wanted(): Boolean = settings() != "off"

    fun replaceAll(list: List<StatusBarNotification>, ranking: NotificationListenerService.RankingMap?) = handler.post {
        table.clear()
        intents.clear()
        flagsOk.clear()
        if (!wanted()) {
            Log.i("OFBadges", "badges are off: unbinding")
            BadgeListenerService.unbind()
        } else {
            for (sbn in list) put(sbn, ranking)
        }
        publish()
    }

    fun posted(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?) = handler.post {
        put(sbn, ranking)
        publish()
    }

    fun removed(key: String) = handler.post {
        table.remove(key)
        intents.remove(key)
        flagsOk.remove(key)
        publish()
    }

    /** The user changed a channel's or app's badge setting: every stored notification is checked again. */
    fun rankingChanged(ranking: NotificationListenerService.RankingMap) = handler.post {
        val r = NotificationListenerService.Ranking()
        for (e in table.entries().toList()) {
            if (!ranking.getRanking(e.key, r)) continue
            val counted = flagsOk[e.key] == true && r.canShowBadge()
            if (counted != e.counted) table.put(BadgeTable.Entry(e.key, e.app, e.number, e.postTime, e.title, e.text, counted))
        }
        publish()
    }

    fun clear() = handler.post {
        table.clear()
        intents.clear()
        flagsOk.clear()
        publish()
    }

    /** Per key: the flags part of [BadgeFilter.counts] (everything but the ranking, which can change later). */
    private val flagsOk = HashMap<String, Boolean>()

    private fun put(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?) {
        val n = sbn.notification
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)
        val r = NotificationListenerService.Ranking()
        val canShow = ranking?.getRanking(sbn.key, r) != true || r.canShowBadge()
        val flags = BadgeFilter.Flags(
            canShowBadge = true,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0 || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            hasTitle = !TextUtils.isEmpty(title), hasText = !TextUtils.isEmpty(text),
        )
        val ok = BadgeFilter.counts(flags)
        flagsOk[sbn.key] = ok
        table.put(BadgeTable.Entry(sbn.key, BadgeTable.App(sbn.packageName, sbn.user), n.number, sbn.postTime, title, text, ok && canShow))
        intents[sbn.key] = n.contentIntent to (n.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    /** What home draws per app: the count (a dot when above 0). Model thread. */
    private var shownCounts: Map<BadgeTable.App<UserHandle>, Int> = emptyMap()

    /**
     * Efficiency review: the full badges (the menu's newest title and text) are replaced here, on the model thread;
     * home's listeners run only when a count changes. A chat whose notification text changes every second, or a
     * download repainting its progress, no longer wakes the main thread or re-binds the drawer.
     */
    private fun publish() {
        val out = HashMap<BadgeTable.App<UserHandle>, Badge>()
        for ((app, b) in table.badges()) {
            val (pi, auto) = intents[b.newest.key] ?: (null to false)
            out[app] = Badge(b.count, b.notifications, b.newest.title, b.newest.text, b.newest.key, pi, auto)
        }
        badges = out
        val counts = out.mapValues { it.value.count }
        if (counts == shownCounts) return
        shownCounts = counts
        val newest = out.values.maxOfOrNull { b -> table.entries().firstOrNull { it.key == b.key }?.postTime ?: 0L } ?: 0L
        main.post {
            listeners.forEach { it(out) }
            // Acceptance 1 (within 500 ms): the newest counted notification's post time to the badges on screen.
            if (newest > 0) Log.d("OFBadges", "published ${out.size} apps, ${System.currentTimeMillis() - newest} ms after the newest post")
        }
    }
}
