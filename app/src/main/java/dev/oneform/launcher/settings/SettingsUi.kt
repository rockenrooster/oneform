package dev.oneform.launcher.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.Palette

// ---- theme (DESIGN 2.1, 2.4) ------------------------------------------------------------------------------------

val LocalPalette = staticCompositionLocalOf { Palette.harbor(false) }

private fun scheme(p: Palette): ColorScheme {
    fun c(v: Int) = Color(v)
    return if (p.dark) darkColorScheme(
        primary = c(p.accent), onPrimary = c(p.onAccent), primaryContainer = c(p.accentContainer),
        onPrimaryContainer = c(p.onAccentContainer), surface = c(p.surface), onSurface = c(p.onSurface),
        background = c(p.surface), onBackground = c(p.onSurface), surfaceContainer = c(p.surfaceContainer),
        surfaceContainerHigh = c(p.surfaceContainerHigh), onSurfaceVariant = c(p.onSurfaceVariant),
        outline = c(p.outline), outlineVariant = c(p.outlineVariant), error = c(p.danger), onError = c(p.onDanger),
    ) else lightColorScheme(
        primary = c(p.accent), onPrimary = c(p.onAccent), primaryContainer = c(p.accentContainer),
        onPrimaryContainer = c(p.onAccentContainer), surface = c(p.surface), onSurface = c(p.onSurface),
        background = c(p.surface), onBackground = c(p.onSurface), surfaceContainer = c(p.surfaceContainer),
        surfaceContainerHigh = c(p.surfaceContainerHigh), onSurfaceVariant = c(p.onSurfaceVariant),
        outline = c(p.outline), outlineVariant = c(p.outlineVariant), error = c(p.danger), onError = c(p.onDanger),
    )
}

private val ofType = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Normal),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun OfTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val palette = remember(dark) { Palette.resolve(context) }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme(palette), typography = ofType, content = content)
    }
}

val Colors @Composable get() = MaterialTheme.colorScheme

// ---- states (DESIGN 2.7) ----------------------------------------------------------------------------------------

/**
 * The one interaction-state treatment: [layer] at 12% pressed (immediate, fades out in 150 ms), 8% hovered, and a
 * 2 dp inner [ring] when focused. Pair it with a clickable that uses the same [source] and `indication = null`.
 */
@Composable
fun Modifier.ofState(
    source: MutableInteractionSource,
    shape: Shape,
    layer: Color = Colors.onSurface,
    ring: Color = Colors.primary,
    pressedAlpha: Float = 0.12f,
    base: Color = Color.Transparent,
): Modifier {
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val target = when {
        pressed -> pressedAlpha
        hovered -> pressedAlpha * 2f / 3f
        else -> 0f
    }
    val a by animateFloatAsState(target, if (pressed) snap() else tween(dev.oneform.launcher.ui.Motion.STATE_FADE_MS), label = "state")
    return this
        .immediatePress(source)
        .clip(shape)
        .background(base, shape)
        .background(layer.copy(alpha = a), shape)
        .then(if (focused) Modifier.border(2.dp, ring, shape) else Modifier)
}

/**
 * DESIGN 2.7: "Pressed appears with no delay". Compose's clickable inside a scrolling column waits the tap timeout
 * (about 100 ms) before it reports a press, so rows felt late (owner report, RC). This watches the pointer on the
 * initial pass without consuming it and puts a press into [source] at once; it is cancelled as soon as the finger
 * moves past the touch slop (a scroll), released when it lifts. The clickable's own press, when it comes, overlaps.
 */
fun Modifier.immediatePress(source: MutableInteractionSource): Modifier = this.pointerInput(source) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val press = PressInteraction.Press(down.position)
        source.tryEmit(press)
        var end: PressInteraction = PressInteraction.Cancel(press)
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    end = PressInteraction.Release(press)
                    break
                }
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
        } finally {
            source.tryEmit(end)
        }
    }
}

/** Clickable with OneForm's states. */
@Composable
fun Modifier.ofClickable(
    shape: Shape = RoundedCornerShape(12.dp),
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.ofState(source, shape).clickable(source, null, enabled = enabled, role = role, onClick = onClick)
}

// ---- glyphs ------------------------------------------------------------------------------------------------------

private class GlyphPainter(private val drawable: GlyphDrawable) : Painter() {
    override val intrinsicSize: Size get() = Size.Unspecified
    override fun DrawScope.onDraw() {
        drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { drawable.draw(it.nativeCanvas) }
    }
}

@Composable
fun Glyph(glyph: GlyphDrawable.Glyph, color: Color = Colors.onSurfaceVariant, size: Dp = 24.dp) {
    val painter = remember(glyph, color) { GlyphPainter(GlyphDrawable(glyph, 24, color.toArgb())) }
    Image(painter, contentDescription = null, modifier = Modifier.size(size))
}

// ---- rows (DESIGN 12) ----------------------------------------------------------------------------------------------

private val RowShape = RoundedCornerShape(12.dp)

/** Tablets and unfolded foldables: settings and onboarding read at most 720 dp wide, centred on the surface colour. */
@Composable
fun ReadableWidth(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize().background(Colors.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.widthIn(max = 720.dp).fillMaxHeight(),
        ) { content() }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = Colors.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun RowTexts(title: String, summary: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Colors.onSurface)
        if (!summary.isNullOrEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant)
    }
}

