package dev.oneform.launcher.settings

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.boot.DefaultHomeMonitor
import dev.oneform.launcher.data.Prefs
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.settings.SettingsIndex.Page
import dev.oneform.launcher.ui.GlyphDrawable.Glyph
import dev.oneform.launcher.ui.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Settings (DESIGN 12, mockup F09, F10): one root list with live summaries and a filter, ten pages one level deep,
 * a tiny back stack of its own with predictive back. Every control writes at once through the model, which re-binds
 * the home screen in the same process; there is no Save button.
 */
class SettingsActivity : ComponentActivity() {
    private val graph get() = (application as OneFormApp).graph
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app-list entry opens onboarding while OneForm is not the home app (PLAN 07 T3).
        if (savedInstanceState == null && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !DefaultHomeMonitor.isHome(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()
        graph.model.ensureLoaded()
        setContent { OfTheme { ReadableWidth { SettingsScreen(graph, resumeTick.intValue) } } }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}

fun goHome(context: Context) = context.startActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

fun homeRoleIntent(context: Context): Intent =
    context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)

@Composable
private fun SettingsScreen(graph: AppGraph, resumeTick: Int) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(graph.model.currentSettings) }
    DisposableEffect(Unit) {
        val l: (Settings) -> Unit = { s = it }
        graph.model.settingsListeners += l
        onDispose { graph.model.settingsListeners -= l }
    }
    var localTick by remember { mutableIntStateOf(0) }
    val tick = resumeTick + localTick
    val isHome = remember(tick) { DefaultHomeMonitor.isHome(context) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { localTick++ }

    val set: (String, Any) -> Unit = { key, value ->
        Prefs.applyValue(s, key, value.toString())?.let { s = it }   // the UI moves at once; the model follows
        graph.model.setValue(key, value.toString())
    }

    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var highlight by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val holder = rememberSaveableStateHolder()
    val messages = remember { Messages() }
    val lastBackup by produceState<Long?>(null, tick) { value = withContext(Dispatchers.IO) { lastBackupTime(context, graph) } }
    // The updater asks at most once a minute while Settings is open, and only after the saved preference is known.
    LaunchedEffect(tick, s.checkUpdates, graph.model.settingsLoaded) {
        if (graph.model.settingsLoaded && s.checkUpdates) graph.updater.check()
    }

    PredictiveBackHandler(enabled = page != null) { progress ->
        try {
            progress.collect { backProgress = it.progress }
            page = null
            highlight = null
        } catch (e: CancellationException) {
            throw e
        } finally {
            backProgress = 0f
        }
    }
    BackHandler(enabled = page == null && filter.isNotEmpty()) { filter = "" }

    Box(Modifier.fillMaxSize()) {
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = targetState != null
            (slideInHorizontally(tween(Motion.SETTINGS_NAV_MS)) { w -> if (forward) w / 5 else -w / 5 } + fadeIn(tween(Motion.SETTINGS_NAV_MS))) togetherWith
                (slideOutHorizontally(tween(Motion.SETTINGS_NAV_MS)) { w -> if (forward) -w / 5 else w / 5 } + fadeOut(tween(Motion.SETTINGS_EXIT_FADE_MS)))
        },
        label = "settings-nav",
    ) { current ->
        holder.SaveableStateProvider(current ?: "root") {
            if (current == null) {
                Root(graph, s, isHome, lastBackup?.let { whenText(context, it) }, filter, { filter = it }, onOpen = { p, row -> page = p.name; highlight = row }) {
                    roleLauncher.launch(homeRoleIntent(context))
                }
            } else {
                val p = Page.valueOf(current)
                Box(
                    Modifier.graphicsLayer {
                        // Predictive back scrubs the page towards the root (DESIGN 4: platform shared axis).
                        translationX = backProgress * 48.dp.toPx()
                        alpha = 1f - backProgress * 0.3f
                    },
                ) {
                    PageContent(p, s, set, graph, messages, isHome, tick, highlight, onBack = { page = null; highlight = null }) {
                        roleLauncher.launch(homeRoleIntent(context))
                    }
                }
            }
        }
    }
    SnackbarOverlay(messages)
    }
}

// ---- root (F09) ----------------------------------------------------------------------------------------------------

