package dev.oneform.launcher.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.backup.BackupStore
import dev.oneform.launcher.core.backup.Backup
import dev.oneform.launcher.core.backup.ImportPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

// ---- model calls as suspend functions --------------------------------------------------------------------------------

suspend fun AppGraph.snapshotBackup(): Backup = suspendCancellableCoroutine { c -> model.exportBackup { c.resume(it) } }

/** Imports [b]; returns the plan and the Undo token, or throws the model's error. */
suspend fun AppGraph.importBackup(b: Backup): Pair<ImportPlan, Long> = suspendCancellableCoroutine { c ->
    model.importBackup(b) { plan, token, err ->
        c.resumeWith(if (plan != null) Result.success(plan to token) else Result.failure(err ?: IllegalStateException("import failed")))
    }
}

suspend fun AppGraph.resetLayout(): Long = suspendCancellableCoroutine { c -> model.resetLayout { c.resume(it) } }

/**
 * A `.oneform` file, or another launcher's backup (Nova Launcher, Lawnchair, Smart Launcher: RC), as a [Backup]. A
 * foreign layout keeps the owner's current settings and app overrides.
 */
suspend fun readBackup(context: Context, graph: AppGraph, uri: Uri): Result<Backup> {
    val files = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openInputStream(uri)?.use { graph.backupStore.unzip(it) } ?: error("cannot open") }
    }.getOrElse { return Result.failure(it) }
    if (dev.oneform.launcher.core.backup.BackupSchema.MANIFEST in files || files.isEmpty()) {
        return withContext(Dispatchers.IO) { runCatching { dev.oneform.launcher.core.backup.BackupSchema.read(files) } }
    }
    val layout = withContext(Dispatchers.IO) { runCatching { dev.oneform.launcher.backup.ForeignBackup.read(context, files) }.getOrNull() }
        ?: return Result.failure(dev.oneform.launcher.core.backup.BackupException(dev.oneform.launcher.core.backup.BackupException.Kind.NOT_ONEFORM))
    return foreignBackup(context, graph, layout)
}

suspend fun foreignBackup(context: Context, graph: AppGraph, layout: dev.oneform.launcher.core.importer.ForeignLayout): Result<Backup> {
    if (layout.items.isEmpty()) return Result.failure(dev.oneform.launcher.core.backup.BackupException(dev.oneform.launcher.core.backup.BackupException.Kind.EMPTY))
    val current = graph.snapshotBackup()
    return withContext(Dispatchers.IO) { runCatching { dev.oneform.launcher.backup.ForeignBackup.toBackup(context, layout, current) } }
}

/** "Last backup today 14:02" (DESIGN 12), from exports and automatic backups. Disk: call off the main thread. */
fun lastBackupTime(context: Context, graph: AppGraph): Long? {
    val export = context.getSharedPreferences("oneform-backup", Context.MODE_PRIVATE).getLong("lastExport", 0L)
    val auto = graph.backupStore.list().firstOrNull()?.time ?: 0L
    return maxOf(export, auto).takeIf { it > 0 }
}

fun whenText(context: Context, time: Long): String {
    val clock = android.text.format.DateFormat.getTimeFormat(context).format(Date(time))
    return when {
        DateUtils.isToday(time) -> "today $clock"
        DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "yesterday $clock"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(time)) + " " + clock
    }
}

// ---- messages ------------------------------------------------------------------------------------------------------

/** One snackbar at a time (DESIGN 3): message, up to two actions, 5 s or the accessibility timeout. */
@Stable
class Messages {
    data class Snack(val text: String, val actions: List<Pair<String, () -> Unit>> = emptyList(), val id: Int)

    var current by mutableStateOf<Snack?>(null)
        private set
    private var counter = 0

    fun show(text: String, vararg actions: Pair<String, () -> Unit>) {
        current = Snack(text, actions.toList(), ++counter)
    }

    fun dismiss() {
        current = null
    }
}

@Composable
fun BoxScope.SnackbarOverlay(messages: Messages) {
    val context = LocalContext.current
    val snack = messages.current
    LaunchedEffect(snack?.id) {
        if (snack == null) return@LaunchedEffect
        val a11y = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        val ms = a11y.getRecommendedTimeoutMillis(5000, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT or
            android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS)
        delay(ms.toLong())
        if (messages.current?.id == snack.id) messages.dismiss()
    }
    AnimatedVisibility(
        visible = snack != null,
        enter = slideInVertically(tween(dev.oneform.launcher.ui.Motion.SNACKBAR_IN_MS.toInt())) { it / 4 } + fadeIn(tween(dev.oneform.launcher.ui.Motion.SNACKBAR_IN_MS.toInt())),
        exit = fadeOut(tween(dev.oneform.launcher.ui.Motion.SNACKBAR_OUT_MS.toInt())),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        val s = snack ?: return@AnimatedVisibility
        Row(
            Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth().heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp)).background(Colors.onSurface)
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s.text, style = MaterialTheme.typography.bodyMedium, color = Colors.surface, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            for ((label, action) in s.actions) {
                TextButtonOn(label, Colors.primaryContainer) {
                    messages.dismiss()
                    action()
                }
            }
        }
    }
}

