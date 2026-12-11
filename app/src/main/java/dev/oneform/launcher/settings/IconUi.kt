package dev.oneform.launcher.settings

import android.content.pm.LauncherApps
import android.os.Process
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.ComponentKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Four apps to preview a pack with: the dock's kinds of apps when present, else the first ones. */
private fun sampleApps(graph: AppGraph, context: android.content.Context): List<AppEntry> {
    val la = context.getSystemService(LauncherApps::class.java)
    val all = runCatching { la.getActivityList(null, Process.myUserHandle()) }.getOrDefault(emptyList())
    val preferred = listOf("dialer", "messag", "chrome", "camera", "calendar", "clock", "maps", "photos")
    val picked = preferred.mapNotNull { p -> all.firstOrNull { it.componentName.packageName.contains(p) } }.distinct().take(4)
    return (picked + all).distinct().take(4).map { AppEntry(ComponentKey(it.componentName, it.user), it.label.toString(), it) }
}

/** Settings > Icons and labels > Icon pack: system icons or a pack, each with a row of real icons through it. */
@Composable
fun IconPackChooser(graph: AppGraph, selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val packs by produceState(emptyList<dev.oneform.launcher.icons.IconPackManager.Pack>()) {
        value = withContext(Dispatchers.IO) { graph.iconLoader.packs.installed() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Icon pack") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PackRow(graph, context, null, "System icons", selected.isEmpty()) { onPick("") }
                for (p in packs) PackRow(graph, context, p.packageName, p.label, selected == p.packageName) { onPick(p.packageName) }
                if (packs.isEmpty()) {
                    Text(
                        "No icon packs installed. Packs from the Play Store or F-Droid appear here.",
                        style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton("Close", onClick = onDismiss) },
    )
}

@Composable
private fun PackRow(graph: AppGraph, context: android.content.Context, pkg: String?, label: String, selected: Boolean, onClick: () -> Unit) {
    val icons by produceState(emptyList<ImageBitmap>(), pkg) {
        value = withContext(Dispatchers.IO) {
            val style = graph.iconLoader.style.copy(pack = pkg, packVersion = 0, themed = false)
            sampleApps(graph, context).mapNotNull { e ->
                runCatching { graph.iconLoader.renderer.render(e, 120, style, null).asImageBitmap() }.getOrNull()
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .ofClickable(RoundedCornerShape(12.dp), role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = if (selected) Colors.primary else Colors.onSurface, modifier = Modifier.weight(1f))
            if (selected) Glyph(dev.oneform.launcher.ui.GlyphDrawable.Glyph.CHECK, Colors.primary, 20.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
            for (b in icons) Image(b, contentDescription = null, modifier = Modifier.size(36.dp))
        }
    }
}

fun shapeLabel(shape: String) = when (shape) {
    "circle" -> "circle"
    "squircle" -> "squircle"
    "rounded" -> "rounded square"
    else -> "system shape"
}
