package dev.oneform.launcher.drawer

import android.content.Context
import android.content.pm.ShortcutInfo
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.oneform.launcher.R
import dev.oneform.launcher.core.search.Prepared
import dev.oneform.launcher.core.search.Ranker
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.data.UsageDao
import dev.oneform.launcher.home.HomeMetrics
import dev.oneform.launcher.home.IconView
import dev.oneform.launcher.icons.IconLoader
import dev.oneform.launcher.model.AppEntry
import dev.oneform.launcher.model.ComponentKey
import dev.oneform.launcher.ui.Dimens
import dev.oneform.launcher.ui.GlyphDrawable
import dev.oneform.launcher.ui.GlyphDrawable.Glyph
import dev.oneform.launcher.ui.Palette
import dev.oneform.launcher.ui.StateLayerDrawable
import dev.oneform.launcher.ui.SystemInsets
import dev.oneform.launcher.ui.TypeScale
import dev.oneform.launcher.ui.dp
import kotlin.math.roundToInt

/** Contacts and settings pages show only substring-or-better matches (Matcher classes; loose letter matches are noise). */
private const val EXTRA_MIN_SCORE = dev.oneform.launcher.core.search.Matcher.SUBSEQUENCE * 1000

/**
 * The drawer (DESIGN 8, mockup F06, F07): search field with an overflow button; an optional Frequent row (the five most
 * used apps, hairline under it); all apps in a grid; the letter rail. Typing replaces the grid with results in the same
 * frame (no animation): apps (at most two rows, the best on a tonal tile), shortcuts (at most four rows), and the
 * web and Play Store hand-offs. Hidden apps and a locked private space never appear (phases 09, 10).
 */
