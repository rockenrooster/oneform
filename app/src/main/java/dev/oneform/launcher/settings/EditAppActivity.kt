package dev.oneform.launcher.settings

import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.icons.IconPackManager
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.ComponentKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Popup > Edit for an app (PLAN 09 T3): a sheet over home with the label, "Choose icon" (the packs' drawables, then
 * "From image" through the photo picker), Reset. Stored as `overrides` (label, icon), which backups carry.
 */
class EditAppActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as OneFormApp).graph
        val cn = intent.getStringExtra("component")?.let { ComponentName.unflattenFromString(it) }
        val user = graph.userSerials.user(intent.getLongExtra("user", -1))
        val info = if (cn != null && user != null) {
            runCatching { getSystemService(LauncherApps::class.java).resolveActivity(Intent().setComponent(cn), user) }.getOrNull()
        } else null
        if (cn == null || user == null || info == null) {
            finish()
            return
        }
        val entry = AppEntry(ComponentKey(cn, user), intent.getStringExtra("label") ?: info.label.toString(), info)
        setContent { OfTheme { EditSheet(graph, entry, info.label.toString()) { finish() } } }
    }
}

@Composable
private fun EditSheet(graph: AppGraph, entry: AppEntry, systemLabel: String, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loader = graph.iconLoader
    val label = rememberTextFieldState(entry.label)
    // The choice: null keeps the current override, "" means the default icon, else a spec.
    var choice by remember { mutableStateOf<String?>(null) }
    val current = loader.overrides[entry.key]
    val spec = choice ?: current
    val packs = remember { loader.packs.installed() }
    var pack by remember { mutableStateOf(loader.style.pack ?: packs.firstOrNull()?.packageName) }

    val preview by produceState<ImageBitmap?>(null, spec) {
        value = withContext(Dispatchers.IO) {
            runCatching { loader.renderer.render(entry, 192, loader.style, spec?.ifEmpty { null }).asImageBitmap() }.getOrNull()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    val bmp = ImageDecoder.decodeBitmap(src) { d, info, _ ->
                        val s = info.size
                        val scale = 256f / maxOf(s.width, s.height).coerceAtLeast(1)
                        if (scale < 1f) d.setTargetSize((s.width * scale).toInt().coerceAtLeast(1), (s.height * scale).toInt().coerceAtLeast(1))
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    val dir = loader.renderer.overrideDir.apply { mkdirs() }
                    val n = UUID.randomUUID().toString().take(12) + ".png"
                    File(dir, n).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    n
                }.getOrNull()
            }
            if (name != null) choice = "file:$name"
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = close),
    ) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Colors.surfaceContainer)
                .clickable(remember { MutableInteractionSource() }, null) {}   // taps inside don't close
                .navigationBarsPadding().imePadding().padding(16.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(32.dp, 4.dp).clip(CircleShape).background(Colors.outline))
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    preview?.let { Image(it, contentDescription = null, modifier = Modifier.size(56.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Colors.surfaceContainerHigh)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        label, lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = Colors.onSurface),
                        cursorBrush = SolidColor(Colors.primary),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Label" },
                    )
                }
            }
            SectionHeader("Icon")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(packs) { p -> Chip(p.label, pack == p.packageName) { pack = p.packageName } }
                item { Chip("From image", false) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
                item { Chip("Default", spec.isNullOrEmpty()) { choice = "" } }
            }
            Spacer(Modifier.height(8.dp))
            val p = pack
            if (p == null) {
                Text(
                    "No icon pack installed. Choose an image, or keep the app's own icon.",
                    style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant, modifier = Modifier.padding(8.dp),
                )
            } else {
                PackGrid(loader.packs, p, selected = spec) { name -> choice = "pack:$p:$name" }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton("Reset") {
                    graph.model.setLabel(AppItem(-1, 0, 0, 0, 0, key = entry.key, title = systemLabel), "")
                    graph.model.setIconOverride(entry.key, null)
                    close()
                }
                Spacer(Modifier.weight(1f))
                TextButton("Cancel", onClick = close)
                Spacer(Modifier.width(8.dp))
                FilledButton("Save") {
                    val text = label.text.toString().trim()
                    graph.model.setLabel(AppItem(-1, 0, 0, 0, 0, key = entry.key, title = entry.label), if (text == systemLabel) "" else text)
                    choice?.let { graph.model.setIconOverride(entry.key, it.ifEmpty { null }) }
                    close()
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.heightIn(min = 48.dp).immediatePress(source).clickable(source, null, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(36.dp)
                .ofState(source, shape, layer = Colors.primary, pressedAlpha = 0.16f, base = if (selected) Colors.primaryContainer else Color.Transparent)
                .then(if (selected) Modifier else Modifier.border(1.dp, Colors.outline, shape))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Colors.onPrimaryContainer else Colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A pack's drawables, loaded per cell as they scroll in. */
@Composable
private fun PackGrid(packs: IconPackManager, pkg: String, selected: String?, onPick: (String) -> Unit) {
    val names by produceState(emptyList<String>(), pkg) { value = withContext(Dispatchers.IO) { packs.allDrawables(pkg) } }
    val dpi = LocalContext.current.resources.displayMetrics.densityDpi
    LazyVerticalGrid(GridCells.Adaptive(64.dp), Modifier.fillMaxWidth().height(264.dp)) {
        items(names, key = { it }) { name ->
            val bmp by produceState<ImageBitmap?>(null, pkg, name) {
                value = withContext(Dispatchers.IO) {
                    runCatching { packs.drawable(pkg, name, dpi)?.toBitmap(144, 144)?.asImageBitmap() }.getOrNull()
                }
            }
            val on = selected == "pack:$pkg:$name"
            Box(
                Modifier.aspectRatio(1f).padding(4.dp).clip(RoundedCornerShape(12.dp))
                    .then(if (on) Modifier.background(Colors.primaryContainer) else Modifier)
                    .ofClickable(RoundedCornerShape(12.dp), role = Role.RadioButton) { onPick(name) }
                    .semantics { contentDescription = name.replace('_', ' ') },
                contentAlignment = Alignment.Center,
            ) {
                bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(44.dp)) }
            }
        }
    }
}
