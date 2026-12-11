package dev.oneform.launcher.backup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.core.backup.Backup
import dev.oneform.launcher.core.backup.ImportPlan
import dev.oneform.launcher.settings.ImportConfirmDialog
import dev.oneform.launcher.settings.InfoDialog
import dev.oneform.launcher.settings.OfTheme
import dev.oneform.launcher.settings.goHome
import dev.oneform.launcher.settings.importBackup
import dev.oneform.launcher.settings.readBackup
import kotlinx.coroutines.launch

/**
 * A `.oneform` file opened from elsewhere (PLAN 08 T4): read, confirm, import, report. Over a dimmed wallpaper;
 * "Done" goes home.
 */
class ImportActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as OneFormApp).graph
        graph.model.ensureLoaded()
        val uri = intent.data
        setContent {
            OfTheme {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))) {
                    ImportFlow(graph, uri) { finish() }
                }
            }
        }
    }
}

@Composable
private fun ImportFlow(graph: dev.oneform.launcher.AppGraph, uri: android.net.Uri?, finish: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var backup by remember { mutableStateOf<Backup?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<ImportPlan, Long>?>(null) }
    LaunchedEffect(uri) {
        if (uri == null) error = "This file isn't a OneForm backup."
        else readBackup(context, graph, uri).fold({ backup = it }, { error = BackupStore.message(it) })
    }
    error?.let { InfoDialog("Can't import", it, finish) }
    val b = backup
    if (b != null && result == null) {
        ImportConfirmDialog(b, onImport = {
            backup = null
            scope.launch {
                runCatching { graph.importBackup(b) }.fold({ result = it }, { error = "Import failed. Nothing was changed." })
            }
        }, onCancel = finish)
    }
    result?.let { (plan, token) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { goHome(context); finish() },
            title = { androidx.compose.material3.Text(plan.summary()) },
            text = { plan.details().takeIf { it.isNotEmpty() }?.let { androidx.compose.material3.Text(it) } },
            confirmButton = {
                dev.oneform.launcher.settings.TextButton("Done") { goHome(context); finish() }
            },
            dismissButton = {
                dev.oneform.launcher.settings.TextButton("Undo") {
                    graph.model.undoImport(token)
                    finish()
                }
            },
        )
    }
}