@Composable
private fun TextButtonOn(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).ofClickable(RoundedCornerShape(24.dp), onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

// ---- the import confirmation and the result --------------------------------------------------------------------------

@Composable
fun ImportConfirmDialog(b: Backup, onImport: () -> Unit, onCancel: () -> Unit) {
    val device = b.manifest.device.fields["model"]?.let { (it as? dev.oneform.launcher.core.backup.Json.Str)?.value }
    val created = b.manifest.created.take(10)
    // Another launcher's layout (ForeignBackup): what can't come over, and that OneForm's own settings stay.
    val skipped = (b.manifest.device.fields["skipped"] as? dev.oneform.launcher.core.backup.Json.Num)?.value?.toInt()
    val foreign = skipped != null
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (foreign) "Use this home screen?" else "Import this backup?") },
        text = {
            Text(
                listOfNotNull(
                    listOfNotNull(device?.let { "From $it" }, created.takeIf { it.isNotEmpty() }).joinToString(", ").takeIf { it.isNotEmpty() },
                    "${b.items.size} items on ${b.pages} ${if (b.pages == 1) "page" else "pages"}, ${b.manifest.cols} x ${b.manifest.rows} grid, ${b.manifest.dock} in the dock.",
                    skipped?.takeIf { it > 0 }?.let { "$it ${if (it == 1) "item" else "items"} can't come over (links and system actions that aren't apps)." },
                    if (foreign) "Your OneForm settings stay as they are. Widgets need setting up again." else null,
                    "Your current home screen is saved as an automatic backup first.",
                ).joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = { TextButton("Import", onClick = onImport) },
        dismissButton = { TextButton("Cancel", onClick = onCancel) },
    )
}

@Composable
fun InfoDialog(title: String, text: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton("Close", onClick = onClose) },
    )
}

/** Shows the import result with Undo and, when something was left out or greyed, Details (DESIGN 11). */
fun showImportResult(graph: AppGraph, messages: Messages, plan: ImportPlan, token: Long, onDetails: (String) -> Unit) {
    val actions = ArrayList<Pair<String, () -> Unit>>()
    val details = plan.details()
    if (details.isNotEmpty()) actions += "Details" to { onDetails(details) }
    actions += "Undo" to { graph.model.undoImport(token) }
    messages.show(plan.summary(), *actions.toTypedArray())
}

// ---- Settings > Backup and restore (DESIGN 12) -------------------------------------------------------------------------

