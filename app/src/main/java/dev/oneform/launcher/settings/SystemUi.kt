package dev.oneform.launcher.settings

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.gestures.GestureAction
import dev.oneform.launcher.gestures.GestureAction.Gesture
import dev.oneform.launcher.notify.BadgeListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ---- Notification badges (DESIGN 11, 12; PLAN 10 T1) -------------------------------------------------------------

object BadgeAccess {
    fun granted(context: Context) = BadgeListenerService.hasAccess(context)

    /**
     * Android 13+ "restricted settings" (docs/research/restricted-settings.md): a sideloaded install cannot get
     * notification access until the user allows it in App info. The app-op says whether that was allowed.
     */
    fun restricted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val ops = context.getSystemService(AppOpsManager::class.java)
        return runCatching {
            ops.unsafeCheckOpNoThrow("android:access_restricted_settings", Process.myUid(), context.packageName) != AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /** The system page for OneForm's notification access (API 30+), else the list of listeners. */
    fun open(context: Context) {
        val component = BadgeListenerService.component(context).flattenToString()
        val detail = if (Build.VERSION.SDK_INT >= 30) Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component) else null
        runCatching { context.startActivity(detail ?: Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .recoverCatching { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    fun openAppInfo(context: Context) = runCatching {
        context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }
}

fun badgeSummary(s: Settings, access: Boolean): String = when {
    s.badges == "off" -> "Off"
    !access -> "Off: needs notification access"
    s.badges == "counts" -> "Counts"
    else -> "Dots"
}

@Composable
fun BadgesPage(graph: AppGraph, s: Settings, set: (String, Any) -> Unit, tick: Int, hl: String?) {
    val context = LocalContext.current
    val access = remember(tick) { BadgeAccess.granted(context) }
    val restricted = remember(tick) { BadgeAccess.restricted(context) }
    if (!access && s.badges != "off") {
        if (restricted) {
            StateCard(
                "Dots need notification access",
                "Android limits this for apps installed from a file. 1. Tap App info, then the menu (three dots) and " +
                    "\"Allow restricted settings\". 2. Come back and tap Allow. If the menu item is missing, tap Allow " +
                    "once first: Android adds it after a first try.",
                "App info",
            ) { BadgeAccess.openAppInfo(context) }
            Row(Modifier.padding(horizontal = 16.dp)) { TextButton("Allow") { BadgeAccess.open(context) } }
        } else {
            StateCard("Dots need notification access", "OneForm reads only which apps have notifications, to show their dots.", "Allow") {
                BadgeAccess.open(context)
            }
        }
    }
    BadgePreview(s.badges)
    ChoiceRow(
        "Notification badges", listOf("off" to "Off", "dots" to "Dots", "counts" to "Counts"), s.badges, hl == "Notification dots",
    ) { set("badges", it) }
    ActionRow(
        "Notification access", if (access) "Allowed. Turn it off in Android's settings." else "Not allowed",
        highlight = hl == "Notification access",
    ) { BadgeAccess.open(context) }
}

/** DESIGN 12 "Icon with badge": OneForm's own icon with a dot or a count, as home draws it. */
@Composable
private fun BadgePreview(mode: String) {
    val palette = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { c ->
                dev.oneform.launcher.home.IconView(c, onWallpaper = false).apply {
                    val d = c.resources.displayMetrics.density
                    val icon = runCatching {
                        val dr = c.packageManager.getApplicationIcon(c.packageName)
                        val px = (54 * d).roundToInt()
                        android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                            dr.setBounds(0, 0, px, px)
                            dr.draw(android.graphics.Canvas(b))
                        }
                    }.getOrNull()
                    bind(null, "OneForm", icon)
                    applyStyle((54 * d).roundToInt(), 12 * d, (16 * d).roundToInt(), (6 * d).roundToInt(), true, palette, false)
                    isClickable = false
                    isFocusable = false
                }
            },
            update = { it.setBadge(if (mode == "off") 0 else 3, mode == "counts") },
            modifier = Modifier.size(96.dp),
        )
    }
}

// ---- Search extras (RC) ------------------------------------------------------------------------------------------

/** Contacts in search: asks for the contacts permission when switched on; a refusal leaves it off. */
@Composable
fun ContactsSearchRow(s: Settings, set: (String, Any) -> Unit, highlight: Boolean) {
    val context = LocalContext.current
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> set("searchContacts", granted) }
    val granted = context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    SwitchRow(
        "Contacts", when {
            granted -> "Names from your contacts"
            s.searchContacts -> "Needs the contacts permission"
            else -> "Names from your contacts; asks for the contacts permission"
        },
        s.searchContacts && granted, highlight = highlight,
    ) { on ->
        if (on && !granted) permission.launch(android.Manifest.permission.READ_CONTACTS) else set("searchContacts", on)
    }
}