/** Padding inside rows, and the row's outer inset so the 12 dp state shape doesn't touch the screen edge. */
private val Outer = Modifier.padding(horizontal = 8.dp)
private fun Modifier.inner() = this.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp)

@Composable
fun SwitchRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    highlight: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        Outer.fillMaxWidth().highlight(highlight).alpha(if (enabled) 1f else 0.38f)
            .ofState(source, RowShape)
            .toggleable(checked, source, null, enabled, Role.Switch, onChange)
            .inner(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTexts(title, summary, Modifier.weight(1f).padding(end = 16.dp))
        Switch(
            checked = checked, onCheckedChange = null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Colors.primary, checkedThumbColor = Colors.onPrimary),
        )
    }
}

@Composable
fun ActionRow(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    highlight: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val base = Outer.fillMaxWidth().highlight(highlight).alpha(if (enabled) 1f else 0.38f)
    val clickable = if (onClick != null && enabled) base.ofClickable(RowShape, onClick = onClick) else base.semantics(mergeDescendants = true) {}
    Row(clickable.inner(), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(16.dp))
        }
        RowTexts(title, summary, Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** A row that a later phase fills: disabled, with the one-line note (PLAN 07 T2). */
@Composable
fun LaterRow(title: String, highlight: Boolean = false) =
    ActionRow(title, "Available in a later version", enabled = false, highlight = highlight)

@Composable
fun StepperRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    highlight: Boolean = false,
    onChange: (Int) -> Unit,
) {
    Row(Outer.fillMaxWidth().highlight(highlight).inner(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = "$value" }) {
            RowTexts(title, null)
        }
        StepButton(dev.oneform.launcher.ui.GlyphDrawable.Glyph.MINUS, "Decrease $title", value > min) { onChange(value - 1) }
        Text(
            "$value", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = Colors.onSurface, modifier = Modifier.widthIn(min = 32.dp).semantics { contentDescription = "" },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepButton(dev.oneform.launcher.ui.GlyphDrawable.Glyph.PLUS, "Increase $title", value < max) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(glyph: GlyphDrawable.Glyph, description: String, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.38f)
            .immediatePress(source).clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).ofState(source, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(glyph, Colors.onSurface, 20.dp)
        }
    }
}

/** A size slider with its value label; [steps] between the ends, applied while dragging (DESIGN 12). */
@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    label: (Float) -> String,
    highlight: Boolean = false,
    onChange: (Float) -> Unit,
) {
    val state = remember(steps, range) { SliderState(value, steps, range) }
    androidx.compose.runtime.LaunchedEffect(value) { if (label(state.value) != label(value)) state.value = value }
    Column(Outer.fillMaxWidth().highlight(highlight).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Colors.onSurface, modifier = Modifier.weight(1f))
            Text(label(state.value), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = Colors.onSurfaceVariant)
        }
        Slider(
            state, onValueChange = { v ->
                val changed = label(v) != label(state.value)
                state.value = v
                if (changed) onChange(v)
            },
            colors = SliderDefaults.colors(thumbColor = Colors.primary, activeTrackColor = Colors.primary),
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

/** Segmented chips for up to four choices (DESIGN 12). */
@Composable
fun ChoiceRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    highlight: Boolean = false,
    onSelect: (String) -> Unit,
) {
    Column(Outer.fillMaxWidth().highlight(highlight).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Colors.onSurface)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in options) {
                val on = value == selected
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .immediatePress(source).selectable(on, source, null, role = Role.RadioButton) { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        Modifier.fillMaxWidth().height(40.dp)
                            .ofState(source, shape, layer = Colors.primary, pressedAlpha = 0.16f,
                                base = if (on) Colors.primaryContainer else Color.Transparent)
                            .then(if (on) Modifier else Modifier.border(1.dp, Colors.outline, shape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label, style = MaterialTheme.typography.labelLarge,
                            color = if (on) Colors.onPrimaryContainer else Colors.onSurfaceVariant, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A state card (DESIGN 11): title, text and one filled button. */
@Composable
fun StateCard(title: String, text: String, button: String?, onClick: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)).background(Colors.surfaceContainerHigh).padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Colors.onSurface)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Colors.onSurfaceVariant)
        if (button != null) {
            Spacer(Modifier.height(12.dp))
            FilledButton(button, onClick = onClick)
        }
    }
}

@Composable
fun FilledButton(text: String, modifier: Modifier = Modifier, height: Dp = 48.dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.heightIn(min = height)
            .ofState(source, CircleShape, layer = Colors.onPrimary, ring = Colors.onSurface, pressedAlpha = 0.16f, base = Colors.primary)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Colors.onPrimary)
    }
}

@Composable
fun TextButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.heightIn(min = 48.dp)
            .ofState(source, CircleShape, layer = Colors.primary, pressedAlpha = 0.16f)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Colors.primary)
    }
}

/** The row the filter jumped to: scrolled into view, with an accent-container wash. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.highlight(on: Boolean): Modifier {
    if (!on) return this
    val requester = remember { BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(300)   // after the page's entrance
        requester.bringIntoView()
    }
    return this.bringIntoViewRequester(requester)
        .clip(RowShape).background(Colors.primaryContainer.copy(alpha = 0.6f))
}

@Suppress("unused")
@Composable
fun ColumnScope.Gap(h: Dp = 8.dp) = Spacer(Modifier.height(h))