@Composable
fun BackupPage(graph: AppGraph, messages: Messages, tick: Int, hl: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val autos by produceState(emptyList<BackupStore.AutoFile>(), tick, refresh) {
        value = withContext(Dispatchers.IO) { graph.backupStore.list() }
    }
    var pending by remember { mutableStateOf<Backup?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf<BackupStore.AutoFile?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val r = runCatching {
                val b = graph.snapshotBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { graph.backupStore.write(b, it) } ?: error("cannot write")
                    context.getSharedPreferences("oneform-backup", Context.MODE_PRIVATE).edit().putLong("lastExport", System.currentTimeMillis()).apply()
                }
            }
            busy = false
            messages.show(if (r.isSuccess) "Exported." else "The file couldn't be written.")
            refresh++
        }
    }
    var folderMenu by remember { mutableStateOf(false) }
    val copyNow: () -> Unit = {
        scope.launch {
            busy = true
            val ok = runCatching { val b = graph.snapshotBackup(); withContext(Dispatchers.IO) { graph.backupStore.copyToFolder(b) } }.getOrDefault(false)
            busy = false
            messages.show(if (ok) "Copied to the folder." else "The folder couldn't be written.")
            refresh++
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        if (runCatching { graph.backupStore.setFolder(tree) }.isFailure) {
            messages.show("OneForm can't keep access to that folder. Choose another one.")
            return@rememberLauncherForActivityResult
        }
        copyNow()
    }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            readBackup(context, graph, uri).fold({ pending = it }, { messages.show(BackupStore.message(it)) })
        }
    }

    ActionRow("Export layout", "Home screen, folders, widgets and settings, as one file", enabled = !busy, highlight = hl == "Export layout") {
        createDoc.launch("OneForm-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.oneform")
    }
    ActionRow("Import layout", "Replace the home screen with a backup", enabled = !busy, highlight = hl == "Import layout") {
        openDoc.launch(arrayOf("*/*"))
    }

    // Another launcher's home screen (RC): its backup file, or straight from it where it shares its layout.
    SectionHeader("From another launcher")
    ActionRow(
        "Import from another launcher", "A Nova Launcher, Lawnchair or Smart Launcher backup file. Make one in that launcher's settings.",
        enabled = !busy, highlight = hl == "Import from another launcher",
    ) { openDoc.launch(arrayOf("*/*")) }
    val launchers by produceState(emptyList<dev.oneform.launcher.backup.ForeignBackup.Installed>(), tick) {
        value = withContext(Dispatchers.IO) { runCatching { dev.oneform.launcher.backup.ForeignBackup.installedLaunchers(context) }.getOrDefault(emptyList()) }
    }
    for (l in launchers) {
        if (l.authority != null) {
            ActionRow("Copy from ${l.label}", "Its current home screen", enabled = !busy) {
                scope.launch {
                    busy = true
                    val layout = withContext(Dispatchers.IO) { runCatching { dev.oneform.launcher.backup.ForeignBackup.readInstalled(context, l) }.getOrNull() }
                    if (layout == null) messages.show("${l.label} didn't share its home screen. Use a backup file instead.")
                    else foreignBackup(context, graph, layout).fold({ pending = it }, { messages.show(BackupStore.message(it)) })
                    busy = false
                }
            }
        } else {
            ActionRow(l.label, "Keeps its home screen private. Make a backup in its settings, if it has one, and import the file.", enabled = false)
        }
    }

    SectionHeader("Automatic backups")
    Text(
        "Made before an import, a reset or a grid change, and daily when something changed. The newest ${BackupStore.KEEP} are kept.",
        style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
    )
    // Daily copy to a folder the owner chooses (a cloud-synced folder, a memory card): Storage Access Framework.
    val folderName by produceState<String?>(null, tick, refresh) { value = withContext(Dispatchers.IO) { graph.backupStore.folderName() } }
    val store = graph.backupStore
    ActionRow(
        "Daily copy to a folder",
        when {
            store.folder == null -> "Off. Daily backups stay on this phone."
            store.folderFailed -> "Couldn't write to ${folderName ?: "the folder"} last time. Tap to choose it again."
            store.lastFolderCopy > 0 -> "${folderName ?: "Folder"}, last copied ${whenText(context, store.lastFolderCopy)}"
            else -> folderName ?: "Folder chosen"
        },
        highlight = hl == "Daily copy to a folder",
    ) { if (store.folder == null || store.folderFailed) pickFolder.launch(null) else folderMenu = true }
    if (autos.isEmpty()) {
        ActionRow("No automatic backups yet", highlight = hl == "Automatic backups")
    }
    autos.forEachIndexed { i, a ->
        ActionRow(
            whenText(context, a.time).replaceFirstChar { it.uppercase() }, BackupStore.reasonLabel(a.reason),
            highlight = hl == "Automatic backups" && i == 0,
        ) { chosen = a }
    }

    SectionHeader("Start over")
    ActionRow("Reset layout", "Back to the starting layout. A backup is made first.", highlight = hl == "Reset layout") { confirmReset = true }

    pending?.let { b ->
        ImportConfirmDialog(b, onImport = {
            pending = null
            scope.launch {
                busy = true
                runCatching { graph.importBackup(b) }
                    .onSuccess { (plan, token) -> showImportResult(graph, messages, plan, token) { details = it } }
                    .onFailure { messages.show("Import failed. Nothing was changed.") }
                busy = false
                refresh++
            }
        }, onCancel = { pending = null })
    }
    chosen?.let { a ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(whenText(context, a.time).replaceFirstChar { it.uppercase() }) },
            text = { Text(BackupStore.reasonLabel(a.reason), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton("Delete") {
                        chosen = null
                        scope.launch(Dispatchers.IO) { a.file.delete(); refresh++ }
                    }
                    TextButton("Share") {
                        chosen = null
                        share(context, a.file)
                    }
                    TextButton("Restore") {
                        chosen = null
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { graph.backupStore.read(a.file) } }
                                .fold({ pending = it }, { messages.show(BackupStore.message(it)) })
                        }
                    }
                }
            },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset the home screen?") },
            text = { Text("Everything goes back to the starting layout. An automatic backup is made first.", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton("Reset") {
                    confirmReset = false
                    scope.launch {
                        val token = graph.resetLayout()
                        messages.show("Layout reset.", "Undo" to { graph.model.undoImport(token) })
                        refresh++
                    }
                }
            },
            dismissButton = { TextButton("Cancel") { confirmReset = false } },
        )
    }
    if (folderMenu) {
        AlertDialog(
            onDismissRequest = { folderMenu = false },
            title = { Text("Daily copy to a folder") },
            text = {
                Text(
                    "Once a day, when the layout changed, a backup is also saved to ${folderName ?: "the folder"}. The newest ${BackupStore.KEEP} copies are kept there.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton("Stop") {
                        folderMenu = false
                        graph.backupStore.setFolder(null)
                        refresh++
                    }
                    TextButton("Change") { folderMenu = false; pickFolder.launch(null) }
                    TextButton("Copy now") { folderMenu = false; copyNow() }
                }
            },
        )
    }
    details?.let { InfoDialog("Details", it) { details = null } }
}

private fun share(context: Context, file: java.io.File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".backups", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share backup").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}