private val Page.glyph: Glyph
    get() = when (this) {
        Page.HOME -> Glyph.HOME
        Page.DOCK -> Glyph.DOCK
        Page.DRAWER -> Glyph.APPS
        Page.ICONS -> Glyph.SHAPES
        Page.FOLDERS -> Glyph.FOLDER
        Page.SEARCH -> Glyph.SEARCH
        Page.GESTURES -> Glyph.GESTURE
        Page.BADGES -> Glyph.BELL
        Page.BACKUP -> Glyph.ARCHIVE
        Page.SYSTEM -> Glyph.SETTINGS
    }

private fun sortLabel(v: String) = when (v) {
    "used" -> "most used"
    "recent" -> "recently installed"
    else -> "A to Z"
}

/** Root summaries (DESIGN 12): the current state, so most questions need no tap. */
fun summary(p: Page, s: Settings, isHome: Boolean, lastBackup: String? = null, badgeAccess: Boolean = true): String = when (p) {
    Page.HOME -> "${s.cols} x ${s.rows}, subgrid ${if (s.subgrid) "on" else "off"}"
    Page.DOCK -> "${s.dockCount} icons" + if (s.showSearchPill) ", search pill" else ""
    Page.DRAWER -> (if (s.drawerColumns == 0) "Automatic columns" else "${s.drawerColumns} columns") + ", " + sortLabel(s.drawerSort)
    Page.ICONS -> "${(s.iconScale * 100).roundToInt()}%, ${shapeLabel(s.iconShape)}, " +
        when {
            s.iconPack.isNotEmpty() -> "icon pack"
            s.themedIcons -> "themed icons"
            else -> "system icons"
        }
    Page.FOLDERS -> (if (s.folderPreview == "stack") "Stack" else "2 x 2 preview") + ", ${s.folderColumns} columns"
    Page.SEARCH -> listOfNotNull("Apps", "shortcuts".takeIf { s.searchShortcuts }, "web".takeIf { s.searchHandoff }).joinToString(", ")
    Page.GESTURES -> gestureSummary(s)
    Page.BADGES -> badgeSummary(s, badgeAccess)
    Page.BACKUP -> lastBackup?.let { "Last backup $it" } ?: "No backups yet"
    Page.SYSTEM -> if (isHome) "Home app: OneForm" else "OneForm isn't the home app"
}

@Composable
private fun Root(
    graph: AppGraph,
    s: Settings,
    isHome: Boolean,
    lastBackup: String?,
    filter: String,
    onFilter: (String) -> Unit,
    onOpen: (Page, String?) -> Unit,
    onSetHome: () -> Unit,
) {
    val badgeAccess = remember(isHome, lastBackup) { BadgeAccess.granted(graph.app) }
    Column(Modifier.fillMaxSize().background(Colors.surface).statusBarsPadding()) {
        Text(
            "Settings", style = MaterialTheme.typography.headlineSmall, color = Colors.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 12.dp).semantics { heading() },
        )
        FilterField(filter, onFilter)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            if (filter.isBlank()) {
                UpdateCard(graph)
                if (!isHome) {
                    StateCard("OneForm isn't your home app", "Set it as the home app to use it, also after a restart.", "Set as home app", onSetHome)
                }
                for (p in Page.values()) {
                    ActionRow(
                        p.title, summary(p, s, isHome, lastBackup, badgeAccess),
                        leading = { Glyph(p.glyph) },
                        trailing = { Glyph(Glyph.CHEVRON, size = 20.dp) },
                    ) { onOpen(p, null) }
                }
            } else {
                val hits = SettingsIndex.filter(filter)
                if (hits.isEmpty()) {
                    Text(
                        "No settings match “${filter.trim()}”", style = MaterialTheme.typography.bodyMedium,
                        color = Colors.onSurfaceVariant, modifier = Modifier.padding(24.dp),
                    )
                }
                for (e in hits) {
                    ActionRow(e.title, e.page.title, leading = { Glyph(e.page.glyph) }, trailing = { Glyph(Glyph.CHEVRON, size = 20.dp) }) {
                        onOpen(e.page, e.title)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterField(value: String, onChange: (String) -> Unit) {
    val state = rememberTextFieldState(value)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { onChange(it) } }
    LaunchedEffect(value) { if (value.isEmpty() && state.text.isNotEmpty()) state.clearText() }
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 56.dp).clip(CircleShape)
            .background(Colors.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(Glyph.SEARCH)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search settings", style = MaterialTheme.typography.titleMedium, color = Colors.onSurfaceVariant)
            BasicTextField(
                state, lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = Colors.onSurface, fontWeight = null),
                cursorBrush = SolidColor(Colors.primary),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search settings" },
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(48.dp).ofClickable(CircleShape) { state.clearText() }.semantics { contentDescription = "Clear" }, contentAlignment = Alignment.Center) {
                Glyph(Glyph.CLOSE, size = 20.dp)
            }
        }
    }
}

