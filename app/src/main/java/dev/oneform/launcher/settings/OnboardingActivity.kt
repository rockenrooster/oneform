package dev.oneform.launcher.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.boot.DefaultHomeMonitor
import dev.oneform.launcher.boot.OemInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * First run (DESIGN 9, mockup F11, F12): three skippable steps. 1. Welcome; 2. Start with (fresh layout; backups
 * arrive in phase 08); 3. Optional extras, with the OxygenOS card on OnePlus, OPPO and realme devices. The last
 * button asks for the home role: Android's PermissionController starts the new home as soon as the role is granted,
 * so the dialog comes last and ends on OneForm's home, where a one-time hint line waits above the dock.
 */
class OnboardingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as OneFormApp).graph
        setContent { OfTheme { ReadableWidth { Onboarding(graph) { removeTask -> if (removeTask) finishAndRemoveTask() else finish() } } } }
    }

    /** The system went home after the role grant; a stopped activity gets its result only on resume, so close here. */
    override fun onStop() {
        super.onStop()
        if (!isFinishing && DefaultHomeMonitor.isHome(this)) finishAndRemoveTask()
    }
}

@Composable
private fun Onboarding(graph: AppGraph, finish: (removeTask: Boolean) -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var isHome by remember { mutableStateOf(DefaultHomeMonitor.isHome(context)) }
    val scope = rememberCoroutineScope()
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isHome = DefaultHomeMonitor.isHome(context)
        if (isHome) {
            goHome(context)   // the system usually did already
            finish(true)
        }
    }
    BackHandler(enabled = step > 0) { step-- }
    var importSummary by rememberSaveable { mutableStateOf<String?>(null) }

    AnimatedContent(step, transitionSpec = { fadeIn(tween(dev.oneform.launcher.ui.Motion.SETTINGS_NAV_MS)) togetherWith fadeOut(tween(dev.oneform.launcher.ui.Motion.SETTINGS_EXIT_FADE_MS)) }, label = "onboarding") { st ->
        when (st) {
            0 -> Welcome(
                onPrimary = { step = 1 },
                onLater = {
                    // Settings opens in this task; keep the task, close only onboarding.
                    context.startActivity(Intent(context, SettingsActivity::class.java))
                    finish(false)
                },
            )
            1 -> StartWith(graph) { summary ->
                importSummary = summary
                step = 2
            }
            else -> Optional(graph, if (isHome) "Done" else "Set as home app", importSummary) {
                scope.launch(Dispatchers.IO) {
                    if (graph.dpPrefs.homeHint == 0) graph.dpPrefs.homeHint = 1
                    withContext(Dispatchers.Main) {
                        if (isHome) {
                            goHome(context)
                            finish(true)
                        } else {
                            role.launch(homeRoleIntent(context))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Steps(current: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).semantics(mergeDescendants = true) { contentDescription = "Step ${current + 1} of 3" },
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(3) { i ->
            Box(
                Modifier.padding(horizontal = 4.dp).size(if (i == current) 20.dp else 8.dp, 8.dp).clip(CircleShape)
                    .background(if (i == current) Colors.primary else Colors.outlineVariant),
            )
        }
    }
}

@Composable
private fun Welcome(onPrimary: () -> Unit, onLater: () -> Unit) {
    // The wallpaper shows above the panel: OneForm's home screen is the wallpaper first (DESIGN 1).
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Colors.surface)
                .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Text("OneForm", style = MaterialTheme.typography.displaySmall, color = Colors.onSurface, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            Text("A fast, quiet home screen.", style = MaterialTheme.typography.titleMedium, color = Colors.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            for (fact in listOf("No account, no ads, no tracking","Your layout, backed up as a file you can read", "Everything can be undone")) {
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(dev.oneform.launcher.ui.GlyphDrawable.Glyph.CHECK, Colors.primary, 20.dp)
                    Spacer(Modifier.size(12.dp))
                    Text(fact, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurface)
                }
            }
            Spacer(Modifier.height(24.dp))
            FilledButton("Get started", Modifier.fillMaxWidth(), height = 56.dp, onClick = onPrimary)
            Spacer(Modifier.height(4.dp))
            TextButton("Not now", Modifier.fillMaxWidth(), onClick = onLater)
            Steps(0)
        }
    }
}

@Composable
private fun StepPage(title: String, subtitle: String, step: Int, button: String, onButton: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Colors.surface).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(
                title, style = MaterialTheme.typography.headlineSmall, color = Colors.onSurface,
                modifier = Modifier.padding(start = 8.dp, top = 32.dp).semantics { heading() },
            )
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 16.dp))
            content()
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            FilledButton(button, Modifier.fillMaxWidth(), height = 56.dp, onClick = onButton)
            Steps(step)
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, outlined: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.padding(vertical = 6.dp).fillMaxWidth().clip(shape).background(Colors.surfaceContainerHigh)
            .then(if (outlined) Modifier.border(1.dp, Colors.outlineVariant, shape) else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun StartWith(graph: AppGraph, onContinue: (importSummary: String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choice by rememberSaveable { mutableIntStateOf(0) }
    var backup by remember { mutableStateOf<dev.oneform.launcher.core.backup.Backup?>(null) }
    var note by remember { mutableStateOf("A OneForm, Nova Launcher, Lawnchair or Smart Launcher backup file") }
    var busy by remember { mutableStateOf(false) }
    fun chosen(b: dev.oneform.launcher.core.backup.Backup, which: Int) {
        backup = b
        choice = which
        val device = (b.manifest.device.fields["model"] as? dev.oneform.launcher.core.backup.Json.Str)?.value
        note = listOfNotNull(device?.let { d -> "From $d" }, b.manifest.created.take(10).takeIf { c -> c.isNotEmpty() }, "${b.items.size} items")
            .joinToString(", ")
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            readBackup(context, graph, uri).fold({ chosen(it, 1) }, { e -> note = dev.oneform.launcher.backup.BackupStore.message(e) })
        }
    }
    // The previous launcher's home screen, where it shares it (most keep it private: then only its backup file works).
    val launchers by androidx.compose.runtime.produceState(emptyList<dev.oneform.launcher.backup.ForeignBackup.Installed>()) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { dev.oneform.launcher.backup.ForeignBackup.installedLaunchers(context).filter { it.authority != null } }.getOrDefault(emptyList())
        }
    }
    var copyNote by remember { mutableStateOf<String?>(null) }
    StepPage("Start with", "You can change everything later.", 1, if (busy) "Importing" else "Continue", {
        val b = backup
        if (choice >= 1 && b != null && !busy) {
            busy = true
            scope.launch {
                val summary = runCatching { graph.importBackup(b).first.summary() }.getOrElse { "Import failed. Started fresh." }
                busy = false
                onContinue(summary)
            }
        } else if (!busy) onContinue(null)
    }) {
        Option("A fresh layout", "Phone, messages, browser and camera in the dock; every app in the drawer.", choice == 0, true) { choice = 0 }
        Option("A backup", if (choice == 1 || backup == null) note else "A OneForm, Nova Launcher, Lawnchair or Smart Launcher backup file", choice == 1, !busy) { pick.launch(arrayOf("*/*")) }
        launchers.forEachIndexed { n, l ->
            Option("${l.label}'s home screen", if (choice == 2 + n) note else copyNote ?: "Copy it as it is now", choice == 2 + n, !busy) {
                scope.launch {
                    val layout = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { dev.oneform.launcher.backup.ForeignBackup.readInstalled(context, l) }.getOrNull()
                    }
                    if (layout == null) copyNote = "${l.label} didn't share it. Use its backup file instead."
                    else foreignBackup(context, graph, layout).fold({ chosen(it, 2 + n) }, { e -> copyNote = dev.oneform.launcher.backup.BackupStore.message(e) })
                }
            }
        }
    }
}

