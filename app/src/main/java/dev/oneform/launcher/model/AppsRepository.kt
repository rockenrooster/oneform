package dev.oneform.launcher.model

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Collator
import java.util.concurrent.Executor

/**
 * Launchable apps from `LauncherApps`, on the model thread only: the main user, work profiles and (API 35+, while
 * OneForm is the home app) the private space (PLAN 10 T4, R7).
 */
class AppsRepository(private val context: Context, private val handler: Handler) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val mainUser: UserHandle = Process.myUserHandle()
    private var callback: LauncherApps.Callback? = null
    private var sessionCallback: PackageInstaller.SessionCallback? = null

    /** A profile and its state, for the drawer's tabs and sections. */
    data class ProfileState(val user: UserHandle, val profile: Profile, val quiet: Boolean)

    /** Every profile the launcher can see (the main user first). */
    fun profiles(): List<ProfileState> {
        val users = runCatching { launcherApps.profiles }.getOrNull() ?: listOf(mainUser)
        return users.map { u -> ProfileState(u, profileOf(u), u != mainUser && runCatching { userManager.isQuietModeEnabled(u) }.getOrDefault(false)) }
            .sortedBy { it.profile.ordinal }
    }

    fun profileOf(user: UserHandle): Profile = when {
        user == mainUser -> Profile.MAIN
        Build.VERSION.SDK_INT >= 35 && runCatching {
            launcherApps.getLauncherUserInfo(user)?.userType == UserManager.USER_TYPE_PROFILE_PRIVATE
        }.getOrDefault(false) -> Profile.PRIVATE
        else -> Profile.WORK
    }

    fun loadAll(): List<AppEntry> {
        val collator = Collator.getInstance()
        val out = ArrayList<AppEntry>()
        for (p in profiles()) {
            val list = runCatching { launcherApps.getActivityList(null, p.user) }.getOrNull() ?: continue
            for (it in list) {
                val suspended = it.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED != 0
                out += AppEntry(ComponentKey(it.componentName, it.user), it.label.toString().trim(), it, p.profile, suspended)
            }
        }
        return out.sortedWith { a, b -> collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.key.toString().compareTo(b.key.toString()) }
    }

    /** Work profile pause and private space lock (`requestQuietModeEnabled`; the system asks for credentials). */
    fun setQuietMode(user: UserHandle, quiet: Boolean): Boolean =
        runCatching { userManager.requestQuietModeEnabled(quiet, user) }.getOrDefault(false)

    /** The private space's settings page: `getPrivateSpaceSettingsIntent` exists from API 36 (R7, lint NewApi). */
    fun privateSpaceSettings(): android.content.IntentSender? =
        if (Build.VERSION.SDK_INT >= 36) runCatching { launcherApps.privateSpaceSettingsIntent }.getOrNull() else null

    /**
     * [onChanged] runs on the model thread with the package that changed (null: several, a profile, or unknown).
     * [onSession]: install sessions (progress for pending icons), on the model thread.
     */
    fun listen(
        onChanged: (String?) -> Unit,
        onShortcuts: (String, UserHandle) -> Unit = { _, _ -> },
        onSession: (String, UserHandle, Float?) -> Unit = { _, _, _ -> },
    ) {
        if (callback != null) return
        val cb = object : LauncherApps.Callback() {
            override fun onShortcutsChanged(
                packageName: String, shortcuts: MutableList<android.content.pm.ShortcutInfo>, user: UserHandle,
            ) = onShortcuts(packageName, user)
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChanged(packageName)
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChanged(null)
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChanged(null)
            override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = onChanged(null)
            override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = onChanged(null)
        }
        callback = cb
        launcherApps.registerCallback(cb, handler)

        // Profiles: added, removed, paused, resumed, locked, unlocked.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            if (Build.VERSION.SDK_INT >= 35) {
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = onChanged(null)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(receiver, filter, null, handler)

        // Install sessions (DESIGN 11 "App being installed"): progress by package.
        val executor = Executor { handler.post(it) }
        val sessions = object : PackageInstaller.SessionCallback() {
            private val byId = HashMap<Int, Pair<String, UserHandle>>()
            /** Sessions without a package name yet: not asked again on every progress step (efficiency review). */
            private val unknown = HashSet<Int>()
            private fun info(id: Int): Pair<String, UserHandle>? {
                byId[id]?.let { return it }
                if (id in unknown) return null
                val found = runCatching { launcherApps.allPackageInstallerSessions.firstOrNull { it.sessionId == id } }.getOrNull()
                    ?.let { s -> s.appPackageName?.let { it to (s.user) } }
                if (found == null) unknown += id else byId[id] = found
                return found
            }
            override fun onCreated(sessionId: Int) { info(sessionId)?.let { onSession(it.first, it.second, 0f) } }
            // The package name can arrive later: ask again then.
            override fun onBadgingChanged(sessionId: Int) { unknown -= sessionId }
            override fun onActiveChanged(sessionId: Int, active: Boolean) { unknown -= sessionId }
            override fun onProgressChanged(sessionId: Int, progress: Float) {
                info(sessionId)?.let { onSession(it.first, it.second, progress) }
            }
            override fun onFinished(sessionId: Int, success: Boolean) {
                unknown -= sessionId
                (byId.remove(sessionId) ?: info(sessionId))?.let { onSession(it.first, it.second, null) }
                unknown -= sessionId
            }
        }
        sessionCallback = sessions
        runCatching { launcherApps.registerPackageInstallerSessionCallback(executor, sessions) }
    }
}