// ---- Gestures (DESIGN 5, 12; PLAN 10 T2) ---------------------------------------------------------------------------

private fun Settings.valueOf(g: Gesture): String = when (g) {
    Gesture.SWIPE_UP -> gestureUp
    Gesture.SWIPE_DOWN -> gestureDown
    Gesture.DOUBLE_TAP -> gestureDoubleTap
    Gesture.PINCH -> gesturePinch
    Gesture.HOME -> gestureHome
}

/** The text for an action: fixed ones by name, apps and shortcuts by their label (resolved off the main thread). */
private fun actionLabel(context: Context, graph: AppGraph, a: GestureAction?, g: Gesture): String = when (a) {
    null -> "Nothing"
    is GestureAction.App -> {
        val user = graph.userSerials.user(a.serial)
        val cn = android.content.ComponentName.unflattenFromString(a.component)
        val label = if (user != null && cn != null) runCatching {
            context.getSystemService(LauncherApps::class.java).resolveActivity(Intent().setComponent(cn), user)?.label?.toString()
        }.getOrNull() else null
        "Open ${label ?: "an app that isn't installed"}"
    }
    is GestureAction.Shortcut -> {
        val user = graph.userSerials.user(a.serial)
        val label = user?.let { u -> runCatching { graph.shortcutRepository.find(a.packageName, listOf(a.id), u).firstOrNull()?.shortLabel?.toString() }.getOrNull() }
        "Open ${label ?: "a shortcut"}"
    }
    GestureAction.None -> if (g == Gesture.HOME) "Go to the home page" else "Nothing"
    else -> GestureAction.label(a)
}

fun gestureSummary(s: Settings): String {
    fun short(v: String) = when (GestureAction.parse(v)) {
        GestureAction.Drawer -> "drawer"
        GestureAction.Search -> "search"
        GestureAction.Notifications -> "notifications"
        GestureAction.QuickSettings -> "quick settings"
        GestureAction.Edit -> "edit"
        GestureAction.LockScreen -> "lock screen"
        GestureAction.Recents -> "recent apps"
        GestureAction.None, null -> "nothing"
        is GestureAction.App -> "an app"
        is GestureAction.Shortcut -> "a shortcut"
    }
    return "Swipe up: ${short(s.gestureUp)}. Swipe down: ${short(s.gestureDown)}"
}