// ---- pages (F10) ------------------------------------------------------------------------------------------------------

@Composable
private fun PageScaffold(
    title: String,
    graph: AppGraph,
    preview: HomePreview.Mode?,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Colors.surface).statusBarsPadding().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).ofClickable(CircleShape, onClick = onBack).semantics { contentDescription = "Back" }, contentAlignment = Alignment.Center) {
                Glyph(Glyph.BACK, Colors.onSurface)
            }
            Text(
                title, style = MaterialTheme.typography.headlineSmall, color = Colors.onSurface,
                modifier = Modifier.padding(start = 8.dp).semantics { heading() },
            )
        }
        if (preview != null) {
            val h = when (preview) {
                HomePreview.Mode.PAGE -> 280.dp
                HomePreview.Mode.DOCK -> 112.dp
                HomePreview.Mode.ICONS, HomePreview.Mode.FOLDER -> 128.dp
            }
            // The only card on the page, pinned while the list scrolls (DESIGN 12). Its pixels are cleared so the
            // real wallpaper (the window shows it) is behind the real home content.
            Box(Modifier.fillMaxWidth().background(Colors.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(h)
                        .drawBehind { drawRoundRect(Color.Black, cornerRadius = CornerRadius(20.dp.toPx()), blendMode = BlendMode.Clear) }
                        .semantics { contentDescription = "Live preview of the home screen" },
                ) {
                    AndroidView(
                        factory = { HomePreview(it, graph, preview) },
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                    )
                    if (preview == HomePreview.Mode.PAGE) Text(
                        "Live preview", style = MaterialTheme.typography.labelSmall, color = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.38f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().background(Colors.surface).verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(bottom = 16.dp),
            content = content,
        )
    }
}

@Composable
private fun LaterRows(page: Page, hl: String?) {
    for (e in SettingsIndex.later(page)) LaterRow(e.title, highlight = hl == e.title)
}

@Composable
private fun PageContent(
    page: Page,
    s: Settings,
    set: (String, Any) -> Unit,
    graph: AppGraph,
    messages: Messages,
    isHome: Boolean,
    tick: Int,
    hl: String?,
    onBack: () -> Unit,
    onSetHome: () -> Unit,
) {
    val preview = when (page) {
        Page.HOME -> HomePreview.Mode.PAGE
        Page.DOCK -> HomePreview.Mode.DOCK
        Page.ICONS -> HomePreview.Mode.ICONS
        Page.FOLDERS -> HomePreview.Mode.FOLDER
        else -> null
    }
    PageScaffold(page.title, graph, preview, onBack) {
        when (page) {
            Page.HOME -> {
                SectionHeader("Grid")
                StepperRow("Columns", s.cols, Settings.MIN_GRID, Settings.MAX_GRID, hl == "Columns") { set("cols", it) }
                StepperRow("Rows", s.rows, Settings.MIN_GRID, Settings.MAX_GRID, hl == "Rows") { set("rows", it) }
                SwitchRow("Subgrid positioning", "Place items at half-cell steps", s.subgrid, highlight = hl == "Subgrid positioning") { set("subgrid", it) }
                SectionHeader("Pages")
                SwitchRow("Page indicator", checked = s.pageIndicator, highlight = hl == "Page indicator") { set("pageIndicator", it) }
                SwitchRow("Wallpaper scrolling", "The wallpaper moves with the pages", s.wallpaperScroll, highlight = hl == "Wallpaper scrolling") { set("wallpaperScroll", it) }
                SectionHeader("Layout")
                SwitchRow("Add new apps to home", "Apps you install from a store get an icon on the home screen", s.addNewApps, highlight = hl == "Add new apps to home") { set("addNewApps", it) }
                SwitchRow("Lock layout", "Nothing moves, is removed or added until you unlock it", s.lockLayout, highlight = hl == "Lock layout") { set("lockLayout", it) }
                SectionHeader("Spacing")
                ChoiceRow(
                    "Side margins", listOf("none" to "None", "small" to "Small", "normal" to "Normal", "large" to "Large"),
                    s.sideMargin, hl == "Side margins",
                ) { set("sideMargin", it) }
                ChoiceRow(
                    "Top and bottom margins", listOf("none" to "None", "small" to "Small", "medium" to "Medium", "large" to "Large"),
                    s.verticalMargin, hl == "Top and bottom margins",
                ) { set("verticalMargin", it) }
                LaterRows(page, hl)
            }
            Page.DOCK -> {
                StepperRow("Dock icons", s.dockCount, 0, 7, hl == "Dock icons") { set("dockCount", it) }
                SwitchRow("Dock labels", checked = s.dockLabels, highlight = hl == "Dock labels") { set("dockLabels", it) }
                SwitchRow("Search pill", "Opens search with the keyboard", s.showSearchPill, highlight = hl == "Search pill") { set("showSearchPill", it) }
                ChoiceRow("Dock background", listOf("none" to "None", "pill" to "Pill"), s.dockBackground, hl == "Dock background") { set("dockBackground", it) }
                LaterRows(page, hl)
            }
            Page.DRAWER -> {
                ChoiceRow(
                    "Columns", listOf("0" to "Auto", "4" to "4", "5" to "5", "6" to "6"), s.drawerColumns.toString(), hl == "Columns",
                ) { set("drawerColumns", it) }
                ChoiceRow(
                    "Sort apps", listOf("az" to "A to Z", "used" to "Most used", "recent" to "Recent"), s.drawerSort, hl == "Sort apps",
                ) { set("drawerSort", it) }
                SwitchRow("Frequent apps row", "Your most used apps above the list", s.frequentRow, highlight = hl == "Frequent apps row") { set("frequentRow", it) }
                SwitchRow("Open keyboard with the drawer", checked = s.drawerKeyboard, highlight = hl == "Open keyboard with the drawer") { set("drawerKeyboard", it) }
                val themeOpacity = if (LocalPalette.current.dark) 0.88f else 0.92f
                SliderRow(
                    "Drawer background", if (s.drawerOpacity < 0f) themeOpacity else s.drawerOpacity, 0.5f..1f, 9,
                    { "${(it * 100).roundToInt()}%" }, hl == "Drawer background",
                ) { set("drawerOpacity", (it * 20).roundToInt() / 20f) }
                SectionHeader("Hidden apps")
                ActionRow("Hidden apps", "Hide an app from its menu in the drawer; see them under the drawer's menu", highlight = hl == "Hidden apps")
                SwitchRow("Lock hidden apps", "Ask for your screen lock before showing them", s.lockHidden, highlight = hl == "Lock hidden apps") { set("lockHidden", it) }
                LaterRows(page, hl)
            }
            Page.ICONS -> {
                val pct: (Float) -> String = { "${(it * 100).roundToInt()}%" }
                SectionHeader("Icons")
                ChoiceRow(
                    "Icon shape", listOf("system" to "System", "circle" to "Circle", "squircle" to "Squircle", "rounded" to "Rounded"),
                    s.iconShape, hl == "Icon shape",
                ) { set("iconShape", it) }
                var choosePack by remember { mutableStateOf(false) }
                val packLabel = remember(s.iconPack) {
                    s.iconPack.takeIf { it.isNotEmpty() }?.let { p -> runCatching { graph.app.packageManager.getApplicationLabel(graph.app.packageManager.getApplicationInfo(p, 0)).toString() }.getOrNull() }
                }
                ActionRow("Icon pack", packLabel ?: "System icons", highlight = hl == "Icon pack") { choosePack = true }
                if (choosePack) IconPackChooser(graph, s.iconPack, onPick = { set("iconPack", it); choosePack = false }) { choosePack = false }
                SwitchRow(
                    "Themed icons", "Icons in your wallpaper's colours, where apps support it", s.themedIcons,
                    highlight = hl == "Themed icons",
                ) { set("themedIcons", it) }
                SliderRow("Icon size on home", s.iconScale, 0.6f..1.3f, 13, pct, hl == "Icon size on home") { set("iconScale", (it * 20).roundToInt() / 20f) }
                SliderRow("Icon size in the drawer", s.drawerIconScale, 0.6f..1.3f, 13, pct, hl == "Icon size in the drawer") { set("drawerIconScale", (it * 20).roundToInt() / 20f) }
                SwitchRow("Show labels", checked = s.showLabels, highlight = hl == "Show labels") { set("showLabels", it) }
                SliderRow("Label size", s.labelSizeSp, 10f..15f, 4, { "${it.roundToInt()} sp" }, hl == "Label size") { set("labelSizeSp", it.roundToInt().toFloat()) }
                ChoiceRow("Label lines", listOf("1" to "One line", "2" to "Up to two"), s.labelLines.toString(), hl == "Label lines") { set("labelLines", it) }
                ChoiceRow("Label colour", listOf("auto" to "Auto", "light" to "Light", "dark" to "Dark"), s.labelColor, hl == "Label colour") { set("labelColor", it) }
                ChoiceRow("Label backing", listOf("shadow" to "Shadow", "pill" to "Pill", "none" to "None"), s.labelBacking, hl == "Label backing") { set("labelBacking", it) }
                LaterRows(page, hl)
            }
            Page.SEARCH -> {
                SwitchRow("App shortcuts in results", "Up to four, from the apps' own menus", s.searchShortcuts, highlight = hl == "App shortcuts in results") { set("searchShortcuts", it) }
                SwitchRow("Web and Play Store rows", "Hand the search text to another app", s.searchHandoff, highlight = hl == "Web and Play Store rows") { set("searchHandoff", it) }
                SwitchRow("Include hidden apps", "Hidden apps still appear in search results", s.includeHidden, highlight = hl == "Include hidden apps") { set("includeHidden", it) }
                SwitchRow("Android settings", "Pages like Wi-Fi, Bluetooth and Battery", s.searchSettings, highlight = hl == "Android settings") { set("searchSettings", it) }
                SwitchRow("Calculator", "Type a sum like 12*7 to see the answer", s.searchCalculator, highlight = hl == "Calculator") { set("searchCalculator", it) }
                ContactsSearchRow(s, set, hl == "Contacts")
                LaterRows(page, hl)
            }
            Page.FOLDERS -> {
                ChoiceRow("Preview style", listOf("grid" to "2 x 2 grid", "stack" to "Stack"), s.folderPreview, hl == "Preview style") { set("folderPreview", it) }
                StepperRow("Folder columns", s.folderColumns, 3, 5, hl == "Folder columns") { set("folderColumns", it) }
                ChoiceRow("Folder background", listOf("plate" to "Plate", "none" to "None"), s.folderBackground, hl == "Folder background") { set("folderBackground", it) }
                LaterRows(page, hl)
            }
            Page.SYSTEM -> SystemPage(s, set, graph, isHome, tick, hl, onSetHome)
            Page.BACKUP -> BackupPage(graph, messages, tick, hl)
            Page.GESTURES -> GesturesPage(graph, s, set, hl)
            Page.BADGES -> BadgesPage(graph, s, set, tick, hl)
            else -> LaterRows(page, hl)
        }
    }
}

// ---- System and diagnostics (PLAN M5) -------------------------------------------------------------------------------

@Composable
private fun SystemPage(
    s: Settings,
    set: (String, Any) -> Unit,
    graph: AppGraph,
    isHome: Boolean,
    tick: Int,
    hl: String?,
    onSetHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var watchdog by remember { mutableStateOf<Boolean?>(null) }
    val dp by produceState<Pair<Boolean, Long>?>(null, tick) {
        value = withContext(Dispatchers.IO) { graph.dpPrefs.watchdog to graph.dpPrefs.lastColdStartMs }
    }
    val log by produceState(emptyList<String>(), tick) { value = withContext(Dispatchers.IO) { graph.bootLog.read() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var licences by remember { mutableStateOf(false) }

    if (isHome) {
        StateCard("OneForm is your home app", "Change it in Android's default apps.", "Default apps") {
            context.startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
        }
    } else {
        StateCard("OneForm isn't your home app", "Set it as the home app to use it, also after a restart.", "Set as home app", onSetHome)
    }
    val wd = watchdog ?: dp?.first ?: false
    SwitchRow(
        "Tell me if my home app changes", "A notification with a one-tap fix", wd,
        enabled = dp != null, highlight = hl == "Tell me if my home app changes",
    ) { on ->
        watchdog = on
        scope.launch(Dispatchers.IO) { graph.dpPrefs.watchdog = on }
        if (on && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    SwitchRow("Haptics", checked = s.haptics, highlight = hl == "Haptics") { set("haptics", it) }
    SwitchRow("Reduce motion", "Cross-fades instead of movement", s.reduceMotion, highlight = hl == "Reduce motion") { set("reduceMotion", it) }

    SectionHeader("Diagnostics")
    val diag = remember(tick) { diagnostics(context, graph) }
    for ((k, v) in diag) ActionRow(k, v, highlight = hl == "Diagnostics" && k == diag.first().first)
    val cold = dp?.second ?: -1L
    ActionRow("Last cold start", if (cold > 0) "$cold ms, process start to the first home frame" else "Not measured yet")
    val stats = graph.lastFrameStats
    ActionRow(
        "Measure the home screen for 10 s",
        stats?.let { (n, janky, p95) -> "$n frames, ${"%.1f".format(janky)}% slow, 95% within ${p95.roundToInt()} ms" }
            ?: "Then use home as usual and come back here",
        enabled = graph.home?.get() != null,
    ) {
        graph.home?.get()?.measureFrames(10_000)
        goHome(context)
    }
    ActionRow(
        "Boot log", "${log.size} lines. Share it with a bug report.",
        trailing = { TextButton("Share") { shareLog(context, log) } },
    )
    if (log.isNotEmpty()) {
        Text(
            log.takeLast(6).joinToString("\n"), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = Colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp).fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(Colors.surfaceContainer).padding(12.dp),
        )
    }

    UpdatesSection(graph, s, set, hl)

    SectionHeader("About")
    val version = remember {
        val name = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        val build = dev.oneform.launcher.BuildConfig.BUILD_NUMBER
        if (build > 0) "$name, build $build (${dev.oneform.launcher.BuildConfig.COMMIT})" else name
    }
    ActionRow("Version", version, highlight = hl == "Version")
    ActionRow("Licences", "Open-source components", highlight = hl == "Licences") { licences = true }
    if (licences) {
        AlertDialog(
            onDismissRequest = { licences = false },
            confirmButton = { TextButton("Close") { licences = false } },
            title = { Text("Licences") },
            text = {
                Text(
                    "OneForm uses AndroidX (Core, Activity, RecyclerView, DynamicAnimation, Compose, Material 3, " +
                        "ProfileInstaller), Kotlin and kotlinx.coroutines, all under the Apache License 2.0.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
        )
    }
}

private fun diagnostics(context: Context, graph: AppGraph): List<Pair<String, String>> {
    val pm = context.packageManager
    val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val resolved = runCatching {
        pm.resolveActivity(homeIntent, PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE)?.activityInfo
    }.getOrNull()
    val nav = runCatching {
        // The app's Resources include the runtime overlay that sets the navigation mode; Resources.getSystem() doesn't.
        val res = context.resources
        @Suppress("DiscouragedApi")
        val id = res.getIdentifier("config_navBarInteractionMode", "integer", "android")
        when (if (id != 0) res.getInteger(id) else -1) {
            0 -> "Three buttons"
            1 -> "Two buttons"
            2 -> "Gestures"
            else -> "Unknown"
        }
    }.getOrDefault("Unknown")
    return listOf(
        "Home app role" to if (DefaultHomeMonitor.isHome(context)) "Held by OneForm" else "Held by another app",
        "Home activity Android resolves" to (resolved?.let {
            "${it.packageName}/${it.name.substringAfterLast('.')}, ${if (it.directBootAware) "starts before unlock" else "starts after unlock"}"
        } ?: "None"),
        "This process started" to if (graph.unlockGate.startedLocked) "Before the unlock" else "After the unlock",
        "Device" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.DISPLAY}",
        "Navigation" to nav,
    )
}

private fun shareLog(context: Context, lines: List<String>) {
    val text = buildString {
        append("OneForm boot log\n")
        append("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.DISPLAY}\n\n")
        lines.forEach { append(it).append('\n') }
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        .putExtra(Intent.EXTRA_SUBJECT, "OneForm boot log")
    context.startActivity(Intent.createChooser(send, "Share boot log"))
}