class DrawerView(
    context: Context,
    icons: IconLoader,
    private val host: Host,
) : FrameLayout(context) {
    interface Host {
        fun launch(entry: AppEntry, view: View)
        fun longPress(entry: AppEntry, view: IconView)
        fun launchShortcut(info: ShortcutInfo, view: View)
        fun handoff(web: Boolean, query: String)
        fun canHandoff(web: Boolean): Boolean
        fun chooseSort(sort: String)
        fun openDrawerSettings()
        /** Drawer overflow > Hidden apps: [showHidden] after the lock check (PLAN 09 T4). */
        fun openHiddenApps()
        /** First search: index shortcuts (in the background) and call [setShortcuts]. */
        fun loadShortcuts()
        /** Pause or resume the work profile; lock or unlock the private space (PLAN 10 T4). */
        fun setQuiet(user: android.os.UserHandle, quiet: Boolean)
        /** The private space's settings, or null when Android does not let the launcher open them. */
        fun privateSettings(): (() -> Unit)?
        /** First search: build the settings-page and contact indexes off the main thread; [setExtras] gets them. */
        fun loadExtras(contacts: Boolean)
        fun openIntent(intent: android.content.Intent, view: View)
        /** The calculator's answer: copied to the clipboard. */
        fun copyText(text: String)
    }

    private var systemSettings: List<SearchExtras.SystemSetting> = emptyList()
    private var settingRanker: Ranker? = null
    private var contacts: List<SearchExtras.Contact> = emptyList()
    private var contactRanker: Ranker? = null
    private var extrasRequested = false
    private var extrasWithContacts = false

    fun setExtras(settingsPages: List<SearchExtras.SystemSetting>, contactList: List<SearchExtras.Contact>) {
        systemSettings = settingsPages
        settingRanker = Ranker(settingsPages.map { Prepared(it.title + " " + it.words) }, IntArray(settingsPages.size))
        contacts = contactList
        contactRanker = Ranker(contactList.map { Prepared(it.name) }, IntArray(contactList.size))
        if (query.isNotEmpty()) render()
    }

    /** Work profile tabs and the private-space section (DESIGN 8, 11). */
    private var profiles: List<dev.oneform.launcher.model.AppsRepository.ProfileState> = emptyList()
    private var tab = dev.oneform.launcher.model.Profile.MAIN
    private val tabs = LinearLayout(context)
    private val tabPersonal = TextView(context)
    private val tabWork = TextView(context)
    private val hasWork: Boolean get() = profiles.any { it.profile == dev.oneform.launcher.model.Profile.WORK }

    private val fieldBox = LinearLayout(context)
    /**
     * The search field is created after home's first frame ([finishBuild]): the first EditText in a process costs
     * several ms. Until then a plain text with the same hint holds its place.
     */
    private var editText: EditText? = null
    private val placeholder = TextView(context)
    private val field: EditText get() = editText ?: createField()
    private val query: String get() = editText?.text?.toString().orEmpty()
    private val clear = ImageView(context)
    private val more = ImageView(context)
    val adapter = AppsAdapter(icons, { e, v -> host.launch(e, v) }, { e, v -> host.longPress(e, v) })
    /** DESIGN 2.7: icons show their pressed state at once, not after the scroll container's tap timeout. */
    val list = object : RecyclerView(context) {
        override fun shouldDelayChildPressedState() = false
    }
    private val rail = FastScroller(context)
    private val layoutManager = GridLayoutManager(context, Dimens.DRAWER_COLUMNS)
    private var menu: View? = null

    private var insets = SystemInsets.NONE
    private var palette = Palette.harbor(false)
    private var columns = Dimens.DRAWER_COLUMNS
    private var settings = Settings()
    private var apps: List<AppEntry> = emptyList()
    private var hiddenApps: List<AppEntry> = emptyList()
    /** Showing the hidden apps instead of the others (overflow > Hidden apps). */
    var hiddenMode = false
        private set
    /** What search ranks: the drawer's apps, plus the hidden ones when "Include hidden apps" is on. */
    private var searchable: List<AppEntry> = emptyList()
    private var usage: Map<ComponentKey, UsageDao.Usage> = emptyMap()
    private var ranker: Ranker? = null
    private var shortcutIndex: List<Pair<ShortcutInfo, AppEntry>>? = null
    private var shortcutRanker: Ranker? = null
    private var shortcutsRequested = false
    private var sectionStarts = IntArray(0)

    /** The last search's app results (debug dump). */
    var lastResults: List<String> = emptyList()
        private set

    init {
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (adapter.rows.getOrNull(position)?.fullWidth == true) columns else 1
        }
        list.layoutManager = layoutManager
        list.adapter = adapter
        list.itemAnimator = null   // results replace each other in the frame (DESIGN 4)
        list.clipToPadding = false
        list.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        list.setHasFixedSize(true)
        list.setItemViewCacheSize(10)
        layoutManager.initialPrefetchItemCount = Dimens.DRAWER_COLUMNS * 2
        adapter.rowHeight = dp(Dimens.DRAWER_ROW_H).roundToInt()
        adapter.onShortcut = { info, v -> host.launchShortcut(info, v) }
        adapter.onHandoff = { web, q -> host.handoff(web, q) }
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()   // scrolling hides the keyboard
            }
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = syncRail()
        })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateListClip() }
        rail.onSection = { i -> sectionStarts.getOrNull(i)?.let { layoutManager.scrollToPositionWithOffset(it, 0) } }
        addView(rail, LayoutParams(dp(130f).roundToInt(), LayoutParams.MATCH_PARENT, Gravity.END))
        buildField()
        addView(fieldBox, LayoutParams(LayoutParams.MATCH_PARENT, dp(Dimens.DRAWER_FIELD_H).roundToInt()))
        buildTabs()
        addView(tabs, LayoutParams(LayoutParams.MATCH_PARENT, dp(48f).roundToInt()))
    }

    private fun buildTabs() {
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.visibility = View.GONE
        for ((view, profile, text) in listOf(
            Triple(tabPersonal, dev.oneform.launcher.model.Profile.MAIN, R.string.tab_personal),
            Triple(tabWork, dev.oneform.launcher.model.Profile.WORK, R.string.tab_work),
        )) {
            view.setText(text)
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
            view.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            view.gravity = Gravity.CENTER
            view.isFocusable = true
            view.setOnClickListener { selectTab(profile) }
            tabs.addView(view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(4f).roundToInt(); marginEnd = dp(4f).roundToInt()
            })
        }
    }

    private fun selectTab(p: dev.oneform.launcher.model.Profile) {
        if (tab == p) return
        tab = p
        styleTabs()
        if (query.isEmpty()) {
            render()
            scrollToTop()
        }
    }

    /** Segmented tabs (DESIGN 2.7 chip states): the selected one on `accent-container`. */
    private fun styleTabs() {
        for ((view, p) in listOf(tabPersonal to dev.oneform.launcher.model.Profile.MAIN, tabWork to dev.oneform.launcher.model.Profile.WORK)) {
            val on = tab == p
            view.isSelected = on
            view.setTextColor(if (on) palette.onAccentContainer else palette.onSurfaceVariant)
            view.background = StateLayerDrawable(dp(24f), if (on) palette.accentContainer else 0, palette.accent, palette.accent, dp(Dimens.RING))
        }
    }

    /** `dump`: each profile, paused or locked, and its apps in the drawer; the tab shown. */
    fun profileSummary(): List<String> = profiles.map { p ->
        "${p.profile}:quiet=${p.quiet}:apps=${apps.count { it.key.user == p.user }}"
    } + "tab=$tab"

    /** Debug command `tab`: Personal or Work. */
    fun showTab(work: Boolean) = selectTab(if (work) dev.oneform.launcher.model.Profile.WORK else dev.oneform.launcher.model.Profile.MAIN)

    fun setProfiles(list: List<dev.oneform.launcher.model.AppsRepository.ProfileState>) {
        val hadWork = hasWork
        profiles = list
        if (!hasWork) tab = dev.oneform.launcher.model.Profile.MAIN
        if (hadWork != hasWork) applyInsets()
        render()
    }

    private fun buildField() {
        fieldBox.orientation = LinearLayout.HORIZONTAL
        fieldBox.gravity = Gravity.CENTER_VERTICAL
        fieldBox.setPadding(dp(16f).roundToInt(), 0, dp(4f).roundToInt(), 0)
        fieldBox.addView(ImageView(context).apply { tag = "glyph" }, LinearLayout.LayoutParams(dp(24f).roundToInt(), dp(24f).roundToInt()))
        placeholder.setText(R.string.search_apps)
        placeholder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        placeholder.gravity = Gravity.CENTER_VERTICAL
        placeholder.setPadding(dp(12f).roundToInt(), 0, dp(4f).roundToInt(), 0)
        placeholder.setOnClickListener { focusSearch(showKeyboard = true) }
        fieldBox.addView(placeholder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        fun button(view: ImageView, desc: Int, onClick: () -> Unit) {
            view.scaleType = ImageView.ScaleType.CENTER
            view.contentDescription = context.getString(desc)
            view.isFocusable = true
            view.setOnClickListener { onClick() }
            fieldBox.addView(view, LinearLayout.LayoutParams(dp(Dimens.MIN_TOUCH).roundToInt(), dp(Dimens.MIN_TOUCH).roundToInt()))
        }
        button(clear, R.string.clear_search) { editText?.setText("") }
        clear.visibility = View.GONE
        button(more, R.string.more_options) { toggleMenu() }
    }

    /** Main thread, after home's first frame. */
    fun finishBuild() {
        if (editText == null) createField()
    }

    private fun createField(): EditText {
        val field = EditText(context)
        editText = field
        field.background = null
        field.setSingleLine()
        field.setHint(R.string.search_apps)
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        field.imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.setPadding(dp(12f).roundToInt(), 0, dp(4f).roundToInt(), 0)
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = render()
        })
        field.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) {
                launchBest()
                true
            } else false
        }
        field.setTextColor(palette.onSurface)
        field.setHintTextColor(palette.onSurfaceVariant)
        val i = fieldBox.indexOfChild(placeholder)
        fieldBox.removeView(placeholder)
        fieldBox.addView(field, i, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        return field
    }

    fun applyStyle(metrics: HomeMetrics, palette: Palette) {
        insets = metrics.insets
        this.palette = palette
        columns = metrics.drawerColumns
        layoutManager.spanCount = columns
        adapter.palette = palette
        fieldBox.background = GradientDrawable().apply {
            setColor(palette.surfaceContainerHigh)
            cornerRadius = dp(Dimens.R_XL)
        }
        (fieldBox.findViewWithTag<ImageView>("glyph"))?.setImageDrawable(GlyphDrawable(Glyph.SEARCH, dp(24f).roundToInt(), palette.onSurfaceVariant))
        editText?.setTextColor(palette.onSurface)
        editText?.setHintTextColor(palette.onSurfaceVariant)
        placeholder.setTextColor(palette.onSurfaceVariant)
        clear.setImageDrawable(GlyphDrawable(Glyph.CLOSE, dp(20f).roundToInt(), palette.onSurfaceVariant))
        clear.background = StateLayerDrawable(dp(24f), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
        more.setImageDrawable(GlyphDrawable(Glyph.MORE, dp(24f).roundToInt(), palette.onSurfaceVariant))
        more.background = StateLayerDrawable(dp(24f), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
        rail.setPalette(palette)
        styleTabs()
        adapter.styler = { view ->
            view.applyStyle(
                iconPx = metrics.drawerIconPx, labelTextPx = metrics.labelTextPx, labelLinePx = metrics.labelLinePx,
                labelGapPx = metrics.labelGapPx, showLabel = true, palette = palette, darkText = false,
            )
        }
        list.recycledViewPool.clear()
        applyInsets()
        render()
    }

    private fun applyInsets() {
        val fieldTop = insets.top + dp(Dimens.WORKSPACE_TOP_GAP)
        val side = dp(Dimens.DRAWER_FIELD_SIDE).roundToInt()
        (fieldBox.layoutParams as LayoutParams).setMargins(insets.left + side, fieldTop.roundToInt(), insets.right + side, 0)
        // Personal | Work under the field when a work profile exists (DESIGN 8).
        val tabsTop = fieldTop + dp(Dimens.DRAWER_FIELD_H) + dp(8f)
        tabs.visibility = if (hasWork && query.isEmpty() && !hiddenMode) View.VISIBLE else View.GONE
        (tabs.layoutParams as LayoutParams).setMargins(insets.left + side, tabsTop.roundToInt(), insets.right + side, 0)
        val tabsH = if (tabs.visibility == View.VISIBLE) dp(56f) else 0f
        val gridTop = (fieldTop + dp(Dimens.DRAWER_FIELD_H) + dp(Dimens.DRAWER_GRID_GAP) + tabsH).roundToInt()
        list.setPadding(
            insets.left + dp(Dimens.DRAWER_SIDE).roundToInt(), gridTop,
            insets.right + dp(Dimens.DRAWER_RAIL + Dimens.DRAWER_SIDE).roundToInt(), insets.bottom + dp(Dimens.DRAWER_SIDE).roundToInt(),
        )
        rail.setPadding(0, gridTop + dp(8f).roundToInt(), insets.right, insets.bottom + dp(16f).roundToInt())
        // Scrolled rows end at the grid's top instead of passing behind the field and the status bar (phase 11 T1);
        // at the bottom they still run under the navigation bar.
        listClipTop = gridTop - dp(Dimens.DRAWER_GRID_GAP).roundToInt()
        updateListClip()
        fieldBox.requestLayout()
    }

    private var listClipTop = 0
    private val listClip = android.graphics.Rect()

    private fun updateListClip() {
        if (list.width == 0) return
        listClip.set(0, listClipTop, list.width, list.height)
        list.clipBounds = listClip
    }

    // ---- data --------------------------------------------------------------------------------------------------

    fun setApps(list: List<AppEntry>) {
        apps = list
        rebuildRanker()
        render()
    }

    fun setHiddenApps(list: List<AppEntry>) {
        hiddenApps = list
        rebuildRanker()
        if (hiddenMode && list.isEmpty()) hiddenMode = false
        render()
    }

    fun isHidden(key: ComponentKey) = hiddenApps.any { it.key == key }

    fun showHidden(show: Boolean) {
        hiddenMode = show && hiddenApps.isNotEmpty()
        if (query.isNotEmpty()) field.setText("")
        render()
        scrollToTop()
    }

    fun setUsage(map: Map<ComponentKey, UsageDao.Usage>) {
        usage = map
        rebuildRanker()
        if (query.isEmpty()) render()
    }

    fun applySettings(s: Settings) {
        val changed = s.drawerSort != settings.drawerSort || s.frequentRow != settings.frequentRow ||
            s.searchShortcuts != settings.searchShortcuts || s.searchHandoff != settings.searchHandoff ||
            s.includeHidden != settings.includeHidden
        settings = s
        if (changed) {
            rebuildRanker()
            render()
        }
    }

    fun setShortcuts(index: List<Pair<ShortcutInfo, AppEntry>>) {
        shortcutIndex = index
        shortcutRanker = Ranker(index.map { Prepared((it.first.shortLabel ?: "").toString()) }, IntArray(index.size))
        if (query.isNotEmpty()) render()
    }

    /** While held, search's ranker is rebuilt once with the list (see [hold]), not on every launch's usage update. */
    private var rankerStale = false

    private fun rebuildRanker() {
        if (held) {
            rankerStale = true
            return
        }
        buildRanker()
    }

    private fun buildRanker() {
        rankerStale = false
        val now = System.currentTimeMillis()
        val list = if (settings.includeHidden) apps + hiddenApps else apps
        searchable = list
        ranker = Ranker(list.map { Prepared(it.label) }, IntArray(list.size) { i ->
            usage[list[i].key]?.let { Ranker.boost(it.launches, it.lastUsed, now) } ?: 0
        })
    }

    // ---- rows --------------------------------------------------------------------------------------------------

    /**
     * Efficiency review: while home is hidden (an app was just launched, the Play Store updates apps) the list is not
     * rebuilt for every usage or package change; it is marked stale and rebuilt once, when home is back and the main
     * thread is idle, so neither the launching app nor the return-home frame pays for it.
     */
    private var held = false
    private var stale = false

    fun hold(on: Boolean) {
        held = on
        if (!on && stale) android.os.Looper.myQueue().addIdleHandler {
            if (!held && stale) render()
            false
        }
    }

    private fun render() {
        if (held && query.isEmpty()) {
            stale = true
            return
        }
        stale = false
        if (rankerStale) buildRanker()
        val q = query
        clear.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
        val tabsShown = tabs.visibility == View.VISIBLE
        if (tabsShown != (hasWork && q.isEmpty() && !hiddenMode)) applyInsets()
        if (q.isBlank()) renderBrowse() else renderSearch(q)
    }

    private fun sortedApps(list: List<AppEntry>): List<AppEntry> = when (settings.drawerSort) {
        "used" -> list.sortedWith(compareByDescending<AppEntry> { usage[it.key]?.launches ?: 0 }.thenBy { it.label.lowercase() })
        "recent" -> list.sortedByDescending { it.info.firstInstallTime }
        else -> list
    }

    /** The Work tab (DESIGN 11): paused -> the message and "Turn on"; else its apps and "Pause work apps". */
    private fun renderWork() {
        val work = profiles.firstOrNull { it.profile == dev.oneform.launcher.model.Profile.WORK }
        val rows = ArrayList<DrawerRow>()
        if (work == null || work.quiet) {
            rows += DrawerRow.Message(context.getString(R.string.work_paused))
            if (work != null) rows += DrawerRow.Action(context.getString(R.string.work_turn_on)) { host.setQuiet(work.user, false) }
        } else {
            sortedApps(apps.filter { it.profile == dev.oneform.launcher.model.Profile.WORK }).forEach { rows += DrawerRow.App(it) }
            rows += DrawerRow.Action(context.getString(R.string.work_pause)) { host.setQuiet(work.user, true) }
        }
        sectionStarts = IntArray(0)
        rail.setLetters(emptyList())
        lastResults = emptyList()
        adapter.submit(rows)
    }

    /** The private space at the end of Personal (DESIGN 8, 11): locked -> one row with "Unlock". */
    private fun privateRows(): List<DrawerRow> {
        val p = profiles.firstOrNull { it.profile == dev.oneform.launcher.model.Profile.PRIVATE } ?: return emptyList()
        val rows = ArrayList<DrawerRow>()
        rows += DrawerRow.Divider
        val settings = host.privateSettings()
        if (p.quiet) {
            rows += DrawerRow.Header(context.getString(R.string.private_space), context.getString(R.string.unlock), { host.setQuiet(p.user, false) }, null, locked = true)
        } else {
            rows += DrawerRow.Header(context.getString(R.string.private_space), context.getString(R.string.private_lock), { host.setQuiet(p.user, true) }, settings)
            apps.filter { it.profile == dev.oneform.launcher.model.Profile.PRIVATE }.forEach { rows += DrawerRow.App(it) }
        }
        return rows
    }

    private fun renderBrowse() {
        if (hiddenMode) {
            // The hidden apps (DESIGN 8 overflow): a header line, the grid, no rail.
            val rows = ArrayList<DrawerRow>(hiddenApps.size + 1)
            rows += DrawerRow.Message(context.getString(R.string.hidden_apps_header))
            hiddenApps.forEach { rows += DrawerRow.App(it) }
            sectionStarts = IntArray(0)
            rail.setLetters(emptyList())
            lastResults = emptyList()
            adapter.submit(rows)
            return
        }
        if (hasWork && tab == dev.oneform.launcher.model.Profile.WORK) {
            renderWork()
            return
        }
        val personal = if (profiles.size <= 1) apps else apps.filter { it.profile == dev.oneform.launcher.model.Profile.MAIN }
        val rows = ArrayList<DrawerRow>(personal.size + 8)
        if (settings.frequentRow && settings.drawerSort != "used") {
            val top = personal.filter { (usage[it.key]?.launches ?: 0) > 0 }
                .sortedByDescending { usage[it.key]?.launches ?: 0 }.take(columns)
            if (top.isNotEmpty()) {
                rows += DrawerRow.Label(context.getString(R.string.drawer_frequent))
                top.forEach { rows += DrawerRow.App(it) }
                rows += DrawerRow.Divider   // full width: always starts its own row
            }
        }
        val start = rows.size
        val sorted = sortedApps(personal)
        sorted.forEach { rows += DrawerRow.App(it) }
        rows += privateRows()
        // Letter rail only for A to Z.
        if (settings.drawerSort == "az") {
            val letters = ArrayList<String>()
            val starts = ArrayList<Int>()
            sorted.forEachIndexed { i, e ->
                val c = Prepared.query(e.label).firstOrNull()?.uppercaseChar()
                val l = if (c != null && c.isLetter()) c.toString() else "#"
                if (letters.lastOrNull() != l) {
                    letters += l
                    starts += start + i
                }
            }
            sectionStarts = starts.toIntArray()
            rail.setLetters(letters)
        } else {
            sectionStarts = IntArray(0)
            rail.setLetters(emptyList())
        }
        lastResults = emptyList()
        adapter.submit(rows)
    }

    private fun renderSearch(q: String) {
        val r = ranker ?: return
        if (!shortcutsRequested && settings.searchShortcuts) {
            shortcutsRequested = true
            host.loadShortcuts()
        }
        val wantContacts = settings.searchContacts &&
            context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if ((settings.searchSettings || wantContacts) && (!extrasRequested || (wantContacts && !extrasWithContacts))) {
            extrasRequested = true
            extrasWithContacts = wantContacts
            host.loadExtras(wantContacts)
        }
        val rows = ArrayList<DrawerRow>()
        // A sum gets its answer first (Settings > Search > Calculator); a tap copies it.
        if (settings.searchCalculator) dev.oneform.launcher.core.search.Calculator.evaluate(q)?.let { v ->
            val answer = dev.oneform.launcher.core.search.Calculator.format(v)
            rows += DrawerRow.Result("= $answer", context.getString(R.string.calc_copy, q.trim()), GlyphDrawable.Glyph.EQUALS) { host.copyText(answer) }
        }
        val hits = r.rank(q, columns * 2)
        // Sections as in mockup F07: "Apps", then "Shortcuts", each only when it has results.
        if (hits.isNotEmpty()) rows += DrawerRow.Label(context.getString(R.string.search_section_apps))
        hits.forEachIndexed { i, h -> rows += DrawerRow.App(searchable[h.index], h.positions, best = i == 0) }
        lastResults = hits.map { searchable[it.index].label }
        val sIndex = shortcutIndex
        val sr = shortcutRanker
        if (sIndex != null && sr != null && settings.searchShortcuts) {
            val shortcutHits = sr.rank(q, 4)
            if (shortcutHits.isNotEmpty()) rows += DrawerRow.Label(context.getString(R.string.search_section_shortcuts))
            for (h in shortcutHits) {
                val (info, app) = sIndex[h.index]
                rows += DrawerRow.Shortcut(info, app, null)
            }
        }
        // Contacts, then Android's settings pages: at most three each, each under its label; a page the Settings app
        // already offers as a shortcut above is not repeated.
        val shownShortcuts = rows.filterIsInstance<DrawerRow.Shortcut>().mapNotNull { it.info.shortLabel?.toString()?.lowercase() }.toSet()
        if (wantContacts) contactRanker?.rank(q, 3)?.filter { it.score > EXTRA_MIN_SCORE }?.takeIf { it.isNotEmpty() }?.let { found ->
            rows += DrawerRow.Label(context.getString(R.string.search_section_contacts))
            for (h in found) {
                val c = contacts[h.index]
                rows += DrawerRow.Result(c.name, null, GlyphDrawable.Glyph.PERSON) { v ->
                    host.openIntent(android.content.Intent(android.content.Intent.ACTION_VIEW, c.uri), v)
                }
            }
        }
        if (settings.searchSettings) settingRanker?.rank(q, 4)?.filter { it.score > EXTRA_MIN_SCORE && systemSettings[it.index].title.lowercase() !in shownShortcuts }?.take(3)?.takeIf { it.isNotEmpty() }?.let { found ->
            rows += DrawerRow.Label(context.getString(R.string.search_section_settings))
            for (h in found) {
                val st = systemSettings[h.index]
                rows += DrawerRow.Result(st.title, context.getString(R.string.search_settings_subtitle), GlyphDrawable.Glyph.SETTINGS) { v ->
                    host.openIntent(st.intent, v)
                }
            }
        }
        if (hits.isEmpty() && rows.none { it is DrawerRow.Result || it is DrawerRow.Shortcut }) rows += DrawerRow.Message(context.getString(R.string.no_match, q))
        if (settings.searchHandoff) {
            if (host.canHandoff(true)) rows += DrawerRow.Handoff(true, q)
            if (host.canHandoff(false)) rows += DrawerRow.Handoff(false, q)
        }
        rail.setLetters(emptyList())
        adapter.submit(rows)
        list.scrollToPosition(0)
    }

    private fun syncRail() {
        if (sectionStarts.isEmpty()) return
        val first = layoutManager.findFirstVisibleItemPosition()
        var s = 0
        for (i in sectionStarts.indices) if (sectionStarts[i] <= first) s = i
        rail.setCurrent(s)
    }

    private fun launchBest() {
        val best = adapter.rows.firstOrNull { it is DrawerRow.App } as? DrawerRow.App ?: return
        host.launch(best.entry, field)
    }

    // ---- menu --------------------------------------------------------------------------------------------------

    private fun toggleMenu() {
        menu?.let { removeView(it); menu = null; return }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(palette.surfaceContainerHigh); cornerRadius = dp(Dimens.R_LG) }
            elevation = dp(6f)
            setPadding(0, dp(8f).roundToInt(), 0, dp(8f).roundToInt())
            isClickable = true
        }
        fun row(text: Int, checked: Boolean? = null, enabled: Boolean = true, onClick: () -> Unit) {
            box.addView(TextView(context).apply {
                setText(text)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeScale.BODY)
                setTextColor(palette.onSurface)
                minHeight = dp(48f).roundToInt()
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f).roundToInt(), 0, dp(16f).roundToInt(), 0)
                if (checked == true) {
                    val g = GlyphDrawable(Glyph.CHECK, dp(20f).roundToInt(), palette.accent).apply { setBounds(0, 0, dp(20f).roundToInt(), dp(20f).roundToInt()) }
                    setCompoundDrawablesRelative(null, null, g, null)
                }
                background = StateLayerDrawable(dp(Dimens.R_MD), 0, palette.onSurface, palette.accent, dp(Dimens.RING))
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.38f
                isFocusable = enabled
                setOnClickListener {
                    removeView(box)
                    menu = null
                    onClick()
                }
            }, LinearLayout.LayoutParams(dp(232f).roundToInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        row(R.string.hidden_apps, enabled = hiddenApps.isNotEmpty()) { host.openHiddenApps() }
        row(R.string.sort_az, settings.drawerSort == "az") { host.chooseSort("az") }
        row(R.string.sort_used, settings.drawerSort == "used") { host.chooseSort("used") }
        row(R.string.sort_recent, settings.drawerSort == "recent") { host.chooseSort("recent") }
        row(R.string.drawer_settings) { host.openDrawerSettings() }
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP)
        lp.topMargin = (insets.top + dp(Dimens.WORKSPACE_TOP_GAP) + dp(Dimens.DRAWER_FIELD_H)).roundToInt()
        lp.marginEnd = insets.right + dp(16f).roundToInt()
        addView(box, lp)
        menu = box
    }

    // ---- state -------------------------------------------------------------------------------------------------

    fun hasSearchFocus() = editText?.hasFocus() == true

    fun canScrollUp() = list.canScrollVertically(-1)

    fun scrollToTop() = list.scrollToPosition(0)

    /** Opens search: focus and, if asked, the keyboard ([text] prefilled from a hardware key). */
    fun focusSearch(showKeyboard: Boolean, text: String? = null) {
        if (text != null) {
            field.setText(text)
            field.setSelection(field.text.length)
        }
        field.requestFocus()
        if (showKeyboard) field.post {
            context.getSystemService(InputMethodManager::class.java).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard() {
        val f = editText ?: return
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
    }

    /** Back inside the drawer (DESIGN 8): the menu, then the search text (the system already hid the keyboard). */
    fun onBack(): Boolean {
        menu?.let { removeView(it); menu = null; return true }
        if (hiddenMode) {
            showHidden(false)
            return true
        }
        if (query.isNotEmpty()) {
            field.setText("")
            return true
        }
        return false
    }

    /** The drawer closed: reset search and focus. */
    fun onClosed() {
        menu?.let { removeView(it); menu = null }
        // Contacts and settings pages are read again on the next search, so a new contact shows up.
        extrasRequested = false
        if (hiddenMode) showHidden(false)
        hideKeyboard()
        if (query.isNotEmpty()) field.setText("")
        editText?.clearFocus()
    }
}