@Composable
fun GesturesPage(graph: AppGraph, s: Settings, set: (String, Any) -> Unit, hl: String?) {
    val context = LocalContext.current
    var choosing by remember { mutableStateOf<Gesture?>(null) }
    // Lock screen and recent apps run through the optional accessibility service: a card while it is off.
    val wantsService = Gesture.values().any { GestureAction.needsService(GestureAction.parse(s.valueOf(it))) }
    val serviceOn = remember(s, choosing) { dev.oneform.launcher.gestures.ActionService.isEnabled(context) }
    if (wantsService && !serviceOn) {
        StateCard(
            "Turn on OneForm gesture actions",
            "Locking the screen and opening recent apps need OneForm's accessibility service. It performs only those " +
                "actions and reads nothing on screen. Installed from a file? Android first asks you to allow restricted " +
                "settings in OneForm's App info.",
            "Accessibility settings",
        ) { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
    }
    for (g in Gesture.values()) {
        val current = s.valueOf(g)
        val label by produceState(GestureAction.parse(current)?.let { if (it is GestureAction.App || it is GestureAction.Shortcut) "" else actionLabel(context, graph, it, g) } ?: "Nothing", current) {
            value = withContext(Dispatchers.IO) { actionLabel(context, graph, GestureAction.parse(current), g) }
        }
        ActionRow(g.title, label, highlight = hl == g.title) { choosing = g }
    }
    SectionHeader("Always")
    ActionRow("Tap, long-press, page swipes and Back", "Launch, menu or edit mode, pages, and close what is open. These don't change.")
    choosing?.let { g -> GestureChooser(graph, g, s.valueOf(g), onPick = { set(g.key, it); choosing = null }) { choosing = null } }
}

/** The chooser sheet (DESIGN 12): the fixed actions, then "Open an app" and "Open a shortcut" lists. */
@Composable
private fun GestureChooser(graph: AppGraph, g: Gesture, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var list by remember { mutableStateOf<String?>(null) }   // null, "apps" or "shortcuts"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(g.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (list) {
                    null -> {
                        val fixed = if (g == Gesture.HOME) listOf(GestureAction.None, GestureAction.Drawer, GestureAction.Search, GestureAction.Notifications, GestureAction.Recents, GestureAction.Edit)
                        else GestureAction.FIXED
                        for (a in fixed) ChoiceLine(actionLabel(context, graph, a, g), a.value == current) { onPick(a.value) }
                        ChoiceLine("Open an app…", current.startsWith("app:")) { list = "apps" }
                        ChoiceLine("Open a shortcut…", current.startsWith("shortcut:")) { list = "shortcuts" }
                    }
                    "apps" -> {
                        val apps by produceState(emptyList<Pair<String, String>>()) {
                            value = withContext(Dispatchers.IO) {
                                val la = context.getSystemService(LauncherApps::class.java)
                                runCatching { la.getActivityList(null, Process.myUserHandle()) }.getOrDefault(emptyList())
                                    .sortedBy { it.label.toString().lowercase() }
                                    .map { it.label.toString() to GestureAction.App(it.componentName.flattenToString(), graph.userSerials.serial(it.user)).value }
                            }
                        }
                        for ((label, v) in apps) ChoiceLine(label, v == current) { onPick(v) }
                    }
                    else -> {
                        val shortcuts by produceState<List<Pair<String, String>>?>(null) {
                            graph.model.loadSearchShortcuts { found ->
                                value = found.map { (info, app) ->
                                    "${info.shortLabel ?: info.id} (${app.label})" to
                                        GestureAction.Shortcut(info.`package`, info.id, graph.userSerials.serial(info.userHandle)).value
                                }.sortedBy { it.first.lowercase() }
                            }
                        }
                        val sc = shortcuts
                        when {
                            sc == null -> Text("Loading…", style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant)
                            sc.isEmpty() -> Text(
                                "No app shortcuts found. OneForm needs to be the home app to read them.",
                                style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant,
                            )
                            else -> for ((label, v) in sc) ChoiceLine(label, v == current) { onPick(v) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(if (list == null) "Close" else "Back") { if (list == null) onDismiss() else list = null } },
    )
}

@Composable
private fun ChoiceLine(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .ofClickable(RoundedCornerShape(12.dp), role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = if (selected) Colors.primary else Colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (selected) Glyph(dev.oneform.launcher.ui.GlyphDrawable.Glyph.CHECK, Colors.primary, 20.dp)
    }
}
