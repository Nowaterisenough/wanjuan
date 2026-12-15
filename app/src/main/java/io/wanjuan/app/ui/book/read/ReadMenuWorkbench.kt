package io.wanjuan.app.ui.book.read

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PageAnim
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.ContentProcessor
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.help.glide.ImageLoader
import io.wanjuan.app.model.ReadAloud
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.service.BaseReadAloudService
import io.wanjuan.app.ui.book.read.config.ReaderAdvancedSettingsHost
import io.wanjuan.app.ui.book.read.config.ReaderCommentColorPanel
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.book.searchContent.ContentSearchRange
import io.wanjuan.app.ui.book.searchContent.SearchResult
import io.wanjuan.app.ui.font.ReaderFontLibrary
import io.wanjuan.app.ui.widget.recycler.scroller.FastScrollRecyclerView
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.getPrefInt
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.putPrefString
import io.wanjuan.app.utils.toastOnUi
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The reader's persistent navigation and its independently scrolling tool panels. */
class ReadMenuWorkbench(
    context: Context,
    private val callbacks: ReadMenu.CallBack,
    private val dismissMenu: ((() -> Unit)?) -> Unit,
    private val advanced: (Advanced) -> Unit,
    private val setBrightness: (Int) -> Unit
) : LinearLayout(context) {
    enum class Page {
        MAIN, SEARCH, TOC, ALOUD, LAYOUT, TURN, BACKGROUND, THEME, SETTINGS, SCOPE, SAVE,
        AUTO, TOUCH, FONTS, LAYOUT_DETAILS, BACKGROUND_DETAILS, COMMENT_COLORS,
        THEME_LIBRARY, ALOUD_DETAILS, ADVANCED_SETTINGS, PROGRESS, BRIGHTNESS, TYPOGRAPHY
    }
    enum class Advanced { FONT_IMPORT, FONT, BODY, TITLE, HEADER, FOOTER, BACKGROUND, TEXT_COLOR, VOICE, REPLACE }

    private data class Palette(val surface: Int, val text: Int, val secondary: Int, val line: Int, val well: Int, val selected: Int, val accentText: Int)
    private val palette: Palette get() {
        val colors = ReaderSheetStyle.textReader(context)
        return Palette(colors.surface, colors.textColor, colors.secondaryTextColor, colors.stroke,
            colors.panel, colors.panelStrong, colors.accentTextColor)
    }
    private val accent get() = ReaderSheetStyle.textReader(context).accentColor
    var page = Page.MAIN
        private set
    val expanded get() = page != Page.MAIN
    private var lastAppearance = Page.LAYOUT
    private var scopeParent = Page.LAYOUT
    private var settingsScrollY = 0
    private var appearanceTab = 0
    private var tocExpanded = false
    internal var onPanelChange: (() -> Unit)? = null

    fun setLayoutEditorVisible(visible: Boolean) {
        sheet.isVisible = !visible
    }
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var dataJob: Job? = null
    private var tracking = false
    private var pendingRefresh = false
    private var currentBookUrl: String? = null
    private var undoConfig: ReadBookConfig.AppearanceSnapshot? = null
    private var query = ""
    private var regexSearch = false
    private var searchResults = emptyList<SearchResult>()
    private var searchMessage = "输入关键词，搜索已缓存的章节"
    private var searchOrigin: Triple<String, Int, Int>? = null
    private var chapters = emptyList<BookChapter>()
    private var cachedChapters = emptySet<Int>()
    private val downloadingChapters = mutableSetOf<Int>()
    private var chapterCount: TextView? = null
    private var bookmarks = emptyList<Bookmark>()
    private var showBookmarks = false
    private var chapterQuery = ""
    private var reverseChapters = false
    private var showChapterSearch = false
    private val collapsedVolumes = mutableSetOf<Int>()
    private var locateChapterAfterLoad = false
    private var backgroundCategory = 1
    private var commentColorParent = Page.BACKGROUND
    private var commentColorNight = AppConfig.isNightTheme
    private var touchTrial = false
    private var autoRunning = false
    private var timerValue: TextView? = null
    private var chapterProgress = false
    private var updateProgressControls: (() -> Unit)? = null
    private var managingFonts = false
    private var list: RecyclerView? = null
    private var listAdapter: RowsAdapter? = null
    private var content: LinearLayout? = null
    private var searchCount: TextView? = null
    private var saveName: EditText? = null
    private var saveTypography = true
    private var saveBackground = true
    private var saveTurning = true
    private val panelHost = FrameLayout(context)
    private val advancedSettingsHost = ReaderAdvancedSettingsHost(context)
    private val dockHost = FrameLayout(context)
    private val sheet = column()
    private val navigation = row()
    private val navigationItems = ArrayList<LinearLayout>()

    init {
        orientation = VERTICAL
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        sheet.clipToOutline = true
        sheet.addView(panelHost, LayoutParams(-1, -2))
        sheet.addView(advancedSettingsHost, LayoutParams(-1, 0))
        sheet.addView(dockHost, LayoutParams(-1, -2))
        // When the toolbar or keyboard limits the available space, shrink the sheet before the dock.
        addView(sheet, LayoutParams(-1, -2, 1f).apply { bottomMargin = dp(Ui.GAP) })
        buildNavigation()
        refresh()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (scope.coroutineContext[Job]?.isActive != true) scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        refresh()
    }

    override fun onDetachedFromWindow() {
        sheet.animate().cancel()
        scope.cancel()
        super.onDetachedFromWindow()
    }

    fun show(next: Page, animate: Boolean = true) {
        hideKeyboard()
        dataJob?.cancel()
        onPanelChange?.invoke()
        val previous = page
        if (next == Page.SETTINGS && selectedNavigation() != 4) settingsScrollY = 0
        if (next == Page.SCOPE) scopeParent = previous
        sheet.animate().cancel()
        sheet.translationY = 0f
        sheet.alpha = 1f
        page = next
        locateChapterAfterLoad = next == Page.TOC
        if (next == Page.TOC) {
            tocExpanded = false
            showChapterSearch = false
            showBookmarks = false
            chapterQuery = ""
        }
        if (next in appearancePages) lastAppearance = next
        if (currentBookUrl != ReadBook.book?.bookUrl) {
            appearanceTab = 0
            currentBookUrl = ReadBook.book?.bookUrl
            query = ""
            searchResults = emptyList()
            searchOrigin = null
            chapters = emptyList()
            cachedChapters = emptySet()
            downloadingChapters.clear()
            collapsedVolumes.clear()
            bookmarks = emptyList()
            undoConfig = null
        }
        if (undoConfig == null) captureUndo()
        refresh()
        if (animate && isLaidOut && !AppConfig.isEInkMode && previous != next) {
            // The toolbar stays in its own slot while only the sheet enters above it.
            sheet.translationY = dp(Ui.GAP).toFloat()
            sheet.alpha = .4f
            sheet.animate().translationY(0f).alpha(1f).setDuration(170).start()
        }
        callbacks.onReadMenuExpandedPanelVisibilityChanged(expanded)
        if (next == Page.TOC) loadChapters()
    }

    fun openSetting(key: String) {
        when (key) {
            "readerFont", "readerSpacing", "readerBackground", PreferKey.textFullJustify -> {
                appearanceTab = when (key) {
                    "readerFont" -> 0
                    "readerBackground" -> 2
                    else -> 1
                }
                show(Page.LAYOUT)
            }
            "readerAnimation" -> show(Page.TURN)
            "clickRegionalConfig" -> show(Page.TOUCH)
            PreferKey.screenOrientation, PreferKey.keepLight, PreferKey.hideStatusBar -> show(Page.SETTINGS)
            else -> show(Page.ADVANCED_SETTINGS)
        }
    }

    fun beginSession() {
        undoConfig = null
        chapterProgress = AppConfig.progressBarBehavior == "page"
        show(Page.MAIN, animate = false)
    }

    fun goBack() = show(if (page in detailPages) parentPage() else Page.MAIN)

    fun showCurrentChapter() {
        show(Page.TOC)
    }

    fun refreshBookInfo() {
        // IME resizing repaginates the book; the color editor has no chapter-dependent content.
        when (page) {
            Page.MAIN, Page.PROGRESS -> refreshProgress()
            Page.COMMENT_COLORS -> Unit
            else -> refresh()
        }
    }

    fun refresh() {
        if (tracking) { pendingRefresh = true; return }
        pendingRefresh = false
        updateProgressControls = null
        timerValue = null
        panelHost.removeAllViews()
        dockHost.removeAllViews()
        list = null
        listAdapter = null
        content = null
        chapterCount = null
        val colors = palette
        val border = if (AppConfig.isEInkMode) colors.text else colors.line
        val surface = ColorUtils.withAlpha(colors.surface, ReaderSheetStyle.menuOpacity)
        sheet.background = rounded(surface, 16, border)
        navigation.background = rounded(surface, 16, border)
        sheet.elevation = if (AppConfig.isEInkMode) 0f else dp(2).toFloat()
        navigation.elevation = if (AppConfig.isEInkMode) 0f else dp(4).toFloat()
        panelHost.isVisible = expanded
        advancedSettingsHost.isVisible = page == Page.ADVANCED_SETTINGS
        if (advancedSettingsHost.isVisible) advancedSettingsHost.refreshPreferences()
        dockHost.isVisible = !expanded
        if (page == Page.MAIN) {
            buildDock()
        } else {
            buildPanel()
        }
        updateNavigation()
    }

    fun setAutoRunning(running: Boolean) {
        autoRunning = running
        if (page == Page.AUTO || page == Page.TURN) refresh()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun text(value: CharSequence, size: Int = Ui.TEXT_BODY, color: Int = palette.text, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun disclosureText(value: String, size: Int = Ui.TEXT_BODY, color: Int = palette.secondary, dropdown: Boolean = false) =
        text(value, size, color).apply {
            Ui.disclosure(this, dropdown)
            minWidth = dp(Ui.CONTROL_NORMAL)
            minHeight = dp(Ui.CONTROL_NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isFocusable = true
        }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun row() = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun rounded(fill: Int, radius: Int = Ui.RADIUS_CONTROL, border: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (border != Color.TRANSPARENT) setStroke(dp(1), border)
    }
    private fun icon(res: Int, label: String, tint: Int = palette.secondary, size: Int = Ui.ICON_NORMAL, onClick: (() -> Unit)? = null) =
        Ui.icon(context, res, label, tint, size).apply {
            if (onClick != null) { isFocusable = true; setOnClickListener { onClick() } }
        }
    private fun addDivider(parent: LinearLayout, margin: Int = 7) {
        parent.addView(View(context).apply { setBackgroundColor(palette.line) }, LayoutParams(-1, dp(1)).apply { topMargin = dp(margin); bottomMargin = dp(margin) })
    }
    private fun section(parent: LinearLayout, name: String, action: String? = null, onClick: (() -> Unit)? = null) {
        val line = row()
        line.addView(text(name, Ui.TEXT_BODY, bold = true), LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        if (action != null) line.addView(text(action, Ui.TEXT_CAPTION, palette.secondary).apply {
            minHeight = dp(Ui.CONTROL_NORMAL); setPadding(dp(8), 0, 0, 0); setOnClickListener { onClick?.invoke() }
        })
        parent.addView(line)
    }
    private fun actionRow(parent: LinearLayout, title: String, summary: String = "", onClick: () -> Unit): TextView {
        val line = row().apply { minimumHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { onClick() }; isFocusable = true }
        line.addView(text(title), LayoutParams(0, -2, 1f))
        val value = text(summary, Ui.TEXT_CAPTION, palette.secondary).apply { maxLines = 1; maxWidth = dp(145) }
        line.addView(value)
        line.addView(icon(R.drawable.ic_lucide_chevron_right, "", size = Ui.ICON_LARGE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(dp(Ui.ICON_LARGE), dp(Ui.CONTROL_NORMAL)))
        parent.addView(line)
        return value
    }
    private fun switchRow(parent: LinearLayout, title: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val line = row().apply { minimumHeight = dp(Ui.CONTROL_NORMAL) }
        line.addView(text(title), LayoutParams(0, -2, 1f))
        val toggle = SwitchCompat(context).apply {
            isChecked = checked
            contentDescription = title
            Ui.tintSwitch(this)
            setOnCheckedChangeListener { _, value -> onChanged(value) }
        }
        line.addView(toggle)
        line.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        parent.addView(line)
    }
    private fun readerSlider(
        title: String, value: Int, min: Int, max: Int,
        preview: (Int) -> Unit = {}, commitOnly: Boolean = false, change: (Int) -> Unit
    ) = SeekBar(context).apply {
        this.max = max - min
        progress = value.coerceIn(min, max) - min
        contentDescription = title
        Ui.styleSlider(this)
        var cancelled = false
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelled = false
                    v.parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_CANCEL -> cancelled = true
            }
            false
        }
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) { tracking = true }
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                preview(progress + min)
                if (!commitOnly || !tracking) change(progress + min)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                tracking = false
                if (commitOnly) {
                    if (cancelled) pendingRefresh = true else change(seekBar.progress + min)
                }
                if (pendingRefresh) post { refresh() } else refreshProgress()
            }
        })
    }

    private fun slider(parent: LinearLayout, title: String, value: Int, min: Int, max: Int, format: (Int) -> String = { "$it" }, change: (Int) -> Unit) {
        val line = row()
        line.addView(text(title, Ui.TEXT_BODY), LayoutParams(dp(64), dp(Ui.CONTROL_NORMAL)))
        val number = text(format(value), Ui.TEXT_CAPTION, palette.secondary).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val seek = readerSlider(title, value, min, max, preview = { number.text = format(it) }, change = change)
        line.addView(seek, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        line.addView(number, LayoutParams(dp(56), dp(Ui.CONTROL_NORMAL)))
        parent.addView(line)
    }

    private fun button(parent: LinearLayout, title: String, filled: Boolean = false, onClick: () -> Unit) {
        parent.addView(text(title, Ui.TEXT_BODY, if (filled) Color.WHITE else palette.accentText, true).apply {
            gravity = Gravity.CENTER
            background = rounded(if (filled) accent else palette.selected, Ui.RADIUS_CONTROL)
            setOnClickListener { onClick() }
            isFocusable = true
        }, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)).apply { topMargin = dp(12) })
    }
    private fun note(parent: LinearLayout, value: String) {
        parent.addView(text(value, Ui.TEXT_CAPTION, palette.secondary).apply {
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(palette.well)
        }, LayoutParams(-1, -2).apply { topMargin = dp(15) })
    }

    private fun buildNavigation() {
        navigation.setPadding(dp(5), dp(5), dp(5), dp(5))
        val items = listOf(
            Triple("目录", R.drawable.ic_lucide_book_open_text, Page.TOC),
            Triple("亮度", R.drawable.ic_lucide_sun, Page.BRIGHTNESS),
            Triple("朗读", R.drawable.ic_lucide_headphones, Page.ALOUD),
            Triple("外观", R.drawable.ic_lucide_palette, Page.LAYOUT),
            Triple("设置", R.drawable.ic_lucide_sliders_horizontal, Page.SETTINGS)
        )
        items.forEachIndexed { index, (name, res, target) ->
            val tab = row().apply {
                gravity = Gravity.CENTER
                contentDescription = name
                isFocusable = true
                setOnClickListener {
                    val destination = if (target == Page.LAYOUT) lastAppearance else target
                    show(if (selectedNavigation() == index) Page.MAIN else destination)
                }
            }
            tab.addView(icon(res, name, size = 18).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                minimumWidth = 0
                minimumHeight = 0
            }, LayoutParams(dp(18), dp(18)))
            tab.addView(text(name, Ui.TEXT_CAPTION).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(-2, -2).apply { marginStart = dp(4) })
            val slot = FrameLayout(context)
            slot.addView(tab, FrameLayout.LayoutParams(-1, dp(46), Gravity.CENTER))
            navigation.addView(slot, LayoutParams(0, dp(46), 1f))
            navigationItems.add(tab)
        }
        addView(navigation, LayoutParams(-1, -2))
    }

    private fun selectedNavigation() = when (page) {
        Page.TOC -> 0
        Page.BRIGHTNESS -> 1
        Page.ALOUD, Page.ALOUD_DETAILS -> 2
        Page.SETTINGS, Page.ADVANCED_SETTINGS, Page.TOUCH -> 4
        Page.SCOPE -> if (scopeParent == Page.SETTINGS) 4 else 3
        Page.MAIN, Page.SEARCH, Page.PROGRESS -> -1
        else -> 3
    }

    private fun updateNavigation() {
        val colors = palette
        navigationItems.forEachIndexed { index, tab ->
            val selected = selectedNavigation() == index
            tab.isSelected = selected
            tab.background = if (selected) rounded(colors.selected, 11,
                if (AppConfig.isEInkMode) colors.text else Color.TRANSPARENT) else null
            val tint = if (selected) colors.accentText else colors.text
            (tab.getChildAt(0) as ImageView).setColorFilter(tint)
            (tab.getChildAt(1) as TextView).apply {
                setTextColor(tint)
                setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }

    private fun setAutomaticBrightness(auto: Boolean) {
        context.putPrefBoolean("brightnessAuto", auto)
        setBrightness(AppConfig.readBrightness)
        refresh()
    }

    private fun switchNightMode() {
        AppConfig.isNightTheme = !AppConfig.isNightTheme
        post { changed(true); callbacks.upSystemUiVisibility() }
    }

    private fun brightnessRow(parent: LinearLayout) {
        val auto = context.getPrefBoolean("brightnessAuto", true)
        val line = row()
        line.addView(icon(R.drawable.ic_lucide_sun, "切换应用日间或夜间模式") {
            switchNightMode()
        }, LayoutParams(dp(44), dp(44)))
        val toggle = text(context.getString(R.string.read_menu_brightness_auto), Ui.TEXT_CAPTION, if (auto) palette.accentText else palette.secondary).apply {
            gravity = Gravity.CENTER
            isSelected = auto
            setOnClickListener { setAutomaticBrightness(!isSelected) }
        }
        val seek = readerSlider("亮度", AppConfig.readBrightness, 1, 255) {
            if (toggle.isSelected) {
                context.putPrefBoolean("brightnessAuto", false)
                toggle.isSelected = false
                toggle.setTextColor(palette.secondary)
                pendingRefresh = true
            }
            AppConfig.readBrightness = it
            setBrightness(it)
        }
        line.addView(seek, LayoutParams(0, dp(44), 1f))
        if (page == Page.MAIN) line.addView(toggle, LayoutParams(dp(44), dp(44)))
        parent.addView(line)
    }

    private fun buildDock() {
        val body = column().apply { setPadding(dp(12), dp(4), dp(12), dp(6)) }
        if (context.getPrefBoolean(PreferKey.showBrightnessView, true)) brightnessRow(body)
        val info = row().apply { setPadding(dp(8), 0, dp(4), 0) }
        val chapter = text("", Ui.TEXT_BODY).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { showCurrentChapter() }
        }
        info.addView(chapter, LayoutParams(0, dp(40), 1f))
        val number = disclosureText("", Ui.TEXT_CAPTION, dropdown = true).apply {
            contentDescription = "阅读进度，点击调整"
            setOnClickListener { show(Page.PROGRESS) }
        }
        info.addView(number)
        body.addView(info)
        val line = row()
        fun chapterButton(label: String, move: () -> Unit) = text(label, Ui.TEXT_CAPTION).apply {
            gravity = Gravity.CENTER
            setOnClickListener { move() }
        }
        val previous = chapterButton("上一章") { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }
        val next = chapterButton("下一章") { ReadBook.moveToNextChapter(true) }
        line.addView(previous, LayoutParams(dp(50), dp(44)))
        line.addView(progressSlider(number, chapter, previous, next), LayoutParams(0, dp(44), 1f))
        line.addView(next, LayoutParams(dp(50), dp(44)))
        body.addView(line)
        dockHost.addView(body, FrameLayout.LayoutParams(-1, -2))
    }

    /** The minimap can update several times per layout. Keep active gestures and the view tree intact. */
    fun refreshProgress() {
        if (!tracking) updateProgressControls?.invoke()
    }

    private data class ProgressState(
        val chapter: Int, val chapters: Int, val page: Int, val pages: Int, val inChapter: Boolean
    )

    private fun progressSlider(
        number: TextView, chapterLabel: TextView? = null, previous: TextView? = null, next: TextView? = null
    ): SeekBar {
        val extent = 10000
        var rendered: ProgressState? = null
        fun showPercent(value: Int) {
            val scope = if (chapterProgress) "本章" else "全书"
            number.text = scope + String.format(Locale.ROOT, " %.1f%%", value / 100f)
        }
        val slider = readerSlider("阅读进度", 0, 0, extent, preview = { value ->
            rendered = null
            showPercent(value)
            val total = ReadBook.chapterSize.coerceAtLeast(1)
            val index = (value / extent.toFloat() * total).toInt().coerceIn(0, total - 1)
            if (!chapterProgress) chapterLabel?.text = context.getString(R.string.reader_chapter_number, index + 1)
        }, commitOnly = true) { value ->
            val target = value / extent.toFloat()
            if (chapterProgress) {
                val pages = ReadBook.curTextChapter?.pageSize?.coerceAtLeast(1) ?: 1
                ReadBook.skipToPage((target * pages).toInt().coerceIn(0, pages - 1))
            } else {
                val total = ReadBook.chapterSize.coerceAtLeast(1)
                val position = target * total
                val chapter = position.toInt().coerceIn(0, total - 1)
                ReadBook.openChapter(chapter) {
                    val count = ReadBook.curTextChapter?.pageSize?.coerceAtLeast(1) ?: 1
                    ReadBook.skipToPage(((position - chapter) * count).toInt().coerceIn(0, count - 1))
                    post { refreshProgress() }
                }
            }
            post { refreshProgress() }
        }
        fun TextView.updateEnabled(enabled: Boolean) {
            isEnabled = enabled
            alpha = if (enabled) 1f else .45f
        }
        updateProgressControls = update@{
            val state = ProgressState(ReadBook.durChapterIndex, ReadBook.chapterSize,
                ReadBook.durPageIndex, ReadBook.curTextChapter?.pageSize ?: 0, chapterProgress)
            if (state == rendered) return@update
            rendered = state
            val fraction = (state.page + 1f) / state.pages.coerceAtLeast(1)
            val ratio = if (state.inChapter) fraction else (state.chapter + fraction) / state.chapters.coerceAtLeast(1)
            slider.progress = (ratio * extent).roundToInt().coerceIn(0, extent)
            showPercent(slider.progress)
            chapterLabel?.text = context.getString(R.string.reader_chapter_number, state.chapter + 1) +
                " / 共 ${state.chapters} 章"
            previous?.updateEnabled(state.chapter > 0)
            next?.updateEnabled(state.chapter < state.chapters - 1)
        }
        refreshProgress()
        return slider
    }

    private fun buildProgress(body: LinearLayout) {
        val scope = disclosureText("", dropdown = true).apply {
            setOnClickListener { chapterProgress = !chapterProgress; refreshProgress() }
        }
        body.addView(scope)
        body.addView(progressSlider(scope), LayoutParams(-1, dp(44)))
        actionRow(body, "上一章") { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }
        actionRow(body, "下一章") { ReadBook.moveToNextChapter(true) }
        note(body, "拖动后松手跳转。收起面板后可使用右侧缩略条定位。")
    }

    private fun settingsActions(body: LinearLayout, menu: Menu): Map<Int, List<MenuItem>> {
        val shortcuts = linkedMapOf(
            R.id.menu_add_bookmark to R.drawable.ic_bookmark,
            R.id.menu_edit_content to R.drawable.ic_edit,
            R.id.menu_download to R.drawable.ic_lucide_download,
            R.id.menu_update_toc to R.drawable.ic_lucide_refresh_cw
        )
        val visible = (0 until menu.size()).map(menu::getItem).filter { it.isVisible }
        val quick = row()
        shortcuts.forEach { (id, image) ->
            val item = visible.firstOrNull { it.itemId == id } ?: return@forEach
            val label = item.title.toString()
            val tile = column().apply {
                gravity = Gravity.CENTER
                background = rounded(palette.well, 10)
                isFocusable = true
                contentDescription = label
                setOnClickListener { menu.performIdentifierAction(id, 0) }
                addView(icon(image, label, palette.text).apply {
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(dp(26), dp(26)))
                addView(text(label, Ui.TEXT_CAPTION).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LayoutParams(-1, dp(22)))
            }
            quick.addView(tile, LayoutParams(0, dp(64), 1f).apply {
                if (quick.childCount > 0) marginStart = dp(6)
            })
        }
        if (quick.childCount > 0) {
            body.addView(quick, LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(8) })
        }
        // The book, source and sync state determine which menu items are available.
        return visible.filterNot {
            it.itemId in shortcuts || it.itemId == R.id.menu_read_search || it.itemId == R.id.menu_read_ai
        }.groupBy { item ->
            when (item.itemId) {
                R.id.menu_get_progress, R.id.menu_cover_progress -> R.string.reader_settings_sync
                R.id.menu_login, R.id.menu_change_source, R.id.menu_refresh -> R.string.reader_settings_source
                R.id.menu_reverse_content, R.id.menu_effective_replaces,
                R.id.menu_paragraph_rule_manage -> R.string.reader_settings_content
                R.id.menu_log, R.id.menu_help -> R.string.reader_settings_support
                else -> if (item.isCheckable) R.string.reader_settings_content else R.string.reader_settings_book
            }
        }
    }

    private fun settingsActionRow(body: LinearLayout, menu: Menu, item: MenuItem) {
        val title = item.title.toString()
        if (item.isCheckable) {
            switchRow(body, title, item.isChecked) { menu.performIdentifierAction(item.itemId, 0) }
            return
        }
        val popup = when (item.itemId) {
            R.id.menu_refresh -> R.menu.book_read_refresh
            R.id.menu_change_source -> R.menu.book_read_change_source
            else -> null
        }
        val hint = when {
            popup != null -> "长按选择范围"
            item.itemId == R.id.menu_toc_regex -> "识别本书章节"
            else -> ""
        }
        actionRow(body, title, hint) {
            menu.performIdentifierAction(item.itemId, 0)
        }
        if (popup != null) body.getChildAt(body.childCount - 1).setOnLongClickListener {
            (callbacks as? ReadBookActivity)?.showSourceToolChoices(it, popup)
            true
        }
    }

    private fun buildPanel() {
        val panel = column()
        panelHost.addView(panel, FrameLayout.LayoutParams(-1, -2))
        panel.addView(View(context).apply { background = rounded(palette.line, 2) }, LayoutParams(dp(24), dp(3)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(9)
        })
        val header = row().apply { setPadding(dp(Ui.INSET), 0, dp(Ui.GAP), 0) }
        val appearance = page in appearancePages
        val titles = mapOf(
            Page.SEARCH to "全文搜索", Page.ALOUD to "朗读", Page.SETTINGS to "阅读设置",
            Page.SCOPE to context.getString(R.string.settings_reader_scope), Page.SAVE to "保存为主题", Page.AUTO to context.getString(R.string.auto_next_page),
            Page.TOUCH to "点击区域", Page.FONTS to context.getString(R.string.text_font), Page.TYPOGRAPHY to "文字细节",
            Page.LAYOUT_DETAILS to "页面细节", Page.TURN to "翻页",
            Page.BACKGROUND to "阅读背景", Page.BACKGROUND_DETAILS to "背景调校",
            Page.THEME to "阅读主题", Page.THEME_LIBRARY to context.getString(R.string.read_menu_theme_mine), Page.ALOUD_DETAILS to "朗读设置",
            Page.ADVANCED_SETTINGS to context.getString(R.string.settings_reader_display),
            Page.BRIGHTNESS to "亮度", Page.PROGRESS to "阅读进度"
        )
        val pager = if (page == Page.LAYOUT) {
            ReaderAppearancePager(context, appearanceTab, { appearanceTab = it }, ::buildAppearanceTab)
        } else null
        if (pager != null) {
            header.addView(pager.header, LayoutParams(0, dp(44), 1f))
        } else if (page == Page.TOC) {
            listOf("目录", "书签").forEachIndexed { index, name ->
                val selected = showBookmarks == (index == 1)
                header.addView(text(name, Ui.TEXT_TITLE, if (selected) palette.accentText else palette.secondary, selected).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { showBookmarks = index == 1; refresh() }
                }, LayoutParams(dp(58), dp(Ui.CONTROL_NORMAL)))
            }
            header.addView(View(context), LayoutParams(0, 1, 1f))
            header.addView(icon(R.drawable.ic_lucide_search, "查找章节") {
                showChapterSearch = !showChapterSearch
                if (!showChapterSearch) {
                    hideKeyboard()
                    chapterQuery = ""
                }
                refresh()
            }, LayoutParams(dp(44), dp(44)))
            header.addView(icon(if (tocExpanded) R.drawable.ic_lucide_chevron_down else R.drawable.ic_lucide_chevron_up,
                if (tocExpanded) "还原目录高度" else "展开目录") {
                val position = (list?.layoutManager as? LinearLayoutManager)?.findFirstVisibleItemPosition()
                tocExpanded = !tocExpanded
                refresh()
                if (position != null && position >= 0) list?.scrollToPosition(position)
            }, LayoutParams(dp(44), dp(44)))
        } else {
            if (page in detailPages) header.addView(icon(R.drawable.ic_lucide_chevron_left, context.getString(R.string.text_return), size = Ui.ICON_LARGE) { show(parentPage()) }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
            val title = if (page == Page.COMMENT_COLORS) context.getString(R.string.theme_color_comment_indicator) else titles[page].orEmpty()
            header.addView(text(title, Ui.TEXT_TITLE, bold = true), LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
            if (page == Page.FONTS) header.addView(text("＋ 导入", Ui.TEXT_CAPTION, palette.accentText).apply { gravity = Gravity.CENTER; setOnClickListener { advanced(Advanced.FONT_IMPORT) } }, LayoutParams(dp(65), dp(Ui.CONTROL_NORMAL)))
        }
        header.addView(icon(if (page == Page.TOC) R.drawable.ic_close_x else R.drawable.ic_lucide_chevron_down, "关闭面板") { show(Page.MAIN) }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        panel.addView(header)
        val screenHeight = rootView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val desired = dp(when (page) {
            Page.ADVANCED_SETTINGS -> 472
            Page.ALOUD_DETAILS -> if (BaseReadAloudService.isRun) 435 else 344
            Page.THEME, Page.BACKGROUND_DETAILS -> 256
            Page.COMMENT_COLORS -> 380
            Page.FONTS, Page.SEARCH -> 350
            Page.TOC -> if (tocExpanded) 900 else 438
            Page.LAYOUT -> 326
            Page.BRIGHTNESS -> 206
            Page.PROGRESS -> 276
            Page.SETTINGS -> 536
            else -> 320
        })
        val maxFraction = if (page == Page.TOC && tocExpanded) .96f else .8f
        val panelHeight = desired.coerceAtMost((screenHeight * maxFraction).roundToInt() - dp(90)).coerceAtLeast(dp(180))
        val bodyHeight = panelHeight - dp(Ui.CONTROL_NORMAL + 12 + if (appearance) Ui.CONTROL_NORMAL else 0)
        if (page == Page.ADVANCED_SETTINGS) {
            advancedSettingsHost.layoutParams = LayoutParams(-1, bodyHeight, 1f)
            return
        }
        val body = column().apply { setPadding(dp(Ui.INSET), 0, dp(Ui.INSET), 0) }
        content = body
        if (pager != null) {
            panel.addView(pager, LayoutParams(-1, bodyHeight, 1f))
        } else if (page == Page.SEARCH || page == Page.TOC) {
            panel.addView(body, LayoutParams(-1, bodyHeight, 1f))
        } else {
            val scroll = ScrollView(context).apply { isFillViewport = false; isVerticalScrollBarEnabled = true; addView(body) }
            if (page == Page.SETTINGS) {
                scroll.doOnLayout { it.scrollTo(0, settingsScrollY) }
                scroll.setOnScrollChangeListener { _, _, y, _, _ -> settingsScrollY = y }
            }
            panel.addView(scroll, LayoutParams(-1, bodyHeight, 1f))
        }
        when (page) {
            Page.LAYOUT -> Unit
            Page.TYPOGRAPHY -> buildTypography(body)
            Page.BRIGHTNESS -> {
                brightnessRow(body)
                switchRow(body, "跟随系统亮度", context.getPrefBoolean("brightnessAuto", true), ::setAutomaticBrightness)
                switchRow(body, "应用夜间模式", AppConfig.isNightTheme) { switchNightMode() }
            }
            Page.TURN -> buildTurning(body)
            Page.BACKGROUND -> buildBackground(body)
            Page.THEME -> buildThemes(body)
            Page.SETTINGS -> buildSettings(body)
            Page.SEARCH -> buildSearch(body)
            Page.TOC -> buildToc(body)
            Page.ALOUD -> buildAloud(body)
            Page.SCOPE -> buildScope(body)
            Page.SAVE -> buildSave(body)
            Page.AUTO -> buildAuto(body)
            Page.TOUCH -> buildTouch(body)
            Page.FONTS -> buildFonts(body)
            Page.LAYOUT_DETAILS -> buildLayoutDetails(body)
            Page.BACKGROUND_DETAILS -> buildBackgroundDetails(body)
            Page.COMMENT_COLORS -> body.addView(ReaderCommentColorPanel(context, commentColorNight) { commentColorNight = it })
            Page.THEME_LIBRARY -> buildThemeLibrary(body)
            Page.ALOUD_DETAILS -> buildAloudDetails(body)
            Page.PROGRESS -> buildProgress(body)
            Page.MAIN, Page.ADVANCED_SETTINGS -> Unit
        }
        if (appearance) {
            val footer = row().apply { setPadding(dp(Ui.INSET), 0, dp(Ui.INSET), 0) }
            footer.addView(disclosureText(if (ReadBookConfig.hasBookAppearance) "仅本书" else "默认外观", Ui.TEXT_CAPTION, dropdown = true).apply { setOnClickListener { show(Page.SCOPE) } }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)))
            footer.addView(View(context), LayoutParams(0, 1, 1f))
            footer.addView(text("恢复默认", Ui.TEXT_CAPTION, palette.secondary).apply { setOnClickListener { resetCurrentSection() } }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)))
            panel.addView(footer)
        }
    }

    private fun parentPage() = when (page) {
        Page.FONTS, Page.LAYOUT_DETAILS, Page.TYPOGRAPHY, Page.TURN, Page.BACKGROUND, Page.THEME -> Page.LAYOUT
        Page.AUTO -> Page.TURN
        Page.BACKGROUND_DETAILS -> Page.BACKGROUND
        Page.COMMENT_COLORS -> commentColorParent
        Page.THEME_LIBRARY, Page.SAVE -> Page.THEME
        Page.ALOUD_DETAILS -> Page.ALOUD
        Page.ADVANCED_SETTINGS, Page.TOUCH -> Page.SETTINGS
        Page.SCOPE -> scopeParent
        Page.PROGRESS -> Page.MAIN
        else -> lastAppearance
    }

    private fun resetCurrentSection() {
        confirm("恢复默认？", "恢复当前分类的项目默认设置。其他分类保持当前配置。") {
            val defaults = ReadMenuThemeSuite.fromPreset("默认", ReadMenuThemePreset.defaultPresets().first())
            defaults.copy(includeTypography = page == Page.LAYOUT && appearanceTab != 2 || page == Page.THEME,
                includeBackground = page == Page.BACKGROUND || page == Page.LAYOUT && appearanceTab == 2 || page == Page.THEME,
                includeTurning = page == Page.TURN || page == Page.THEME).applyToReader()
            changed(true)
        }
    }

    private fun captureUndo() {
        undoConfig = ReadBookConfig.captureAppearance()
    }

    private fun changed(rebuild: Boolean = false, flags: ArrayList<Int> = arrayListOf(1, 2, 5, 6, 9, 11)) {
        ReadBookConfig.save()
        if (5 in flags) ReadBook.callBack?.upPageAnim(true)
        postEvent(EventBus.UP_CONFIG, flags)
        if (rebuild) refresh()
    }

    private fun choiceRow(parent: LinearLayout, title: String, choices: List<String>, selected: Int, choose: (Int) -> Unit) {
        val line = row()
        line.addView(text(title), LayoutParams(0, dp(46), 1f))
        val options = row()
        Ui.segments(options, choices, selected) { if (it != selected) choose(it) }
        line.addView(options, LayoutParams(0, -2, 2f))
        parent.addView(line)
    }

    private fun buildAppearanceTab(index: Int, body: LinearLayout) {
        when (index) {
            0 -> {
                val size = ReadBookConfig.textSize
                val sizeRow = row()
                fun sizeStep(label: String, amount: Int) = icon(
                    if (amount < 0) R.drawable.ic_reader_minus else R.drawable.ic_reader_plus,
                    label, palette.text
                ) {
                    ReadBookConfig.textSize = (ReadBookConfig.textSize + amount).coerceIn(5, 70)
                    changed(true)
                }
                sizeRow.addView(sizeStep("减小字号", -1), LayoutParams(dp(44), dp(44)))
                sizeRow.addView(readerSlider("字号", size, 5, 70) {
                    ReadBookConfig.textSize = it
                    changed()
                }, LayoutParams(0, dp(46), 1f))
                sizeRow.addView(sizeStep("增大字号", 1), LayoutParams(dp(44), dp(44)))
                body.addView(sizeRow)
                actionRow(body, context.getString(R.string.text_font), currentFontName()) { show(Page.FONTS) }
                val lineSpacings = listOf(8, 13, 18)
                choiceRow(body, context.getString(R.string.line_size), listOf("紧凑", "标准", "宽松"),
                    lineSpacings.indexOf(ReadBookConfig.lineSpacingExtra)) {
                    ReadBookConfig.lineSpacingExtra = lineSpacings[it]
                    changed(true)
                }
                actionRow(body, "更多文字设置", "字重、字距、缩进") { show(Page.TYPOGRAPHY) }
                indentRow(body)
            }
            1 -> {
                slider(body, "左右边距", ReadBookConfig.paddingLeft, 0, 100) {
                    ReadBookConfig.paddingLeft = it
                    ReadBookConfig.paddingRight = it
                    changed()
                }
                slider(body, "段落间距", ReadBookConfig.paragraphSpacing, 0, 100) {
                    ReadBookConfig.paragraphSpacing = it
                    changed()
                }
                choiceRow(body, "对齐（全局）", listOf("左对齐", "两端对齐"),
                    if (context.getPrefBoolean(PreferKey.textFullJustify, true)) 1 else 0) {
                    context.putPrefBoolean(PreferKey.textFullJustify, it == 1)
                    changed(true)
                }
                actionRow(body, "页面细节", "边距、标题、页眉页脚") { show(Page.LAYOUT_DETAILS) }
                actionRow(body, "翻页设置", "动效、自动翻页") { show(Page.TURN) }
            }
            2 -> {
                val presets = listOf(
                    Triple("素白", "#F8FAF8", "#303934"), Triple("暖纸", "#F1EBDD", "#464B44"),
                    Triple("青庭", "#E7EDE5", "#47584A"), Triple("雾蓝", "#DCE5E8", "#243442"),
                    Triple("静夜", "#1E2528", "#BEC5C4")
                )
                val options = row()
                presets.forEach { (label, paper, ink) ->
                    val selected = ReadBookConfig.durConfig.curBgType() == 0 &&
                        ReadBookConfig.durConfig.curBgStr().equals(paper, true)
                    val slot = FrameLayout(context).apply {
                        contentDescription = label
                        isSelected = selected
                        isFocusable = true
                        setOnClickListener { applyReaderColors(paper, ink) }
                    }
                    slot.addView(View(context).apply {
                        background = rounded(Color.parseColor(paper), 18,
                            if (selected) palette.accentText else palette.line)
                    }, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
                    if (selected) slot.addView(icon(R.drawable.ic_lucide_check, label, Color.parseColor(ink), 17),
                        FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
                    options.addView(slot, LayoutParams(0, dp(46), 1f))
                }
                body.addView(options)
                slider(body, "背景亮度", ReadBookConfig.bgBrightness, 0, 100, { "$it%" }) {
                    ReadBookConfig.bgBrightness = it
                    changed(flags = arrayListOf(1, 3))
                }
                slider(body, context.getString(R.string.read_menu_background_saturation), ReadBookConfig.bgSaturation, 0, 100, { "$it%" }) {
                    ReadBookConfig.bgSaturation = it
                    changed(flags = arrayListOf(1, 3))
                }
                actionRow(body, "阅读背景", "纸张、图片、配色") { show(Page.BACKGROUND) }
                actionRow(body, "阅读主题", "配色与已保存的主题") { show(Page.THEME) }
            }
        }
    }

    private fun applyReaderColors(paper: String, ink: String) {
        ReadBookConfig.durConfig.setCurBg(0, paper)
        ReadBookConfig.durConfig.setCurTextColor(Color.parseColor(ink))
        ReadBookConfig.bgAlpha = 100
        ReadBookConfig.bgBrightness = 50
        ReadBookConfig.bgSaturation = 50
        changed(true)
    }

    private fun indentRow(body: LinearLayout) {
        actionRow(body, "段首空格数", "${ReadBookConfig.paragraphIndentSize} 格") {
            numberDialog("段首空格数（每格为一个汉字宽度）", ReadBookConfig.paragraphIndentSize, 0, 8) {
                ReadBookConfig.paragraphIndentSize = it
                changed(true)
            }
        }
    }

    private fun buildTypography(body: LinearLayout) {
        slider(body, "字号", ReadBookConfig.textSize, 5, 70) { ReadBookConfig.textSize = it; changed() }
        slider(body, context.getString(R.string.read_style_font_weight), BuiltInReadFonts.targetWeight(ReadBookConfig.textWeight), 300, 900) {
            ReadBookConfig.textWeight = if (it <= 400) (it - 300) / 2 else 50 + (it - 400) / 10
            ReadBookConfig.textBold = 0
            changed()
        }
        slider(body, "字间距", (ReadBookConfig.letterSpacing * 10).roundToInt(), 0, 100,
            { String.format(Locale.ROOT, "%.1f", it / 10f) }) {
            ReadBookConfig.letterSpacing = it / 10f
            changed()
        }
        slider(body, "行间距", ReadBookConfig.lineSpacingExtra, 0, 100) {
            ReadBookConfig.lineSpacingExtra = it
            changed()
        }
        slider(body, "段间距", ReadBookConfig.paragraphSpacing, 0, 100) {
            ReadBookConfig.paragraphSpacing = it
            changed()
        }
        indentRow(body)
        actionRow(body, "页面边距", "左右 ${ReadBookConfig.paddingLeft} / ${ReadBookConfig.paddingRight}") {
            show(Page.LAYOUT_DETAILS)
        }
    }

    private fun currentFontName() = if (ReadBookConfig.textFont.isBlank()) when (ReadBookConfig.systemTypeface) {
        1 -> "系统衬线"; 2 -> "系统等宽"; else -> "系统默认"
    } else ReaderFontLibrary.name(context, ReadBookConfig.textFont)

    private fun buildLayoutDetails(body: LinearLayout) {
        actionRow(body, "正文边距", "上下左右") { advanced(Advanced.BODY) }
        actionRow(body, "正文标题", "字号与间距") { advanced(Advanced.TITLE) }
        actionRow(body, "页眉", "内容与边距") { advanced(Advanced.HEADER) }
        actionRow(body, "页脚", "内容与边距") { advanced(Advanced.FOOTER) }
        actionRow(body, "系统字体选项", "默认 / 衬线 / 等宽") {
            choose("系统字体", listOf("系统默认", "系统衬线", "系统等宽")) {
                ReadBookConfig.textFont = ""; ReadBookConfig.systemTypeface = it; changed(true)
            }
        }
    }

    private fun selectReaderFont(path: String) {
        if (path.isNotBlank()) {
            runCatching { ReaderFontLibrary.typeface(context, path) }.onFailure {
                context.toastOnUi("字体不可用，请重新导入"); return
            }
        }
        ReadBookConfig.textFont = path
        ReadBookConfig.systemTypeface = 0
        changed(true)
    }

    private fun buildFonts(body: LinearLayout) {
        body.addView(text("支持 TTF / OTF · 导入后点选使用", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(27)))
        fun addFont(name: String, detail: String, path: String) {
            val selected = ReadBookConfig.textFont == path && (path.isNotBlank() || ReadBookConfig.systemTypeface == 0)
            val line = row().apply {
                setPadding(dp(11), dp(6), dp(6), dp(6))
                background = rounded(if (selected) palette.selected else palette.well, Ui.RADIUS_CONTROL, if (selected) accent else Color.TRANSPARENT)
            }
            val sample = column().apply { setOnClickListener { selectReaderFont(path) } }
            val title = text(name, Ui.TEXT_BODY).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            sample.addView(title, LayoutParams(-1, dp(24)))
            sample.addView(text(detail, Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(20)))
            line.addView(sample, LayoutParams(0, -2, 1f))
            if (managingFonts && path.isNotBlank()) {
                line.addView(text("移出", Ui.TEXT_CAPTION, palette.secondary).apply { gravity = Gravity.CENTER; setOnClickListener {
                    confirm("移出字体列表？", if (selected) "当前阅读将恢复系统默认字体；其他书籍及已存主题仍可使用这个字体。" else "其他书籍及已存主题仍可使用这个字体，可以通过恢复列表再次显示。") {
                        ReaderFontLibrary.hide(context, path)
                        if (selected) selectReaderFont("") else refresh()
                    }
                } }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
            } else line.addView(icon(R.drawable.ic_lucide_check, "选择$name", palette.accentText) { selectReaderFont(path) }.apply {
                imageAlpha = if (selected) 255 else 0
            }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
            body.addView(line, LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            if (path.isNotBlank()) scope.launch {
                val face = withContext(Dispatchers.IO) { runCatching { ReaderFontLibrary.typeface(context, path) }.getOrNull() }
                if (content === body) title.typeface = face ?: Typeface.DEFAULT
            }
        }
        addFont("系统默认", "当前项目默认主题使用的字体", "")
        scope.launch {
            val fonts = withContext(Dispatchers.IO) { ReaderFontLibrary.list(context, ReadBookConfig.textFont) }
            if (page != Page.FONTS || content !== body) return@launch
            fonts.forEach { addFont(it.name, "春夜微凉，星光落在书页间", it.path) }
            if (fonts.isEmpty()) body.addView(text("还没有导入字体，点击右上角「导入」添加。", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
            val actions = row()
            actions.addView(text("使用系统默认", Ui.TEXT_CAPTION, palette.accentText).apply { setOnClickListener { selectReaderFont("") } }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
            actions.addView(text(if (managingFonts) "完成管理" else "管理字体", Ui.TEXT_CAPTION, palette.secondary).apply { setOnClickListener { managingFonts = !managingFonts; refresh() } }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)))
            body.addView(actions)
            if (managingFonts) {
                actionRow(body, "恢复移出的字体") { ReaderFontLibrary.restoreHidden(context); refresh() }
                actionRow(body, "从文件夹选择字体") { advanced(Advanced.FONT) }
            }
        }
    }

    private fun buildTurning(body: LinearLayout) {
        val modes = listOf("覆盖" to PageAnim.coverPageAnim, "联动" to PageAnim.linkedCoverPageAnim, "平移" to PageAnim.slidePageAnim, "仿真" to PageAnim.simulationPageAnim, "滚动" to PageAnim.scrollPageAnim, "无动画" to PageAnim.noAnim)
        modes.chunked(3).forEach { values ->
            val line = row()
            values.forEach { (name, mode) ->
                val selected = (ReadBook.book?.getPageAnim() ?: ReadBookConfig.pageAnim) == mode
                val card = column().apply {
                    gravity = Gravity.CENTER
                    background = rounded(if (selected) palette.selected else palette.well, Ui.RADIUS_CONTROL, if (selected) accent else palette.line)
                    setOnClickListener { ReadBookConfig.pageAnim = mode; ReadBook.book?.setPageAnim(null); ReadBook.saveRead(); changed(true) }
                }
                card.addView(View(context).apply {
                    background = PageAnimPreviewDrawable(palette.surface, palette.secondary,
                        palette.text, accent, mode, selected, dp(1).toFloat(), dp(1).toFloat())
                }, LayoutParams(dp(Ui.CONTROL_LARGE), dp(30)).apply { topMargin = dp(4) })
                card.addView(text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION, if (selected) palette.accentText else palette.text).apply { gravity = Gravity.CENTER }, LayoutParams(-1, dp(25)))
                line.addView(card, LayoutParams(0, dp(58), 1f).apply { marginEnd = dp(8) })
            }
            body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        slider(body, "动画速度", ReadBookConfig.animationSpeed, 0, 2000, { "${it}ms" }) { ReadBookConfig.animationSpeed = it; changed(flags = arrayListOf(4)) }
        val options = row()
        options.addView(disclosureText(if (autoRunning) "自动翻页 · 运行中" else context.getString(R.string.auto_next_page), color = palette.text).apply { setOnClickListener { show(Page.AUTO) } }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        options.addView(disclosureText("按键与手势 · App 设置", Ui.TEXT_CAPTION).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setOnClickListener { callbacks.openReadingPreferences(PreferKey.volumeKeyPage) }
        }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)).apply { marginStart = dp(Ui.GAP) })
        body.addView(options)
    }

    private fun buildBackground(body: LinearLayout) {
        commentColorRow(body)
        val categories = row()
        listOf("纯色", "纸张", "图片").forEachIndexed { index, title ->
            categories.addView(text(title, Ui.TEXT_BODY, if (backgroundCategory == index) palette.accentText else palette.secondary).apply {
                gravity = Gravity.CENTER; if (backgroundCategory == index) background = rounded(palette.selected, Ui.RADIUS_CONTROL)
                setOnClickListener { backgroundCategory = index; refresh() }
            }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        }
        body.addView(categories)
        val colors = if (AppConfig.isNightTheme) listOf("墨蓝" to "#131C29", "石墨" to "#282D35", "暖灰" to "#332D27", "深绿" to "#20332B", "纯黑" to "#000000")
            else listOf("纸白" to "#F5F1E7", "暖纸" to "#EEE5D0", "青绿" to "#DCE5D4", "雾蓝" to "#DCE5E8", "纯白" to "#FFFFFF")
        val assets = if (backgroundCategory == 1) ReaderBackgrounds.paper else ReaderBackgrounds.pictures
        val entries = if (backgroundCategory == 0) colors.map { Triple(it.first, 0, it.second) } else assets.map { Triple(it.substringBeforeLast('.'), 1, it) }
        entries.chunked(3).forEach { items ->
            val line = row()
            items.forEach { (name, type, value) ->
                val selected = ReadBookConfig.durConfig.curBgType() == type && ReadBookConfig.durConfig.curBgStr().equals(value, true)
                val card = column().apply { setOnClickListener { ReadBookConfig.durConfig.setCurBg(type, value); changed(true) } }
                val preview = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = rounded(if (type == 0) Color.parseColor(value) else palette.well, 9, if (selected) accent else palette.line)
                    clipToOutline = true
                    contentDescription = name
                    if (type == 1) ImageLoader.load(context, "file:///android_asset/bg/$value".toUri()).into(this)
                    if (AppConfig.isNightTheme && type == 1) alpha = .65f
                }
                card.addView(preview, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
                card.addView(text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION, if (selected) palette.accentText else palette.secondary).apply { gravity = Gravity.CENTER; maxLines = 1 }, LayoutParams(-1, dp(23)))
                line.addView(card, LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            }
            repeat(3 - items.size) { line.addView(View(context), LayoutParams(0, 1, 1f)) }
            body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        actionRow(body, "自选图片与颜色", "更多调校") { show(Page.BACKGROUND_DETAILS) }
    }

    private fun buildBackgroundDetails(body: LinearLayout) {
        actionRow(body, "选择图片或自定义颜色") { advanced(Advanced.BACKGROUND) }
        actionRow(body, "文字颜色") { advanced(Advanced.TEXT_COLOR) }
        commentColorRow(body)
        slider(body, "透明度", ReadBookConfig.bgAlpha, 0, 100, { "$it%" }) { ReadBookConfig.bgAlpha = it; changed(flags = arrayListOf(3)) }
    }

    private fun commentColorRow(body: LinearLayout) {
        val summary = ThemeConfig.getCommentIndicatorColor(context)
            ?: context.getString(R.string.theme_color_follow_source)
        actionRow(body, context.getString(R.string.theme_comment_indicator), summary) {
            commentColorParent = page
            commentColorNight = AppConfig.isNightTheme
            show(Page.COMMENT_COLORS)
        }
    }

    private fun buildThemes(body: LinearLayout) {
        val presets = if (AppConfig.isNightTheme) listOf(Triple("静夜", "#1E2528", "#BEC5C4"), Triple("石墨", "#292E32", "#CDD3D5"), Triple("暖夜", "#322B25", "#CFC1AB"))
            else listOf(Triple("暖纸", "#F1EBDD", "#464B44"), Triple("青庭", "#E7EDE5", "#47584A"), Triple("素白", "#F8FAF8", "#303934"))
        val cards = row()
        presets.forEach { (name, bg, ink) ->
            val selected = ReadBookConfig.durConfig.curBgType() == 0 && ReadBookConfig.durConfig.curBgStr().equals(bg, true)
            val card = column().apply {
                background = rounded(palette.well, Ui.RADIUS_CONTROL, if (selected) accent else palette.line)
                clipToOutline = true
                setOnClickListener {
                    ReadBookConfig.durConfig.setCurBg(0, bg); ReadBookConfig.durConfig.setCurTextColor(Color.parseColor(ink))
                    ReadBookConfig.bgAlpha = 100; ReadBookConfig.bgBrightness = 50; ReadBookConfig.bgSaturation = 50
                    changed(true)
                }
            }
            card.addView(text("春夜\n夜色微凉\n星光落在书页", Ui.TEXT_CAPTION, Color.parseColor(ink)).apply {
                setBackgroundColor(Color.parseColor(bg)); setPadding(dp(9), dp(8), dp(9), dp(8)); setLineSpacing(dp(5).toFloat(), 1f)
            }, LayoutParams(-1, dp(64)))
            card.addView(text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION, if (selected) palette.accentText else palette.text).apply { gravity = Gravity.CENTER }, LayoutParams(-1, dp(24)))
            cards.addView(card, LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        body.addView(cards)
        actionRow(body, context.getString(R.string.read_menu_theme_mine), "${ReadMenuThemeSuiteStore.load(context).size} 个已保存") { show(Page.THEME_LIBRARY) }
        body.addView(text("颜色预设保留当前字体、字号和间距", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(24)))
    }

    private fun buildThemeLibrary(body: LinearLayout) {
        actionRow(body, "保存当前主题", "＋ 新建") { show(Page.SAVE) }
        val saved = ReadMenuThemeSuiteStore.load(context)
        if (saved.isEmpty()) note(body, "还没有保存的主题。调整好外观后，可保存为自己的阅读习惯。")
        saved.forEach { suite ->
            val line = row()
            line.addView(text(suite.name, Ui.TEXT_BODY).apply { minHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { suite.applyToReader(); changed(true) } }, LayoutParams(0, -2, 1f))
            line.addView(text("•••", Ui.TEXT_BODY, palette.secondary).apply { gravity = Gravity.CENTER; contentDescription = "管理${suite.name}"; setOnClickListener { manageTheme(suite) } }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
            body.addView(line)
        }
    }

    private fun buildScope(body: LinearLayout) {
        note(body, "为本书单独保存字体、间距、背景和翻页方式；设为默认时，其他书籍已有的独立外观会保留。")
        button(body, "${if (ReadBookConfig.hasBookAppearance) "✓ " else ""}仅对本书生效") { ReadBookConfig.useBookAppearance(); changed(true) }
        button(body, "${if (!ReadBookConfig.hasBookAppearance) "✓ " else ""}设为默认阅读外观") { ReadBookConfig.useDefaultAppearance(promoteCurrent = true); changed(true) }
        addDivider(body)
        actionRow(body, "本书恢复为默认外观") {
            confirm("恢复默认外观？", "只清除本书的独立外观，保留全局默认配置。") { ReadBookConfig.useDefaultAppearance(); changed(true) }
        }
        note(body, "当前配置\n${ReadBookConfig.textSize} 号字 · 行间距 ${ReadBookConfig.lineSpacingExtra} · 段间距 ${ReadBookConfig.paragraphSpacing}")
        actionRow(body, "撤销本次菜单中的外观调整") {
            undoConfig?.let {
                ReadBookConfig.restoreAppearance(it)
                changed(true)
            }
        }
        button(body, "完成", true) { show(scopeParent) }
    }

    private fun buildSave(body: LinearLayout) {
        note(body, "${ReadBookConfig.textSize} 号字 · 行间距 ${ReadBookConfig.lineSpacingExtra} · 段间距 ${ReadBookConfig.paragraphSpacing}\n保存当前实际配置，之后可重命名、复制或导出。")
        section(body, context.getString(R.string.read_menu_theme_save_name))
        saveName = input("例如：午后阅读", context.getString(R.string.read_menu_theme_default_name, ReadMenuThemeSuiteStore.load(context).size + 1))
        body.addView(saveName, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
        switchRow(body, "包含字体与排版", saveTypography) { saveTypography = it }
        switchRow(body, "包含背景与文字颜色", saveBackground) { saveBackground = it }
        switchRow(body, "包含翻页偏好", saveTurning) { saveTurning = it }
        button(body, "保存主题", true) {
            val name = saveName?.text?.toString()?.trim().orEmpty()
            if (name.isBlank() || name.length > 40) { saveName?.error = "请输入 1 至 40 个字符"; return@button }
            if (!saveTypography && !saveBackground && !saveTurning) { context.toastOnUi("至少选择一类配置"); return@button }
            val suite = ReadMenuThemeSuite.captureCurrent(name).copy(includeTypography = saveTypography, includeBackground = saveBackground, includeTurning = saveTurning)
            ReadMenuThemeSuiteStore.save(context, suite)
            context.toastOnUi(context.getString(R.string.read_menu_theme_saved, name))
            show(Page.THEME)
        }
    }

    private fun manageTheme(suite: ReadMenuThemeSuite) {
        choose(suite.name, listOf("应用", "重命名", "复制", "导出分享", "删除")) { index ->
            when (index) {
                0 -> { suite.applyToReader(); changed(true) }
                1 -> {
                    val name = input(context.getString(R.string.read_menu_theme_save_name), suite.name)
                    val dialog = AlertDialog.Builder(context).setTitle(context.getString(R.string.read_menu_theme_rename)).setView(name).setPositiveButton("保存", null).setNegativeButton("取消", null).create()
                    dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = name.text.toString().trim()
                        if (value.isEmpty() || value.length > 40) name.error = "请输入 1 至 40 个字符" else {
                            ReadMenuThemeSuiteStore.rename(context, suite, value); dialog.dismiss(); refresh()
                        }
                    } }
                    dialog.show()
                    Ui.styleDialog(dialog)
                }
                2 -> { ReadMenuThemeSuiteStore.save(context, suite.copy(name = "${suite.name} 副本", createdAt = System.currentTimeMillis())); refresh() }
                3 -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "application/json"; putExtra(Intent.EXTRA_TEXT, GSON.toJson(suite)); putExtra(Intent.EXTRA_SUBJECT, suite.name) }, "导出阅读主题"))
                4 -> confirm("删除主题？", suite.name) { ReadMenuThemeSuiteStore.delete(context, suite); refresh() }
            }
        }
    }

    private fun buildSettings(body: LinearLayout) {
        val menu = callbacks.prepareReaderActions()
        val actions = menu?.let { settingsActions(body, it) }.orEmpty()
        var firstGroup = true
        fun group(title: Int, controls: (() -> Unit)? = null) {
            val items = actions[title].orEmpty()
            if (items.isEmpty() && controls == null) return
            if (!firstGroup) addDivider(body, margin = 6)
            firstGroup = false
            val heading = text(context.getString(title), Ui.TEXT_CAPTION, palette.secondary, bold = true)
            ViewCompat.setAccessibilityHeading(heading, true)
            body.addView(heading, LayoutParams(-1, dp(30)))
            controls?.invoke()
            if (menu != null) items.forEach { settingsActionRow(body, menu, it) }
        }

        group(R.string.reader_settings_book) {
            val scope = if (ReadBookConfig.hasBookAppearance) R.string.settings_reader_scope_book
                else R.string.settings_reader_scope_default
            actionRow(body, context.getString(R.string.settings_reader_scope), context.getString(scope)) { show(Page.SCOPE) }
        }
        group(R.string.reader_settings_content)
        group(R.string.reader_settings_source)
        group(R.string.reader_settings_sync)
        group(R.string.reader_settings_screen) {
            screenChoice(body, context.getString(R.string.screen_direction), PreferKey.screenOrientation,
                R.array.screen_direction_title, R.array.screen_direction_value) {
                (callbacks as? BaseReadBookActivity)?.setOrientation()
            }
            screenChoice(body, context.getString(R.string.settings_screen_timeout), PreferKey.keepLight,
                R.array.screen_time_out, R.array.screen_time_out_value) { postEvent(PreferKey.keepLight, true) }
            switchRow(body, context.getString(R.string.pt_hide_status_bar), ReadBookConfig.hideStatusBar) {
                context.putPrefBoolean(PreferKey.hideStatusBar, it)
                ReadBookConfig.hideStatusBar = it
                changed(flags = arrayListOf(0, 2, 5))
            }
            actionRow(body, context.getString(R.string.settings_area), "左右手与自定义") { show(Page.TOUCH) }
            actionRow(body, context.getString(R.string.settings_reader_display),
                context.getString(R.string.settings_display_hint)) { show(Page.ADVANCED_SETTINGS) }
        }
        group(R.string.reader_settings_support) {
            actionRow(body, context.getString(R.string.settings_reader),
                context.getString(R.string.settings_app_link)) { callbacks.openReadingPreferences(null) }
            actionRow(body, context.getString(R.string.settings_manage_replace), "全部书籍") { advanced(Advanced.REPLACE) }
        }
    }

    private fun screenChoice(
        body: LinearLayout, label: String, key: String,
        labelsRes: Int, valuesRes: Int, onChange: () -> Unit
    ) {
        val labels = resources.getStringArray(labelsRes)
        val values = resources.getStringArray(valuesRes)
        val index = values.indexOf(context.getPrefString(key, "0")).coerceAtLeast(0)
        actionRow(body, label, labels[index]) {
            choose(label, labels.toList()) {
                context.putPrefString(key, values[it])
                onChange()
                refresh()
            }
        }
    }

    private fun buildAloud(body: LinearLayout) {
        val playing = BaseReadAloudService.isRun && !BaseReadAloudService.pause
        body.addView(text("${if (playing) "正在朗读" else "准备朗读"} · ${ReadBook.book?.name.orEmpty()}", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(28)))
        body.addView(text(ReadBook.curTextChapter?.title.orEmpty(), Ui.TEXT_TITLE).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(6), 0, dp(12)) })
        val controls = row()
        val buttons = listOf(Triple("停止", R.drawable.ic_stop_black_24dp, { ReadAloud.stop(context) }), Triple("上段", R.drawable.ic_skip_previous, { ReadAloud.prevParagraph(context) }), Triple(if (playing) "暂停" else "播放", if (playing) R.drawable.ic_pause_24dp else R.drawable.ic_play_24dp, { callbacks.onClickReadAloud() }), Triple("下段", R.drawable.ic_skip_next, { ReadAloud.nextParagraph(context) }))
        buttons.forEachIndexed { index, (name, res, action) ->
            controls.addView(icon(res, name, if (index == 2) Color.WHITE else palette.secondary) {
                action(); postDelayed({ if (page == Page.ALOUD) refresh() }, 250)
            }.apply {
                background = rounded(if (index == 2) accent else palette.well)
            }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f).apply { marginEnd = dp(8) })
        }
        body.addView(controls)
        actionRow(body, "朗读声音", "语音设置") { advanced(Advanced.VOICE) }
        val rateRow = row()
        fun rateText(value: Int) = String.format(Locale.ROOT, "%.1f×", (value + 5) / 10f)
        val rate = AppConfig.ttsSpeechRate.coerceIn(0, 45)
        val value = text(rateText(rate), Ui.TEXT_CAPTION, palette.secondary).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val seek = readerSlider(context.getString(R.string.read_aloud_speed), rate, 0, 45, preview = { value.text = rateText(it) }, commitOnly = true) {
            setSpeechRate(it)
        }
        fun step(delta: Int) = text(if (delta < 0) "−" else "＋", Ui.TEXT_TITLE).apply {
            contentDescription = context.getString(if (delta < 0) R.string.tts_speech_reduce else R.string.tts_speech_add)
            gravity = Gravity.CENTER
            isFocusable = true
            setOnClickListener {
                val next = (seek.progress + delta).coerceIn(0, seek.max)
                if (next != seek.progress) {
                    seek.progress = next
                    value.text = rateText(next)
                    setSpeechRate(next)
                }
            }
        }
        rateRow.addView(text("语速"))
        rateRow.addView(step(-1), LayoutParams(dp(44), dp(44)))
        rateRow.addView(seek, LayoutParams(0, dp(44), 1f))
        rateRow.addView(step(1), LayoutParams(dp(44), dp(44)))
        rateRow.addView(value, LayoutParams(dp(46), dp(44)))
        body.addView(rateRow)
        actionRow(body, "朗读设置", "定时 · 高亮 · 章节") { show(Page.ALOUD_DETAILS) }
    }

    private fun setSpeechRate(rate: Int) {
        AppConfig.ttsFlowSys = false
        AppConfig.ttsSpeechRate = rate
        ReadAloud.upTtsSpeechRate(context)
    }

    private fun timerLabel(minutes: Int) = if (minutes > 0) "$minutes 分钟" else "关闭"

    private fun selectTimer(title: String, current: Int, onSelected: (Int) -> Unit) {
        val minutes = listOf(0, 5, 10, 15, 30, 60, 90, 180)
        choose(title, minutes.map(::timerLabel) + "自定义分钟数") { index ->
            if (index in minutes.indices) onSelected(minutes[index])
            else numberDialog(title, current.coerceIn(0, 180), 0, 180, onSelected)
        }
    }

    fun updateAloudTimer(minutes: Int) {
        timerValue?.text = timerLabel(minutes)
    }

    private fun buildAloudDetails(body: LinearLayout) {
        switchRow(body, "语速跟随系统", AppConfig.ttsFlowSys) { AppConfig.ttsFlowSys = it; ReadAloud.upTtsSpeechRate(context) }
        switchRow(body, "高亮正在朗读的段落", AppConfig.readAloudHighlight) {
            AppConfig.readAloudHighlight = it
            ReadBook.curTextChapter?.let { chapter ->
                val pageIndex = ReadBook.durPageIndex
                chapter.getPage(pageIndex)?.upPageAloudSpan(ReadBook.durChapterPos - chapter.getReadLength(pageIndex))
            }
            postEvent(EventBus.UP_CONFIG, arrayListOf(6, 9, 11))
        }
        if (BaseReadAloudService.isRun) {
            timerValue = actionRow(body, "本次定时停止", timerLabel(BaseReadAloudService.timeMinute)) {
                selectTimer("本次定时停止", BaseReadAloudService.timeMinute) {
                    ReadAloud.setTimer(context, it)
                    updateAloudTimer(it)
                }
            }
        }
        actionRow(body, "默认朗读定时", timerLabel(AppConfig.ttsTimer)) {
            selectTimer("默认朗读定时", AppConfig.ttsTimer) {
                AppConfig.ttsTimer = it
                refresh()
            }
        }
        actionRow(body, "上一章") { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }
        actionRow(body, "下一章") { ReadBook.moveToNextChapter(true) }
        if (BaseReadAloudService.isRun) {
            actionRow(body, "转到后台朗读", "退出阅读页") { dismissMenu { callbacks.finishReading() } }
        }
        note(body, "默认定时在下次启动朗读时生效。关闭阅读菜单不会停止朗读。")
    }

    private fun buildAuto(body: LinearLayout) {
        val modeRow = row()
        listOf(context.getString(R.string.auto_read_mode_timed) to ReadBookConfig.AUTO_READ_MODE_TIMED,
            context.getString(R.string.auto_read_mode_scroll) to ReadBookConfig.AUTO_READ_MODE_SCROLL).forEach { (name, mode) ->
            modeRow.addView(text(name, Ui.TEXT_BODY, if (ReadBookConfig.autoReadMode == mode) palette.accentText else palette.secondary).apply {
                gravity = Gravity.CENTER; background = rounded(if (ReadBookConfig.autoReadMode == mode) palette.selected else palette.well)
                setOnClickListener { ReadBookConfig.autoReadMode = mode; callbacks.updateAutoPageConfig(false); refresh() }
            }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f).apply { marginEnd = dp(8) })
        }
        body.addView(modeRow)
        section(body, if (ReadBookConfig.autoReadMode == ReadBookConfig.AUTO_READ_MODE_TIMED) "翻页间隔" else "滚动一屏用时")
        val speedLabel = if (ReadBookConfig.autoReadMode == ReadBookConfig.AUTO_READ_MODE_TIMED)
            R.string.auto_page_interval else R.string.auto_page_speed
        slider(body, context.getString(speedLabel), ReadBookConfig.autoReadSpeed, 1, 120, { "${it}s" }) { ReadBookConfig.autoReadSpeed = it; callbacks.updateAutoPageConfig(false) }
        val presets = row()
        listOf(10, 15, 30).forEach { seconds -> presets.addView(text("$seconds 秒", Ui.TEXT_BODY, palette.accentText).apply { gravity = Gravity.CENTER; minimumHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { ReadBookConfig.autoReadSpeed = seconds; callbacks.updateAutoPageConfig(false); refresh() } }, LayoutParams(0, -2, 1f)) }
        body.addView(presets)
        val stopMinutes = context.getPrefInt(AUTO_STOP_MINUTES)
        actionRow(body, "定时停止", if (stopMinutes == 0) "不限时" else "$stopMinutes 分钟") {
            val values = listOf(0, 15, 30, 60, 90)
            choose("自动阅读定时停止", values.map { if (it == 0) "不限时" else "$it 分钟" }) { context.putPrefInt(AUTO_STOP_MINUTES, values[it]); callbacks.updateAutoPageConfig(true); refresh() }
        }
        actionRow(body, context.getString(R.string.book_page_anim)) {
            callbacks.prepareReaderActions()?.performIdentifierAction(R.id.menu_page_anim, 0)
        }
        note(body, "打开阅读菜单时自动暂停，关闭后继续。点击正文可打开控制面板，随时停止自动阅读。")
        button(body, if (autoRunning) context.getString(R.string.auto_next_page_stop) else "开始自动翻页", true) { dismissMenu { callbacks.autoPage() } }
    }

    private fun buildTouch(body: LinearLayout) {
        note(body, if (touchTrial) "试用模式：点击区域仅提示动作，不修改阅读进度。" else "选择持握习惯，点击任意区域可修改动作。至少保留一个菜单入口；全部移除时会自动恢复中央菜单。")
        val presets = row()
        listOf("右手习惯", "左手习惯", "自定义").forEachIndexed { index, name ->
            presets.addView(text(name, Ui.TEXT_BODY, palette.accentText).apply {
                gravity = Gravity.CENTER; minHeight = dp(Ui.CONTROL_NORMAL)
                setOnClickListener {
                    touchTrial = false
                    if (index < 2) {
                        touchKeys.forEachIndexed { i, key -> context.putPrefInt(key, if (i == 4) 0 else if ((index == 0 && i % 3 == 0) || (index == 1 && i % 3 == 2)) 2 else 1) }
                        AppConfig.detectClickArea()
                        postEvent(EventBus.UP_CONFIG, arrayListOf(12))
                    }
                    refresh()
                }
            }, LayoutParams(0, -2, 1f))
        }
        body.addView(presets)
        val actions = listOf("打开菜单", "下一页", "上一页", "下一章", "上一章", "朗读上一段", "朗读下一段", "添加书签", "编辑内容", "切换净化", "目录", "全文搜索", "同步进度", "朗读暂停 / 继续")
        touchKeys.chunked(3).forEachIndexed { rowIndex, keys ->
            val line = row()
            keys.forEachIndexed { colIndex, key ->
                val index = rowIndex * 3 + colIndex
                val value = context.getPrefInt(key, listOf(2, 2, 1, 2, 0, 1, 2, 1, 1)[index])
                val label = actions.getOrElse(value) { "无操作" }
                line.addView(text(label, Ui.TEXT_CAPTION, if (value == 0) palette.accentText else palette.secondary).apply {
                    gravity = Gravity.CENTER; background = rounded(if (value == 0) palette.selected else palette.well, Ui.RADIUS_CONTROL, palette.line)
                    setOnClickListener {
                        if (touchTrial) context.toastOnUi(label) else choose("选择点击动作", actions + "无操作") {
                            context.putPrefInt(key, if (it == actions.size) -1 else it); AppConfig.detectClickArea(); postEvent(EventBus.UP_CONFIG, arrayListOf(12)); refresh()
                        }
                    }
                }, LayoutParams(0, dp(74), 1f).apply { marginEnd = dp(5) })
            }
            body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(5) })
        }
        button(body, if (touchTrial) "结束试用" else "试一试点击区域", true) { touchTrial = !touchTrial; refresh() }
    }

    private fun input(hint: String, value: String = "") = EditText(context).apply {
        setText(value); this.hint = hint; isSingleLine = true; textSize = Ui.TEXT_BODY.toFloat()
        setTextColor(palette.text); setHintTextColor(palette.secondary)
        background = rounded(palette.well, Ui.RADIUS_CONTROL, palette.line)
        setPadding(dp(13), 0, dp(13), 0)
    }
    private fun hideKeyboard() { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(windowToken, 0); clearFocus() }
    private fun choose(title: String, items: List<String>, action: (Int) -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setItems(items.toTypedArray()) { _, index -> action(index) }.setNegativeButton("取消", null).show().also(Ui::styleDialog)
    }
    private fun confirm(title: String, message: String, action: () -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setMessage(message).setPositiveButton("确定") { _, _ -> action() }.setNegativeButton("取消", null).show().also(Ui::styleDialog)
    }
    private fun numberDialog(title: String, value: Int, min: Int, max: Int, action: (Int) -> Unit) {
        val field = input("$min - $max", "$value").apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val dialog = AlertDialog.Builder(context).setTitle(title).setView(field).setPositiveButton("确定", null).setNegativeButton("取消", null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val number = field.text.toString().toIntOrNull()
            if (number == null || number !in min..max) field.error = "请输入 $min 至 $max" else { action(number); dialog.dismiss() }
        } }
        dialog.show()
        Ui.styleDialog(dialog)
    }

    private fun createList(parent: LinearLayout) {
        val adapter = RowsAdapter()
        val recycler = if (page == Page.TOC) {
            FastScrollRecyclerView(context).apply {
                id = View.generateViewId()
                setFastScrollEnabled(true)
                setHideScrollbar(true)
                setHandleColor(palette.accentText)
                setBubbleVisible(false)
            }
        } else RecyclerView(context)
        recycler.layoutManager = LinearLayoutManager(context)
        recycler.adapter = adapter
        recycler.itemAnimator = null
        // Keep the fast scroller inside the list bounds when the sheet is resized.
        val container = FrameLayout(context)
        container.addView(recycler, FrameLayout.LayoutParams(-1, -1))
        parent.addView(container, LayoutParams(-1, 0, 1f))
        list = recycler
        listAdapter = adapter
    }

    private data class Entry(
        val title: String,
        val detail: CharSequence = "",
        val selected: Boolean = false,
        val download: BookChapter? = null,
        val onClick: () -> Unit
    )
    private inner class RowsAdapter : RecyclerView.Adapter<RowsAdapter.Holder>() {
        var entries = emptyList<Entry>()
            set(value) { field = value; notifyDataSetChanged() }
        inner class Holder(
            val root: LinearLayout, val title: TextView, val detail: TextView, val download: ImageView?
        ) : RecyclerView.ViewHolder(root)
        override fun getItemCount() = entries.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val compact = page == Page.TOC && !showBookmarks
            val root = (if (compact) row() else column()).apply {
                setPadding(dp(10), dp(if (compact) 8 else 13), dp(10), dp(if (compact) 8 else 13))
                minimumHeight = dp(46)
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            val title = text("", Ui.TEXT_BODY)
            val detail = text("", Ui.TEXT_CAPTION, palette.secondary).apply {
                setLineSpacing(dp(if (compact) 0 else 4).toFloat(), 1.1f)
                setPadding(if (compact) dp(8) else 0, dp(if (compact) 0 else 8), 0, 0)
            }
            root.addView(title, if (compact) LayoutParams(0, -2, 1f) else LayoutParams(-1, -2))
            root.addView(detail)
            val download = if (compact && !ReadBook.isLocalBook) {
                icon(R.drawable.ic_lucide_download, context.getString(R.string.read_menu_download_chapter))
                    .also { root.addView(it, LayoutParams(dp(40), dp(40))) }
            } else null
            return Holder(root, title, detail, download)
        }
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = entries[position]
            holder.title.text = entry.title
            holder.title.setTextColor(if (entry.selected) palette.accentText else palette.text)
            holder.detail.text = entry.detail; holder.detail.isVisible = entry.detail.isNotEmpty()
            holder.detail.setTextColor(if (entry.selected) palette.accentText else palette.secondary)
            holder.root.background = if (entry.selected) rounded(palette.selected, Ui.RADIUS_CONTROL) else null
            holder.download?.apply {
                isVisible = entry.download != null
                setOnClickListener(null)
                entry.download?.let { chapter -> setOnClickListener { cacheChapter(chapter) } }
            }
            holder.root.setOnClickListener { entry.onClick() }
        }
    }

    private fun buildSearch(body: LinearLayout) {
        val field = input("搜索已缓存的章节", query).apply { imeOptions = EditorInfo.IME_ACTION_SEARCH }
        val searchLine = row()
        searchLine.addView(field, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        searchLine.addView(icon(R.drawable.ic_lucide_search, "开始搜索", palette.accentText) { query = field.text.toString(); startSearch() }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        body.addView(searchLine)
        field.setOnEditorActionListener { _, actionId, _ -> if (actionId == EditorInfo.IME_ACTION_SEARCH) { query = field.text.toString(); startSearch(); true } else false }
        field.doAfterTextChanged {
            query = it?.toString().orEmpty()
            dataJob?.cancel()
            searchResults = emptyList()
            searchMessage = "点击搜索或键盘搜索键查看结果"
            searchCount?.text = searchMessage
            renderSearchResults()
        }
        val filters = row()
        filters.addView(text(if (regexSearch) "✓ 正则表达式" else "正则表达式", Ui.TEXT_CAPTION, palette.secondary).apply { minHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { regexSearch = !regexSearch; startSearch() } }, LayoutParams(0, -2, 1f))
        val ranges = ContentSearchRange.entries
        filters.addView(disclosureText(context.getString(ContentSearchRange.saved(context).label), Ui.TEXT_CAPTION, dropdown = true).apply {
            setOnClickListener { choose("搜索范围", ranges.map { context.getString(it.label) }) { index ->
                ranges[index].remember(context)
                if (query.isBlank()) refresh() else startSearch()
            } }
        })
        body.addView(filters)
        searchCount = text(searchMessage, Ui.TEXT_CAPTION, palette.secondary)
        body.addView(searchCount, LayoutParams(-1, dp(31)))
        createList(body)
        renderSearchResults()
        if (searchOrigin?.first == ReadBook.book?.bookUrl) button(body, "返回搜索前的阅读位置") {
            searchOrigin?.let { origin -> dismissMenu { callbacks.returnFromInlineSearch(origin.second, origin.third) } }
        }
    }

    private fun startSearch() {
        hideKeyboard()
        val book = ReadBook.book ?: return
        dataJob?.cancel()
        val term = query.trim()
        if (term.isEmpty()) { searchResults = emptyList(); searchMessage = "输入关键词，搜索已缓存的章节"; refresh(); return }
        val expression = runCatching { if (regexSearch) Regex(term) else null }.getOrElse { searchResults = emptyList(); searchMessage = "正则表达式无效：${it.message}"; refresh(); return }
        if (searchOrigin == null) searchOrigin = Triple(book.bookUrl, ReadBook.durChapterIndex, ReadBook.durChapterPos)
        val chapterIndex = ReadBook.durChapterIndex
        val range = ContentSearchRange.saved(context)
        val offset = ReadBook.durChapterPos
        val regex = regexSearch
        dataJob?.cancel()
        searchResults = emptyList(); searchMessage = "正在搜索已缓存的章节…"; refresh()
        dataJob = scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val result = arrayListOf<SearchResult>()
                    val processor = ContentProcessor.get(book.name, book.origin)
                    range.chapters(appDb.bookChapterDao.getChapterList(book.bookUrl), chapterIndex).forEach { chapter ->
                        ensureActive()
                        if (chapter.isVolume || !BookHelp.hasContent(book, chapter)) return@forEach
                        val raw = BookHelp.getContent(book, chapter) ?: return@forEach
                        val value = processor.getContent(book, chapter, raw, useReplace = book.getUseReplaceRule()).toString()
                        val matches = ReaderSearchMatches.find(value, term, expression).withIndex().toList()
                        val sorted = if (range == ContentSearchRange.BEFORE) matches.asReversed() else matches
                        sorted.forEach matchLoop@{ (localIndex, match) ->
                            if (!range.includes(chapter.index, chapterIndex, match.first, offset)) return@matchLoop
                            ensureActive()
                            if (result.size < 5000) {
                                val start = (match.first - 35).coerceAtLeast(0)
                                val end = (match.last + 71).coerceAtMost(value.length)
                                result.add(SearchResult(resultCount = result.size, resultCountWithinChapter = localIndex, resultText = value.substring(start, end).replace('\n', ' '), chapterTitle = chapter.title, query = term, chapterIndex = chapter.index, queryIndexInResult = match.first - start, queryIndexInChapter = match.first, isRegex = regex))
                            }
                        }
                    }
                    result.toList()
                }
            }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                searchResults = it
                searchMessage = if (it.isEmpty()) "已缓存章节中未找到匹配内容" else "${if (it.size >= 5000) "前 " else ""}${it.size} 处匹配 · ${it.map { result -> result.chapterIndex }.distinct().size} 章"
                if (page == Page.SEARCH) refresh()
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) { searchMessage = "搜索失败，可重试：${it.localizedMessage.orEmpty()}"; searchCount?.text = searchMessage } }
        }
    }

    private fun renderSearchResults() {
        listAdapter?.entries = searchResults.mapIndexed { index, result ->
            val value = SpannableString(result.resultText)
            val start = result.queryIndexInResult.coerceIn(0, value.length)
            val length = if (result.isRegex) runCatching { Regex(result.query).find(value, start)?.value?.length ?: 0 }.getOrDefault(0) else result.query.length
            val end = (start + length).coerceAtMost(value.length)
            if (end > start) {
                value.setSpan(ForegroundColorSpan(palette.accentText), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                value.setSpan(BackgroundColorSpan(palette.selected), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            Entry(result.chapterTitle, value, result.chapterIndex == ReadBook.durChapterIndex) { callbacks.openInlineSearchResult(result, searchResults, index) }
        }
    }

    private fun buildToc(body: LinearLayout) {
        if (showChapterSearch) {
            val filter = input("查找章节名称或序号", chapterQuery)
            body.addView(filter, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
            filter.setSelection(filter.length())
            filter.doAfterTextChanged { chapterQuery = it?.toString().orEmpty(); renderChapters() }
        }
        val meta = row()
        chapterCount = text("", Ui.TEXT_CAPTION, palette.secondary).also {
            meta.addView(it, LayoutParams(0, dp(40), 1f))
        }
        if (!showBookmarks) meta.addView(disclosureText(if (reverseChapters) "倒序" else "正序", Ui.TEXT_CAPTION, dropdown = true).apply {
            setOnClickListener {
                reverseChapters = !reverseChapters
                renderChapters()
                list?.scrollToPosition(0)
                text = if (reverseChapters) "倒序" else "正序"
            }
        })
        body.addView(meta)
        createList(body)
        val tools = row()
        tools.addView(text("定位当前", Ui.TEXT_BODY, palette.accentText).apply {
            setOnClickListener { locateCurrentChapter() }
        }, LayoutParams(0, dp(46), 1f))
        tools.addView(icon(R.drawable.ic_lucide_more_horizontal, "打开完整目录和书签") {
            dismissMenu { callbacks.openChapterList() }
        }, LayoutParams(dp(44), dp(46)))
        val offerCache = !showBookmarks && !ReadBook.isLocalBook
        tools.addView(text(if (offerCache) "批量缓存" else "添加书签").apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setOnClickListener {
                val reader = callbacks as? ReadBookActivity ?: return@setOnClickListener
                if (offerCache) reader.showDownloadDialog() else reader.addBookmark()
            }
        }, LayoutParams(0, dp(46), 1f))
        body.addView(tools)
        renderChapters()
    }

    private fun locateCurrentChapter() {
        hideKeyboard()
        showBookmarks = false
        showChapterSearch = false
        chapterQuery = ""
        collapsedVolumes.clear()
        refresh()
        val values = if (reverseChapters) chapters.reversed() else chapters
        val target = values.indexOfFirst { it.index == ReadBook.durChapterIndex }
        if (target >= 0) (list?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(target, dp(46))
    }

    private fun loadChapters() {
        val book = ReadBook.book ?: return
        dataJob = scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val values = appDb.bookChapterDao.getChapterList(book.bookUrl)
                Triple(values, values.filter { !it.isVolume && BookHelp.hasContent(book, it) }.map { it.index }.toSet(), appDb.bookmarkDao.getByBook(book.name, book.author))
            } }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                chapters = it.first; cachedChapters = it.second; bookmarks = it.third
                if (page == Page.TOC) {
                    if (locateChapterAfterLoad) {
                        locateChapterAfterLoad = false
                        if (showChapterSearch || showBookmarks) refresh() else locateCurrentChapter()
                    } else refresh()
                }
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) context.toastOnUi("目录加载失败，请重试") }
        }
    }

    private fun cacheChapter(chapter: BookChapter) {
        val book = ReadBook.book ?: return
        val index = chapter.index
        if (book.bookUrl != chapter.bookUrl || index in cachedChapters || !downloadingChapters.add(index)) return
        renderChapters()
        scope.launch {
            try {
                ReadBook.loadContentAwait(index, upContent = false)
                val cached = withContext(Dispatchers.IO) { BookHelp.hasContent(book, chapter) }
                if (cached && currentBookUrl == book.bookUrl) cachedChapters = cachedChapters + index
            } finally {
                if (currentBookUrl == book.bookUrl) {
                    downloadingChapters.remove(index)
                    if (page == Page.TOC && isAttachedToWindow) renderChapters()
                }
            }
        }
    }

    private fun renderChapters() {
        chapterCount?.text = when {
            showBookmarks && bookmarks.isEmpty() -> context.getString(R.string.read_menu_bookmark_empty)
            showBookmarks -> "共 ${bookmarks.size} 个书签"
            else -> "共 ${chapters.count { !it.isVolume }} 章 · 已缓存 ${cachedChapters.size} 章"
        }
        listAdapter?.entries = if (showBookmarks) {
            bookmarks.filter { chapterQuery.isBlank() || it.chapterName.contains(chapterQuery, true) }.map { bookmark ->
                Entry(bookmark.chapterName, bookmark.bookText) { dismissMenu { ReadBook.openChapter(bookmark.chapterIndex, bookmark.chapterPos) } }
            }
        } else {
            var folded = false
            val values = chapters.filter { chapter ->
                if (chapter.isVolume) folded = chapter.index in collapsedVolumes
                if (chapterQuery.isBlank()) chapter.isVolume || !folded
                else chapter.title.contains(chapterQuery, true) || (chapter.index + 1).toString() == chapterQuery
            }
            (if (reverseChapters) values.reversed() else values).map { chapter ->
                val current = chapter.index == ReadBook.durChapterIndex
                if (chapter.isVolume) Entry(chapter.title, if (chapter.index in collapsedVolumes) "展开" else "收起") {
                    if (!collapsedVolumes.add(chapter.index)) collapsedVolumes.remove(chapter.index)
                    renderChapters()
                } else {
                    val cached = chapter.index in cachedChapters
                    val downloading = chapter.index in downloadingChapters
                    val status = when {
                        downloading -> context.getString(R.string.downloading)
                        current -> "正在阅读"
                        cached -> "已缓存"
                        else -> "未缓存"
                    }
                    val download = chapter.takeUnless { ReadBook.isLocalBook || cached || downloading }
                    Entry(chapterRowTitle(chapter), status, current, download) {
                        dismissMenu { callbacks.skipToChapter(chapter.index) }
                    }
                }
            }
        }
    }

    private fun chapterRowTitle(chapter: BookChapter): String {
        val ordinal = chapter.index + 1
        val title = chapter.title.trim()
        val prefix = context.getString(R.string.reader_chapter_number, ordinal)
        return if (title.startsWith(prefix) || title.startsWith(prefix.replace(" ", ""))) title
        else "$ordinal  $title"
    }

    companion object {
        const val AUTO_STOP_MINUTES = "readerAutoStopMinutes"
        private val appearancePages = listOf(Page.LAYOUT, Page.TURN, Page.BACKGROUND, Page.THEME)
        private val detailPages = listOf(Page.SCOPE, Page.SAVE, Page.AUTO, Page.TOUCH, Page.FONTS, Page.LAYOUT_DETAILS, Page.BACKGROUND_DETAILS, Page.COMMENT_COLORS, Page.THEME_LIBRARY, Page.ALOUD_DETAILS, Page.ADVANCED_SETTINGS, Page.PROGRESS, Page.TYPOGRAPHY, Page.TURN, Page.BACKGROUND, Page.THEME)
        private val touchKeys = listOf(PreferKey.clickActionTL, PreferKey.clickActionTC, PreferKey.clickActionTR, PreferKey.clickActionML, PreferKey.clickActionMC, PreferKey.clickActionMR, PreferKey.clickActionBL, PreferKey.clickActionBC, PreferKey.clickActionBR)
    }
}

internal object ReaderSearchMatches {
    fun find(content: String, query: String, regex: Regex? = null): Sequence<IntRange> = sequence {
        if (query.isEmpty()) return@sequence
        if (regex != null) {
            regex.findAll(content).filter { it.value.isNotEmpty() }.take(5000).forEach { yield(it.range) }
        } else {
            var start = 0
            var count = 0
            while (start < content.length && count < 5000) {
                val index = content.indexOf(query, start)
                if (index < 0) break
                yield(index until index + query.length)
                start = index + query.length
                count++
            }
        }
    }
}

internal object ReaderBackgrounds {
    val paper = listOf(
        "素白宣纸.jpg", "暖黄宣纸.png", "羊皮纸4.jpg", "新羊皮纸.jpg", "边彩画布.jpg",
        "山水墨影.jpg", "羊皮纸1.jpg", "羊皮纸2.jpg", "羊皮纸3.jpg"
    )
    val pictures = listOf(
        "午后沙滩.jpg", "宁静夜色.jpg", "护眼漫绿.jpg", "清新时光.jpg", "山水画.jpg",
        "明媚倾城.jpg", "深宫魅影.jpg"
    )
}