@Composable
private fun Option(title: String, text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().alpha(if (enabled) 1f else 0.38f)
            .ofState(source, shape, layer = Colors.primary, pressedAlpha = 0.16f,
                base = if (selected) Colors.primaryContainer else Colors.surfaceContainerHigh)
            .then(if (selected) Modifier.border(2.dp, Colors.primary, shape) else Modifier)
            .selectable(selected, source, null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) Colors.onPrimaryContainer else Colors.onSurface)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (selected) Colors.onPrimaryContainer else Colors.onSurfaceVariant)
    }
}

@Composable
private fun Optional(graph: AppGraph, button: String, importSummary: String?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by produceState<Pair<Boolean, Boolean>?>(null) {
        value = withContext(Dispatchers.IO) { OemInfo.isOplus(context) to graph.dpPrefs.watchdog }
    }
    var watchdog by remember { mutableStateOf<Boolean?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Notification dots (phase 10): on needs Android's notification access, granted on its own page; the switch shows
    // the real state when the owner comes back.
    var resumed by remember { mutableIntStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumed++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val access = remember(resumed) { BadgeAccess.granted(context) }
    val restricted = remember(resumed) { BadgeAccess.restricted(context) }
    var wantDots by remember { mutableStateOf<Boolean?>(null) }
    StepPage("Optional", listOfNotNull(importSummary, "You can change these later in Settings.").joinToString(" "), 2, button, onDone) {
        Card {
            SwitchRowBare(
                "Notification dots",
                when {
                    access -> "A dot on apps with unread notifications"
                    wantDots == true && restricted -> "Android blocks this for apps installed from a file: in App info, open the menu and allow restricted settings, then come back"
                    else -> "A dot on apps with unread notifications. Asks for notification access"
                },
                access && (wantDots ?: (graph.model.currentSettings.badges != "off")),
            ) { on ->
                wantDots = on
                graph.model.setValue("badges", if (on) "dots" else "off")
                if (on && !access) { if (restricted) BadgeAccess.openAppInfo(context) else BadgeAccess.open(context) }
            }
        }
        if (state?.first == true) {
            Card(outlined = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("On OxygenOS", style = MaterialTheme.typography.titleMedium, color = Colors.onSurface, modifier = Modifier.weight(1f).semantics { heading() })
                    Text(Build.MODEL, style = MaterialTheme.typography.labelSmall, color = Colors.onSurfaceVariant)
                }
                for (p in OXYGEN_NOTES) {
                    Spacer(Modifier.height(8.dp))
                    Text(p, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                val on = watchdog ?: state?.second ?: false
                SwitchRowBare("Tell me if my home app changes", "A notification with a one-tap fix", on) { v ->
                    watchdog = v
                    scope.launch(Dispatchers.IO) { graph.dpPrefs.watchdog = v }
                    if (v && Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                TextButton("Battery settings (optional)") {
                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            }
        }
    }
}

/** DESIGN 9, plus the update case from R4 (docs/research/oneplus.md). */
private val OXYGEN_NOTES = listOf(
    "Recents and the swipe-home animation always come from the OnePlus launcher. Keep it installed and enabled.",
    "With gesture navigation, going home can pause for a moment. That pause is in OxygenOS; button navigation does not have it.",
    "OneForm starts before you unlock, so it stays your home app after a restart. After a system update, check Settings > Apps > Default apps > Home app.",
)

/** A switch line inside a card (no row inset). */
@Composable
private fun SwitchRowBare(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().ofState(source, RoundedCornerShape(12.dp))
            .toggleable(checked, source, null, true, Role.Switch, onChange)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Colors.onSurface)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant)
        }
        Switch(checked, null, colors = SwitchDefaults.colors(checkedTrackColor = Colors.primary, checkedThumbColor = Colors.onPrimary))
    }
}
