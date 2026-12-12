package dev.oneform.launcher.widgets

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.oneform.launcher.R
import dev.oneform.launcher.core.grid.WidgetSpans
import dev.oneform.launcher.home.DragLayer
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/**
 * The widget picker (DESIGN 7, 3 "Sheets"): a bottom sheet over a black 32% scrim that stops 24 below the status bar.
 * Apps with widgets (icon, name, count); a row expands to previews (the provider's preview image, else its icon) with
 * name and size chip ("4 x 2"). Tap adds to the current page; long-press drags it out (the sheet closes).
 */
class WidgetPicker(
    context: Context,
    private val dragLayer: DragLayer,
    private val background: Handler,
    private val host: Host,
) : FrameLayout(context) {
    interface Host {
        fun providers(): List<AppWidgetProviderInfo>
        fun spans(info: AppWidgetProviderInfo): WidgetSpans.Spans?
        fun add(info: AppWidgetProviderInfo)
        fun drag(info: AppWidgetProviderInfo, card: View, bounds: RectF, preview: Drawable?)
        fun onClosed()
    }

    private val main = Handler(Looper.getMainLooper())
    private val scrim = View(context)
    private val sheet = LinearLayout(context)
    private val list = LinearLayout(context)
    private var palette = Palette.harbor(false)
    private var insets = SystemInsets.NONE
    val isOpen: Boolean get() = visibility == View.VISIBLE

    private fun dpi(v: Float) = context.dp(v).roundToInt()

    init {
        visibility = View.GONE
    }

    private var built = false

    private fun ensureBuilt() {
        if (built) return
        built = true
        scrim.setBackgroundColor(Palette.withAlpha(Color.BLACK, 0.32f))
        scrim.setOnClickListener { close() }
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        sheet.orientation = LinearLayout.VERTICAL
        sheet.isClickable = true
        val handle = View(context).apply {
            background = GradientDrawable().apply { cornerRadius = context.dp(2f); setColor(Color.GRAY) }
        }
        sheet.addView(handle, LinearLayout.LayoutParams(dpi(32f), dpi(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dpi(10f); bottomMargin = dpi(6f)
        })
        sheet.addView(TextView(context).apply {
            setText(R.string.edit_widgets)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.HEADLINE)
            gravity = Gravity.CENTER
            tag = "title"
        }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpi(48f)))
        // DESIGN 2.7: rows show their pressed state at once, not after the scroll container's tap timeout.
        val scroll = object : ScrollView(context) { override fun shouldDelayChildPressedState() = false }
        list.orientation = LinearLayout.VERTICAL
        scroll.addView(list)
        sheet.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.BOTTOM))
    }

    fun applyStyle(p: Palette, i: SystemInsets) {
        palette = p
        insets = i
        if (!built) return
        sheet.background = GradientDrawable().apply {
            setColor(p.surfaceContainer)
            val r = context.dp(Dimens.R_XL)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        (sheet.findViewWithTag<TextView>("title"))?.setTextColor(p.onSurface)
        (sheet.layoutParams as LayoutParams).topMargin = i.top + dpi(24f)
        sheet.setPadding(i.left, 0, i.right, i.bottom)
    }

    /** Opens the sheet; [onlyPackage] filters to one app (from its long-press menu). */
    fun open(onlyPackage: String? = null) {
        if (!built) {
            ensureBuilt()
            applyStyle(palette, insets)
        }
        list.removeAllViews()
        val pm = context.packageManager
        val groups = host.providers()
            .filter { onlyPackage == null || it.provider.packageName == onlyPackage }
            .groupBy { it.provider.packageName }
            .map { (pkg, infos) -> Triple(pkg, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg), infos) }
            .sortedBy { it.second.lowercase() }
        for ((pkg, label, infos) in groups) list.addView(appRow(pkg, label, infos, expanded = onlyPackage != null))
        visibility = View.VISIBLE
        sheet.translationY = dragLayer.height.toFloat()
        sheet.animate().translationY(0f).setDuration(Motion.EDIT_IN_MS).setInterpolator(Motion.EASE_OUT).start()
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(Motion.EDIT_IN_MS).start()
    }

    fun close() {
        if (!isOpen) return
        sheet.animate().translationY(dragLayer.height.toFloat()).setDuration(Motion.EDIT_OUT_MS).setInterpolator(Motion.EASE_IN)
            .withEndAction {
                visibility = View.GONE
                // The rows hold every preview image loaded: let them go now, not at the next open (efficiency review).
                list.removeAllViews()
                host.onClosed()
            }.start()
        scrim.animate().alpha(0f).setDuration(Motion.EDIT_OUT_MS).start()
    }

    private fun appRow(pkg: String, label: String, infos: List<AppWidgetProviderInfo>, expanded: Boolean): View {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpi(56f)
            setPadding(dpi(20f), 0, dpi(20f), 0)
            background = StateLayerDrawable(context.dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, context.dp(Dimens.RING))
            isFocusable = true
        }
        val icon = ImageView(context).apply {
            setImageDrawable(runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull())
        }
        row.addView(icon, LinearLayout.LayoutParams(dpi(32f), dpi(32f)))
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.TITLE)
            setTextColor(palette.onSurface)
        })
        texts.addView(TextView(context).apply {
            text = context.resources.getQuantityString(R.plurals.widget_count, infos.size, infos.size)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            setTextColor(palette.onSurfaceVariant)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpi(16f) })
        box.addView(row)
        val previews = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE }
        val strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(16f), dpi(4f), dpi(16f), dpi(12f)) }
        previews.addView(strip)
        box.addView(previews)
        var loaded = false
        fun toggle() {
            previews.visibility = if (previews.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (!loaded) {
                loaded = true
                for (info in infos) strip.addView(card(info))
            }
        }
        row.setOnClickListener { toggle() }
        if (expanded) toggle()
        return box
    }

    private fun card(info: AppWidgetProviderInfo): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpi(8f), dpi(8f), dpi(8f), dpi(8f))
            background = StateLayerDrawable(context.dp(Dimens.R_LG), palette.surfaceContainerHigh, palette.onSurface, palette.accent, context.dp(Dimens.RING))
            isFocusable = true
        }
        val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        card.addView(image, LinearLayout.LayoutParams(dpi(144f), dpi(104f)))
        val name = runCatching { info.loadLabel(context.packageManager) }.getOrDefault(info.provider.className)
        card.addView(TextView(context).apply {
            text = name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            setTextColor(palette.onSurface)
            maxWidth = dpi(144f)
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val spans = host.spans(info)
        if (spans != null) card.addView(TextView(context).apply {
            text = context.getString(R.string.widget_size, spans.w / 2, spans.h / 2)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.LABEL_SMALL)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(palette.onAccentContainer)
            background = GradientDrawable().apply { cornerRadius = context.dp(10f); setColor(palette.accentContainer) }
            setPadding(dpi(8f), dpi(2f), dpi(8f), dpi(2f))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(4f) })
        card.contentDescription = name
        var preview: Drawable? = null
        background.post {
            val d = runCatching { info.loadPreviewImage(context, 0) }.getOrNull()
                ?: runCatching { info.loadIcon(context, context.resources.displayMetrics.densityDpi) }.getOrNull()
            main.post {
                preview = d
                image.setImageDrawable(d)
            }
        }
        card.setOnClickListener { host.add(info) }
        card.setOnLongClickListener {
            val b = RectF(image.left.toFloat(), image.top.toFloat(), image.right.toFloat(), image.bottom.toFloat())
            host.drag(info, card, b, preview)
            true
        }
        return LinearLayout(context).apply {
            addView(card)
            setPadding(0, 0, dpi(12f), 0)
        }
    }
}
