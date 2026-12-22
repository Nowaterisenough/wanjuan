package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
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
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.service.BaseReadAloudService
import io.wanjuan.app.ui.book.read.config.ReaderAdvancedSettingsHost
import io.wanjuan.app.ui.book.read.config.ReaderCommentColorPanel
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.widget.SegmentSelection
import io.wanjuan.app.ui.widget.segmentSelection
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.getPrefInt
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefString
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The reader's persistent navigation and its independently scrolling tool panels. */
class ReadMenuWorkbench(
    context: Context,
    internal val callbacks: ReadMenu.CallBack,
    internal val dismissMenu: ((() -> Unit)?) -> Unit,
    internal val advanced: (Advanced) -> Unit,
    private val setBrightness: (Int) -> Unit
) : LinearLayout(context) {
    enum class Page {
        MAIN, SEARCH, TOC, ALOUD, LAYOUT, TURN, BACKGROUND, THEME, SETTINGS, SCOPE, SAVE,
        AUTO, TOUCH, FONTS, LAYOUT_DETAILS, BACKGROUND_DETAILS, COMMENT_COLORS,
        THEME_LIBRARY, ALOUD_DETAILS, ADVANCED_SETTINGS, PROGRESS, BRIGHTNESS, TYPOGRAPHY, TOOLS
    }
    enum class Advanced { FONT_IMPORT, IMAGE_IMPORT, FONT, BODY, TITLE, HEADER, FOOTER, BACKGROUND, PAPER_COLOR, TEXT_COLOR, VOICE, REPLACE }

    internal data class Palette(
        val surface: Int, val text: Int, val secondary: Int, val line: Int, val well: Int,
        val selected: Int, val selectedText: Int, val accentText: Int
    )
    internal val palette: Palette get() {
        val colors = ReaderSheetStyle.textReader(context)
        return Palette(colors.surface, colors.textColor, colors.secondaryTextColor, colors.stroke,
            colors.panel, colors.panelStrong, colors.selectedTextColor, colors.accentTextColor)
    }
    internal val accent get() = ReaderSheetStyle.textReader(context).accentColor
    var page = Page.MAIN
        private set
    val expanded get() = page != Page.MAIN
    internal var detailDialog: android.app.Dialog? = null
    private var detailParent = Page.LAYOUT
    private var displayParent = Page.TOOLS
    internal var scopeParent = Page.LAYOUT
    private var settingsScrollY = 0
    private var appearanceTab = 0
    private val library = ReaderLibraryPanels(this)
    internal var editBookTurn = false
    internal var turnParent = Page.LAYOUT
    internal var onPanelChange: (() -> Unit)? = null

    fun setLayoutEditorVisible(visible: Boolean) {
        sheet.isVisible = !visible
    }
    internal var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tracking = false
    private var pendingRefresh = false
    internal var currentBookUrl: String? = null
    internal var undoConfig: ReadBookConfig.AppearanceSnapshot? = null
    internal var backgroundCategory = 1
    internal var commentColorParent = Page.BACKGROUND
    internal var commentColorNight = ReadBookConfig.readerNight
    internal var touchEditor: TouchAreaEditor? = null
    internal var autoRunning = false
    internal var timerValue: TextView? = null
    private var previewPageIndex: Int? = null
    internal fun previewPage(index: Int?) {
        previewPageIndex = index
        refreshProgress()
    }
    private var chapterProgress = false
    private var updateProgressControls: (() -> Unit)? = null
    internal var managingFonts = false
    internal var content: LinearLayout? = null
    internal var saveName: EditText? = null
    internal var saveTypography = true
    internal var saveBackground = true
    internal var saveTurning = true
    private val panelHost = FrameLayout(context)
    private val advancedSettingsHost = ReaderAdvancedSettingsHost(context)
    private val dockHost = FrameLayout(context)
    private val sheet = column()
    private val navigation = row()
    private val navigationItems = ArrayList<LinearLayout>()
    // refresh() recreates panel views, including during a change of selection.
    private val choiceSelections = mutableMapOf<List<String>, SegmentSelection>()

    init {
        orientation = VERTICAL
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        sheet.clipToOutline = true
        sheet.addView(panelHost, LayoutParams(-1, -2))
        sheet.addView(advancedSettingsHost, LayoutParams(-1, 0))
        sheet.addView(dockHost, LayoutParams(-1, -2))
        // When the toolbar or keyboard limits the available space, shrink the sheet before the dock.
        addView(sheet, LayoutParams(-1, -2, 1f).apply { bottomMargin = dp(9) })
        buildNavigation()
        refresh()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (scope.coroutineContext[Job]?.isActive != true) scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        refresh()
    }

    override fun onDetachedFromWindow() {
        detailDialog?.dismiss()
        detailDialog = null
        sheet.animate().cancel()
        scope.cancel()
        super.onDetachedFromWindow()
    }

    fun show(next: Page, animate: Boolean = true) {
        hideKeyboard()
        onPanelChange?.invoke()
        val previous = page
        if (previous != next) choiceSelections.clear()
        if (next == Page.TOOLS && previous !in detailPages) settingsScrollY = 0
        if (next in detailPages && previous !in detailPages) detailParent = previous
        if (next == Page.SCOPE) scopeParent = previous
        if (next == Page.ADVANCED_SETTINGS && previous != next) {
            displayParent = when (previous) {
                Page.LAYOUT, Page.SETTINGS -> previous
                else -> Page.TOOLS
            }
        }
        if (next != Page.FONTS) managingFonts = false
        sheet.animate().cancel()
        sheet.translationY = 0f
        sheet.alpha = 1f
        page = next
        library.enter(next, currentBookUrl != ReadBook.book?.bookUrl)
        if (currentBookUrl != ReadBook.book?.bookUrl) {
            appearanceTab = 0
            currentBookUrl = ReadBook.book?.bookUrl
            undoConfig = null
        }
        if (undoConfig == null) captureUndo()
        refresh()
        if (animate && isLaidOut && !AppConfig.isEInkMode && previous != next) {
            // The toolbar stays in its own slot while only the sheet enters above it.
            sheet.translationY = dp(Ui.GAP).toFloat()
            sheet.alpha = .4f
            sheet.animate().translationY(0f).alpha(1f).setDuration(245)
                .setInterpolator(android.view.animation.OvershootInterpolator(.65f)).start()
        }
        callbacks.onReadMenuExpandedPanelVisibilityChanged(expanded)
        if (next == Page.TOC) library.loadChapters()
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
            PreferKey.showChapterMinimap -> show(Page.SETTINGS)
            PreferKey.readWarmth -> show(Page.BRIGHTNESS)
            "readerAnimation" -> openTurning(bookOnly = false)
            "clickRegionalConfig" -> show(Page.TOUCH)
            PreferKey.screenOrientation, PreferKey.keepLight, PreferKey.hideStatusBar -> show(Page.TOOLS)
            else -> show(Page.ADVANCED_SETTINGS)
        }
    }

    fun beginSession() {
        undoConfig = null
        previewPageIndex = null
        chapterProgress = AppConfig.progressBarBehavior == "page"
        show(Page.MAIN, animate = false)
    }

    fun goBack() {
        if (page == Page.TOUCH && touchEditor?.handleBack() == true) return
        show(if (page in detailPages) parentPage() else Page.MAIN)
    }

    fun showBookmarks() {
        show(Page.TOC)
        library.showBookmarkList()
    }

    fun showCurrentChapter() {
        show(Page.TOC)
    }

    fun refreshBookInfo() {
        // Resizing for the IME repaginates the book. Keep the active input and selection mounted.
        when (page) {
            Page.MAIN, Page.PROGRESS -> refreshProgress()
            Page.COMMENT_COLORS, Page.SEARCH -> Unit
            Page.TOC -> library.refreshChapterRows()
            else -> refresh()
        }
    }

    fun refresh() {
        if (tracking) { pendingRefresh = true; return }
        pendingRefresh = false
        updateProgressControls = null
        timerValue = null
        touchEditor = null
        panelHost.removeAllViews()
        dockHost.removeAllViews()
        library.clearViews()
        content = null
        val colors = palette
        val border = when {
            AppConfig.isEInkMode -> colors.text
            ReadBookConfig.readerNight -> colors.line
            else -> Color.WHITE
        }
        val surface = ColorUtils.withAlpha(colors.surface, ReaderSheetStyle.menuOpacity)
        sheet.background = if (AppConfig.isEInkMode) rounded(surface, 24, border)
        else if (expanded && !ReadBookConfig.readerNight) {
            GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                ColorUtils.withAlpha(0xfffffdfc.toInt(), ReaderSheetStyle.menuOpacity), surface
            )).apply {
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), border)
            }
        } else rounded(surface, 29, border)
        sheet.elevation = if (AppConfig.isEInkMode) 0f else dp(2).toFloat()
        navigation.elevation = if (AppConfig.isEInkMode) 0f else dp(2).toFloat()
        panelHost.isVisible = expanded
        advancedSettingsHost.isVisible = page == Page.ADVANCED_SETTINGS
        if (advancedSettingsHost.isVisible) advancedSettingsHost.refreshPreferences()
        dockHost.isVisible = !expanded
        if (page == Page.MAIN) {
            buildDock()
        } else {
            buildPanel()
        }
        updateNavigation(surface, border)
    }

    fun setAutoRunning(running: Boolean) {
        autoRunning = running
        if (page == Page.AUTO || page == Page.TURN) refresh()
    }

    internal fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    internal fun text(value: CharSequence, size: Int = Ui.TEXT_BODY, color: Int = palette.text, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }
    internal fun disclosureText(value: String, size: Int = Ui.TEXT_BODY, color: Int = palette.secondary, dropdown: Boolean = false) =
        text(value, size, color).apply {
            Ui.disclosure(this, dropdown)
            minWidth = dp(Ui.CONTROL_NORMAL)
            minHeight = dp(Ui.CONTROL_NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isFocusable = true
        }
    internal fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    internal fun row() = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    internal fun rounded(fill: Int, radius: Int = Ui.RADIUS_CONTROL, border: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (border != Color.TRANSPARENT) setStroke(dp(1), border)
    }
    internal fun icon(res: Int, label: String, tint: Int = palette.secondary, size: Int = Ui.ICON_NORMAL, onClick: (() -> Unit)? = null) =
        Ui.icon(context, res, label, tint, size).apply {
            if (onClick != null) { isFocusable = true; setOnClickListener { onClick() } }
        }
    internal fun addDivider(parent: LinearLayout, margin: Int = 7) {
        parent.addView(View(context).apply { setBackgroundColor(palette.line) }, LayoutParams(-1, dp(1)).apply { topMargin = dp(margin); bottomMargin = dp(margin) })
    }
    internal fun section(parent: LinearLayout, name: String, action: String? = null, onClick: (() -> Unit)? = null) {
        val line = row()
        line.addView(text(name, Ui.TEXT_BODY, bold = true), LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        if (action != null) line.addView(text(action, Ui.TEXT_CAPTION, palette.secondary).apply {
            minHeight = dp(Ui.CONTROL_NORMAL); setPadding(dp(8), 0, 0, 0); setOnClickListener { onClick?.invoke() }
        })
        parent.addView(line)
    }
    internal fun actionRow(parent: LinearLayout, title: String, summary: String = "", onClick: () -> Unit): TextView {
        val line = row().apply { minimumHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { onClick() }; isFocusable = true }
        line.addView(text(title), LayoutParams(0, -2, 1f))
        val value = text(summary, Ui.TEXT_CAPTION, palette.secondary).apply { maxLines = 1; maxWidth = dp(145); ellipsize = TextUtils.TruncateAt.END }
        line.addView(value)
        line.addView(icon(R.drawable.ic_lucide_chevron_right, "", size = Ui.ICON_LARGE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(dp(Ui.ICON_LARGE), dp(Ui.CONTROL_NORMAL)))
        parent.addView(line)
        return value
    }
    internal fun switchRow(parent: LinearLayout, title: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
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
    internal fun readerSlider(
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

    internal fun slider(parent: LinearLayout, title: String, value: Int, min: Int, max: Int, format: (Int) -> String = { "$it" }, change: (Int) -> Unit) {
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

    internal fun button(parent: LinearLayout, title: String, filled: Boolean = false, onClick: () -> Unit) {
        parent.addView(text(title, Ui.TEXT_BODY, if (filled) palette.selectedText else palette.text, true).apply {
            gravity = Gravity.CENTER
            background = rounded(if (filled) palette.selected else palette.well, Ui.RADIUS_CONTROL)
            setOnClickListener { onClick() }
            isFocusable = true
        }, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)).apply { topMargin = dp(12) })
    }
    internal fun note(parent: LinearLayout, value: String) {
        parent.addView(text(value, Ui.TEXT_CAPTION, palette.secondary).apply {
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(palette.well)
        }, LayoutParams(-1, -2).apply { topMargin = dp(15) })
    }

    private fun buildNavigation() {
        navigation.setPadding(dp(6), dp(6), dp(6), dp(6))
        val items = listOf(
            Triple("目录", R.drawable.ic_lucide_book_open_text, Page.TOC),
            Triple("亮度", R.drawable.ic_lucide_sun, Page.BRIGHTNESS),
            Triple("朗读", R.drawable.ic_lucide_headphones, Page.ALOUD),
            Triple("外观", R.drawable.ic_lucide_palette, Page.LAYOUT),
            Triple("设置", R.drawable.ic_lucide_sliders_horizontal, Page.SETTINGS)
        )
        items.forEachIndexed { index, (name, res, target) ->
            val tab = column().apply {
                gravity = Gravity.CENTER
                GlassStyle.pressFeedback(this)
                contentDescription = name
                isFocusable = true
                setOnClickListener {
                    show(if (selectedNavigation() == index && page !in detailPages) Page.MAIN else target)
                }
            }
            tab.addView(icon(res, name, size = 20).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                minimumWidth = 0
                minimumHeight = 0
            }, LayoutParams(dp(21), dp(21)))
            tab.addView(text(name, Ui.TEXT_CAPTION).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(-2, -2).apply { topMargin = dp(2) })
            val slot = FrameLayout(context)
            slot.addView(tab, FrameLayout.LayoutParams(-1, dp(52), Gravity.CENTER))
            navigation.addView(slot, LayoutParams(0, dp(52), 1f))
            navigationItems.add(tab)
        }
        addView(navigation, LayoutParams(-1, -2))
    }

    private fun selectedNavigation() = when (page) {
        Page.TOC -> 0
        Page.BRIGHTNESS -> 1
        Page.ALOUD, Page.ALOUD_DETAILS -> 2
        Page.SETTINGS, Page.TOOLS, Page.TOUCH -> 4
        Page.ADVANCED_SETTINGS -> if (displayParent == Page.LAYOUT) 3 else 4
        Page.TURN, Page.THEME, Page.LAYOUT_DETAILS, Page.THEME_LIBRARY, Page.SAVE, Page.AUTO, Page.BACKGROUND, Page.BACKGROUND_DETAILS ->
            if (detailParent == Page.SETTINGS || detailParent == Page.TOOLS) 4 else 3
        Page.SCOPE -> if (scopeParent == Page.SETTINGS || scopeParent == Page.TOOLS) 4 else 3
        Page.MAIN, Page.SEARCH, Page.PROGRESS -> -1
        else -> 3
    }

    private fun updateNavigation(surface: Int, border: Int) {
        val colors = palette
        val selected = selectedNavigation()
        navigationItems.forEachIndexed { index, tab ->
            tab.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed, -android.R.attr.state_selected), rounded(colors.well, 26))
            }
            (tab.getChildAt(1) as TextView).setTypeface(Typeface.DEFAULT,
                if (selected == index) Typeface.BOLD else Typeface.NORMAL)
        }
        val stroke = if (AppConfig.isEInkMode) colors.text else Color.TRANSPARENT
        navigation.segmentSelection.bind(navigation, selected, rounded(surface, 32, border),
            rounded(colors.selected, 26, stroke), colors.accentText, colors.text) { slot, tint ->
            val tab = (slot as FrameLayout).getChildAt(0) as LinearLayout
            (tab.getChildAt(0) as ImageView).setColorFilter(tint)
            (tab.getChildAt(1) as TextView).setTextColor(tint)
        }
    }

    private fun setAutomaticBrightness(auto: Boolean) {
        context.putPrefBoolean("brightnessAuto", auto)
        setBrightness(AppConfig.readBrightness)
        refresh()
    }

    private fun chooseAppTheme() {
        val labels = resources.getStringArray(R.array.theme_mode)
        val values = resources.getStringArray(R.array.theme_mode_v)
        choose(context.getString(R.string.settings_app_theme), labels.toList()) { index ->
            val next = values[index]
            ReadBookConfig.setReaderNightOverride(null)
            if (AppConfig.themeMode != next) {
                context.putPrefString(PreferKey.themeMode, next)
                ThemeConfig.applyDayNight(context)
            } else changed(true)
        }
    }

    private fun brightnessRow(parent: LinearLayout) {
        val auto = context.getPrefBoolean("brightnessAuto", true)
        val line = row().apply { minimumHeight = dp(if (page == Page.MAIN) 44 else 49) }
        line.addView(icon(R.drawable.ic_lucide_sun, "应用主题模式") {
            chooseAppTheme()
        }, LayoutParams(dp(44), dp(44)))
        val toggle = text(context.getString(R.string.read_menu_brightness_auto), Ui.TEXT_CAPTION, if (auto) palette.accentText else palette.secondary).apply {
            gravity = Gravity.CENTER
            isSelected = auto
            if (auto) background = rounded(palette.well, 20)
            setOnClickListener { setAutomaticBrightness(!isSelected) }
        }
        val seek = readerSlider("亮度", if (auto) 255 else AppConfig.readBrightness, 1, 255) {
            if (toggle.isSelected) {
                context.putPrefBoolean("brightnessAuto", false)
                toggle.isSelected = false
                toggle.background = null
                toggle.setTextColor(palette.secondary)
                pendingRefresh = true
            }
            AppConfig.readBrightness = it
            setBrightness(it)
        }
        line.addView(seek, LayoutParams(0, dp(44), 1f))
        line.addView(toggle, LayoutParams(dp(46), dp(34)))
        parent.addView(line)
    }

    private fun buildDock() {
        val body = column().apply { setPadding(dp(12), dp(4), dp(12), dp(6)) }
        val info = row().apply { setPadding(dp(8), 0, dp(4), 0) }
        val chapter = text("", Ui.TEXT_BODY).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { showCurrentChapter() }
        }
        info.addView(chapter, LayoutParams(0, dp(40), 1f))
        val number = disclosureText("", Ui.TEXT_CAPTION, dropdown = true).apply {
            setTextColor(palette.accentText)
            setOnClickListener { chapterProgress = !chapterProgress; refreshProgress() }
            setOnLongClickListener { show(Page.PROGRESS); true }
        }
        info.addView(number)
        body.addView(info)
        val line = row()
        fun chapterButton(label: String, drawable: Int, move: () -> Unit) = text("", Ui.TEXT_CAPTION).apply {
            gravity = Gravity.CENTER
            contentDescription = label
            val glyph = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, drawable)?.mutate()
            glyph?.setTint(palette.text)
            setCompoundDrawablesRelativeWithIntrinsicBounds(glyph, null, null, null)
            setPaddingRelative(dp(14), 0, 0, 0)
            setOnClickListener { move() }
        }
        val previous = chapterButton("上一章", R.drawable.ic_reader_previous) { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }
        val next = chapterButton("下一章", R.drawable.ic_reader_next) { ReadBook.moveToNextChapter(true) }
        line.addView(previous, LayoutParams(dp(50), dp(44)))
        line.addView(progressSlider(number, chapter, previous, next), LayoutParams(0, dp(44), 1f))
        line.addView(next, LayoutParams(dp(50), dp(44)))
        body.addView(line)
        if (context.getPrefBoolean(PreferKey.showBrightnessView, true)) brightnessRow(body)
        dockHost.addView(body, FrameLayout.LayoutParams(-1, -2))
    }

    /** The minimap can update several times per layout. Keep active gestures and the view tree intact. */
    fun refreshProgress() {
        if (!tracking) updateProgressControls?.invoke()
    }

    private data class ProgressState(
        val chapter: Int, val chapters: Int, val page: Int, val pages: Int, val inChapter: Boolean,
        val map: io.wanjuan.app.model.ChapterProgressIndex = ReadBook.progressIndex
    )

    private fun progressSlider(
        number: TextView, chapterLabel: TextView? = null, previous: TextView? = null, next: TextView? = null
    ): SeekBar {
        val extent = 10000
        var rendered: ProgressState? = null
        fun showPercent(value: Int) {
            val scope = if (chapterProgress) "本章" else if (ReadBook.progressIndex.estimated) "全书约" else "全书"
            val percent = if (value % 100 == 0) (value / 100).toString()
                else String.format(Locale.ROOT, "%.1f", value / 100f)
            number.text = "$scope $percent%"
        }
        val slider = readerSlider("阅读进度", 0, 0, extent, preview = { value ->
            rendered = null
            showPercent(value)
            if (!chapterProgress) {
                val index = ReadBook.progressIndex.locate(value.toDouble() / extent).chapter
                chapterLabel?.text = context.getString(R.string.reader_chapter_number, index + 1)
            } else {
                val pages = ReadBook.curTextChapter?.pageSize ?: 0
                val title = ReadBook.curTextChapter?.title.orEmpty().replace("　", " · ")
                if (pages > 0) chapterLabel?.text = "$title   ${1 + (value.toFloat() * (pages - 1) / extent).roundToInt()}/$pages"
            }
        }, commitOnly = true) { value ->
            val target = value / extent.toFloat()
            if (chapterProgress) {
                val pages = ReadBook.curTextChapter?.pageSize?.coerceAtLeast(1) ?: 1
                ReadBook.skipToPage((target * (pages - 1)).roundToInt())
            } else {
                ReadBook.seekBook(value.toDouble() / extent)
            }
            post { refreshProgress() }
        }
        fun TextView.updateEnabled(enabled: Boolean) {
            isEnabled = enabled
            alpha = if (enabled) 1f else .45f
        }
        updateProgressControls = update@{
            val state = ProgressState(ReadBook.durChapterIndex, ReadBook.chapterSize,
                previewPageIndex ?: ReadBook.durPageIndex, ReadBook.curTextChapter?.pageSize ?: 0, chapterProgress)
            if (state == rendered) return@update
            rendered = state
            val ratio = if (state.inChapter) {
                state.page.toFloat() / (state.pages - 1).coerceAtLeast(1)
            } else {
                ReadBook.progressRatio(state.chapter, state.pages, state.page).toFloat()
            }
            slider.progress = (ratio * extent).roundToInt().coerceIn(0, extent)
            showPercent(slider.progress)
            val title = ReadBook.curTextChapter?.title?.takeIf { it.isNotBlank() }?.replace("　", " · ")
                ?: context.getString(R.string.reader_chapter_number, state.chapter + 1)
            chapterLabel?.text = if (state.pages > 0) "$title   ${state.page + 1}/${state.pages}" else title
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

    }

    private fun buildPanel() {
        val panel = column()
        panelHost.addView(panel, FrameLayout.LayoutParams(-1, -2))
        val header = row().apply { setPadding(dp(20), dp(5), dp(10), 0) }
        val appearance = page in appearancePages && !(page == Page.TURN && editBookTurn)
        val titles = mapOf(
            Page.SEARCH to "全文搜索", Page.ALOUD to "朗读", Page.SETTINGS to "设置", Page.TOOLS to "更多设置",
            Page.SCOPE to context.getString(R.string.settings_reader_scope), Page.SAVE to "保存为主题", Page.AUTO to context.getString(R.string.auto_next_page),
            Page.TOUCH to "点击区域", Page.FONTS to context.getString(R.string.text_font), Page.TYPOGRAPHY to "文字细节",
            Page.LAYOUT_DETAILS to "版式预览", Page.TURN to "翻页",
            Page.BACKGROUND to "纸张与图片", Page.BACKGROUND_DETAILS to "背景设置",
            Page.THEME to "阅读主题", Page.THEME_LIBRARY to context.getString(R.string.read_menu_theme_mine), Page.ALOUD_DETAILS to "播放选项",
            Page.ADVANCED_SETTINGS to context.getString(R.string.settings_reader_display),
            Page.BRIGHTNESS to "亮度", Page.PROGRESS to "阅读进度"
        )
        val quickAction = text("", 14, palette.accentText).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            isFocusable = true
            setOnClickListener {
                when (appearanceTab) {
                    0 -> advanced(Advanced.FONT_IMPORT)
                    1 -> show(Page.LAYOUT_DETAILS)
                    else -> advanced(Advanced.IMAGE_IMPORT)
                }
            }
        }
        fun updateQuickAction() {
            quickAction.text = when (appearanceTab) {
                0 -> "导入字体"
                1 -> "版式预览"
                else -> "自选图片"
            }
        }
        val pager = if (page == Page.LAYOUT) {
            ReaderAppearancePager(context, appearanceTab, {
                appearanceTab = it
                updateQuickAction()
            }, ::buildAppearanceTab)
        } else null
        if (pager != null) {
            header.addView(text("外观", 17, bold = true), LayoutParams(0, dp(44), 1f))
            updateQuickAction()
            header.addView(quickAction, LayoutParams(-2, dp(44)))
        } else if (page == Page.TOC) {
            library.buildTocHeader(header)
        } else {
            if (page in detailPages) header.addView(icon(R.drawable.ic_lucide_chevron_left, context.getString(R.string.text_return), size = Ui.ICON_LARGE) { goBack() }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
            val title = if (page == Page.COMMENT_COLORS) context.getString(R.string.theme_color_comment_indicator) else titles[page].orEmpty()
            header.addView(text(title, 17, bold = true), LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
            if (page == Page.BACKGROUND) header.addView(text("自选图片", 14, palette.accentText).apply {
                gravity = Gravity.CENTER
                setOnClickListener { advanced(Advanced.IMAGE_IMPORT) }
            }, LayoutParams(dp(78), dp(44)))
            if (page == Page.FONTS) header.addView(text("＋ 导入", Ui.TEXT_CAPTION, palette.accentText).apply { gravity = Gravity.CENTER; setOnClickListener { advanced(Advanced.FONT_IMPORT) } }, LayoutParams(dp(65), dp(Ui.CONTROL_NORMAL)))
        }
        val more: (() -> Unit)? = when (page) {
            Page.SETTINGS -> ({ show(Page.TOOLS) })
            Page.ALOUD -> ({ show(Page.ALOUD_DETAILS) })
            else -> null
        }
        if (more != null) header.addView(icon(R.drawable.ic_lucide_more_horizontal, "更多", size = 19, onClick = more),
            LayoutParams(dp(44), dp(44)))
        header.addView(icon(if (page == Page.TOC) R.drawable.ic_close_x else R.drawable.ic_lucide_chevron_down, "关闭面板") { show(Page.MAIN) }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        panel.addView(header)
        if (pager != null) {
            panel.addView(pager.header, LayoutParams(-1, dp(40)).apply {
                marginStart = dp(18)
                marginEnd = dp(18)
                bottomMargin = 0
            })
        }
        val screenHeight = rootView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val desired = dp(when (page) {
            Page.ADVANCED_SETTINGS -> 472
            Page.ALOUD_DETAILS -> if (BaseReadAloudService.isRun) 435 else 344
            Page.THEME -> 256
            Page.THEME_LIBRARY -> 475
            Page.BACKGROUND_DETAILS -> 372
            Page.COMMENT_COLORS -> 380
            Page.FONTS -> 475
            Page.BACKGROUND -> 548
            Page.TURN -> 490
            Page.LAYOUT_DETAILS -> 413
            Page.TYPOGRAPHY -> 398
            Page.SEARCH -> 350
            Page.TOC -> if (library.tocExpanded) 900 else 438
            Page.LAYOUT -> appearanceHeights[appearanceTab]
            Page.BRIGHTNESS -> 240
            Page.ALOUD -> 317
            Page.PROGRESS -> 276
            Page.TOUCH -> 396
            Page.SETTINGS -> 446
            Page.TOOLS -> 536
            else -> 320
        })
        val maxFraction = if (page == Page.TOC && library.tocExpanded) .96f else .8f
        val panelHeight = desired.coerceAtMost((screenHeight * maxFraction).roundToInt() - dp(90)).coerceAtLeast(dp(180))
        val reserved = 49 + (if (appearance) 56 else 0) + (if (pager != null) 40 else 0)
        val bodyHeight = (panelHeight - dp(reserved)).coerceAtLeast(dp(35))
        if (page == Page.ADVANCED_SETTINGS) {
            advancedSettingsHost.layoutParams = LayoutParams(-1, bodyHeight, 1f)
            return
        }
        val body = column().apply { setPadding(dp(19), 0, dp(19), 0) }
        content = body
        if (pager != null) {
            panel.addView(pager, LayoutParams(-1, bodyHeight, 1f))
            pager.addOnPageChangeListener(object : androidx.viewpager.widget.ViewPager.SimpleOnPageChangeListener() {
                override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                    val h = appearanceHeights[position]
                    val target = appearanceHeights.getOrElse(position + 1) { h }
                    val height = dp((h + (target - h) * offset).roundToInt())
                    val limit = (screenHeight * maxFraction).roundToInt() - dp(90)
                    val next = (height.coerceAtMost(limit) - dp(reserved)).coerceAtLeast(dp(35))
                    if (pager.layoutParams.height != next) {
                        pager.layoutParams = LayoutParams(-1, next, 1f)
                        callbacks.onReadMenuExpandedPanelVisibilityChanged(true)
                    }
                }
            })
        } else if (page == Page.SEARCH || page == Page.TOC) {
            panel.addView(body, LayoutParams(-1, bodyHeight, 1f))
        } else {
            val scroll = ScrollView(context).apply { isFillViewport = false; isVerticalScrollBarEnabled = true; addView(body) }
            if (page == Page.FONTS || page == Page.THEME_LIBRARY) {
                // Fit short libraries without reserving empty space while assets load.
                val libraryPage = page
                body.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                    val target = (bottom - top + dp(9)).coerceAtMost(bodyHeight)
                    if (scroll.layoutParams.height != target && page == libraryPage && content === body) {
                        scroll.post {
                            if (page == libraryPage && content === body) {
                                scroll.layoutParams = LayoutParams(-1, target, 1f)
                                callbacks.onReadMenuExpandedPanelVisibilityChanged(true)
                            }
                        }
                    }
                }
            }
            if (page == Page.TOOLS) {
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
                rangeOption(body, "色温", context.getPrefInt(PreferKey.readWarmth, 0), 0..100) {
                    context.putPrefInt(PreferKey.readWarmth, it)
                    (callbacks as? ReadBookActivity)?.applyReaderWarmth(it)
                }
                paperOptions(body)
            }
            Page.TURN -> buildTurning(body)
            Page.BACKGROUND -> buildBackground(body)
            Page.THEME -> buildThemes(body)
            Page.SETTINGS -> buildSettings(body)
            Page.TOOLS -> buildReaderTools(body)
            Page.SEARCH -> library.buildSearch(body)
            Page.TOC -> library.buildToc(body)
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
            val footer = row().apply { setPadding(dp(19), 0, dp(19), dp(12)) }
            footer.addView(text(scopeLabel, 14, palette.accentText).apply {
                setOnClickListener { showScopeSheet() }
            }, LayoutParams(-2, dp(44)))
            footer.addView(View(context), LayoutParams(0, 1, 1f))
            val reset = row().apply {
                setOnClickListener { resetCurrentSection() }
                addView(icon(R.drawable.ic_lucide_undo, "", palette.accentText, 16), LayoutParams(dp(16), dp(18)))
                addView(text("恢复默认", 14, palette.accentText), LayoutParams(-2, -2).apply { marginStart = dp(8) })
            }
            footer.addView(reset, LayoutParams(-2, dp(44)))
            panel.addView(footer)
        }
    }

    private fun parentPage() = when (page) {
        Page.FONTS, Page.TYPOGRAPHY -> Page.LAYOUT
        Page.BACKGROUND -> if (detailParent == Page.SETTINGS) Page.SETTINGS else Page.LAYOUT
        Page.LAYOUT_DETAILS, Page.THEME -> if (detailParent == Page.SETTINGS) Page.SETTINGS else Page.LAYOUT
        Page.TURN -> turnParent
        Page.AUTO -> Page.TURN
        Page.BACKGROUND_DETAILS -> Page.BACKGROUND
        Page.COMMENT_COLORS -> commentColorParent
        Page.THEME_LIBRARY, Page.SAVE -> Page.THEME
        Page.ALOUD_DETAILS -> Page.ALOUD
        Page.ADVANCED_SETTINGS -> displayParent
        Page.TOUCH -> Page.TOOLS
        Page.TOOLS -> Page.SETTINGS
        Page.SCOPE -> scopeParent
        Page.PROGRESS -> Page.MAIN
        else -> Page.LAYOUT
    }

    private fun resetCurrentSection() {
        val section = when (page) {
            Page.LAYOUT -> when (appearanceTab) {
                0 -> AppearanceReset.TEXT
                1 -> AppearanceReset.LAYOUT
                else -> AppearanceReset.PAPER
            }
            Page.BACKGROUND -> AppearanceReset.PAPER
            Page.TURN -> AppearanceReset.TURN
            Page.THEME -> AppearanceReset.THEME
            else -> return
        }
        val scopeLabel = if (ReadBookConfig.hasBookAppearance) "仅本书" else "默认外观"
        confirm(context.getString(section.title) + " · " + scopeLabel, context.getString(section.message)) {
            val defaults = ReadMenuThemePreset.defaultPresets().single()
            val bundled = io.wanjuan.app.help.DefaultData.readConfigs.first()
            val preset = defaults.copy(bgType = bundled.curBgType(), bgValue = bundled.curBgStr(),
                textColor = bundled.curTextColor(), pageAnim = bundled.curPageAnim())
            ReadMenuThemeSuite.fromPreset("默认", preset).copy(
                textAccent = bundled.curTextAccentColor(),
                scrollWithPaper = bundled.curReadScrollFollowBackground(),
                darkStatusIcons = bundled.curStatusIconDark()
            ).applySection(section)
            changed(true)
        }
    }

    private fun captureUndo() {
        undoConfig = ReadBookConfig.captureAppearance()
    }

    internal fun changed(rebuild: Boolean = false, flags: ArrayList<Int> = arrayListOf(1, 2, 5, 6, 9, 11)) {
        ReadBookConfig.save()
        if (5 in flags) ReadBook.callBack?.upPageAnim(true)
        postEvent(EventBus.UP_CONFIG, flags)
        if (rebuild) refresh()
    }

    internal fun choiceRow(parent: LinearLayout, title: String, choices: List<String>, selected: Int, choose: (Int) -> Unit) {
        val line = row()
        line.addView(text(title), LayoutParams(0, dp(46), 1f))
        line.addView(choiceBar(choices, selected, choose), LayoutParams(0, -2, 2f))
        parent.addView(line)
    }

    internal fun choiceBar(labels: List<String>, selected: Int, choose: (Int) -> Unit): LinearLayout {
        val options = row()
        val selection = choiceSelections.getOrPut(labels) { SegmentSelection() }
        Ui.segments(options, labels, selected, selection, isShown && isLaidOut) {
            if (it != selected) choose(it)
        }
        return options
    }

    internal fun input(hint: String, value: String = "") = EditText(context).apply {
        setText(value); this.hint = hint; isSingleLine = true; textSize = Ui.TEXT_BODY.toFloat()
        setTextColor(palette.text); setHintTextColor(palette.secondary)
        background = rounded(palette.well, Ui.RADIUS_CONTROL, palette.line)
        setPadding(dp(13), 0, dp(13), 0)
    }
    internal fun hideKeyboard() { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(windowToken, 0); clearFocus() }
    internal fun choose(title: String, items: List<String>, action: (Int) -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setItems(items.toTypedArray()) { _, index -> action(index) }.setNegativeButton("取消", null).show().also(Ui::styleDialog)
    }
    internal fun confirm(title: String, message: String, action: () -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setMessage(message).setPositiveButton("确定") { _, _ -> action() }.setNegativeButton("取消", null).show().also(Ui::styleDialog)
    }
    internal fun numberDialog(title: String, value: Int, min: Int, max: Int, action: (Int) -> Unit) {
        val field = input("$min - $max", "$value").apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val dialog = AlertDialog.Builder(context).setTitle(title).setView(field).setPositiveButton("确定", null).setNegativeButton("取消", null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val number = field.text.toString().toIntOrNull()
            if (number == null || number !in min..max) field.error = "请输入 $min 至 $max" else { action(number); dialog.dismiss() }
        } }
        dialog.show()
        Ui.styleDialog(dialog)
    }

    companion object {
        const val AUTO_STOP_MINUTES = "readerAutoStopMinutes"
        private val appearanceHeights = intArrayOf(419, 562, 540)
        private val appearancePages = listOf(Page.LAYOUT, Page.TURN, Page.BACKGROUND, Page.THEME)
        private val detailPages = listOf(Page.TOOLS, Page.SCOPE, Page.SAVE, Page.AUTO, Page.TOUCH, Page.FONTS, Page.LAYOUT_DETAILS, Page.BACKGROUND_DETAILS, Page.COMMENT_COLORS, Page.THEME_LIBRARY, Page.ALOUD_DETAILS, Page.ADVANCED_SETTINGS, Page.PROGRESS, Page.TYPOGRAPHY, Page.TURN, Page.BACKGROUND, Page.THEME)
    }
}
