package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import android.view.animation.Animation
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.PopupMenu
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import io.wanjuan.app.lib.theme.GlassStyle
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.jaredrummler.android.colorpicker.ColorPickerDialog
import io.wanjuan.app.R
import io.wanjuan.app.databinding.ViewReadMenuBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.coroutine.Coroutine
import io.wanjuan.app.help.source.getSourceType
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.lib.theme.getPrimaryTextColor
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.config.BgTextConfigDialog
import io.wanjuan.app.ui.book.read.config.BgTextConfigDialog.Companion.BG_COLOR
import io.wanjuan.app.ui.book.read.config.BgTextConfigDialog.Companion.TEXT_COLOR
import io.wanjuan.app.ui.book.read.config.SpeakEngineDialog
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.searchContent.SearchResult
import io.wanjuan.app.ui.browser.WebViewActivity
import io.wanjuan.app.ui.font.FontSelectDialog
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.activity
import io.wanjuan.app.utils.applyNavigationBarPadding
import io.wanjuan.app.utils.applyStatusBarPadding
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.loadAnimation
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.visible
import splitties.views.onClick

/**
 * 阅读界面菜单
 */
class ReadMenu @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var canShowMenu: Boolean = false
    val isExpandedPanelVisible: Boolean
        get() = workbench.expanded || editor?.isVisible == true
    val toolbarSurfaceColor: Int
        get() = if (immersiveMenu) bgColor else ReaderSheetStyle.textReader(context).surface
    private val callBack: CallBack get() = activity as CallBack
    private val binding = ViewReadMenuBinding.inflate(LayoutInflater.from(context), this, true)
    private val workbench: ReadMenuWorkbench
    private var editor: ReaderLayoutEditor? = null
    private val topGlass = ReaderGlassLayer(this, binding.titleBarGlassView)
    private val keyboardVisibleFrame = Rect()
    private val keyboardMenuLocation = IntArray(2)
    private val keyboardLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
        val imeVisible = ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        getWindowVisibleDisplayFrame(keyboardVisibleFrame)
        getLocationOnScreen(keyboardMenuLocation)
        // Use the remaining overlap so legacy resize and edge-to-edge windows both fit the IME.
        val overlap = if (imeVisible) (keyboardMenuLocation[1] + height - keyboardVisibleFrame.bottom).coerceAtLeast(0) else 0
        val params = binding.bottomMenu.layoutParams as ConstraintLayout.LayoutParams
        if (params.bottomMargin != overlap) {
            binding.bottomMenu.updateLayoutParams<ConstraintLayout.LayoutParams> { bottomMargin = overlap }
        }
    }
    private var isMenuOutAnimating = false
    private val menuTopIn: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_in)
    }
    private val menuTopOut: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_out)
    }
    private val menuBottomIn: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_bottom_in)
    }
    private val menuBottomOut: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_bottom_out)
    }
    private val immersiveMenu: Boolean
        get() = AppConfig.readBarStyleFollowPage && ReadBookConfig.durConfig.curBgType() == 0
    private var bgColor = Color.TRANSPARENT
    private var textColor = Color.TRANSPARENT

    private var onMenuOutEnd: (() -> Unit)? = null
    private val sourceMenu by lazy {
        PopupMenu(context, binding.titleBarAddition.tvSourceAction).apply {
            inflate(R.menu.book_read_source)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    R.id.menu_login -> callBack.showLogin()
                    R.id.menu_chapter_pay -> callBack.payAction()
                    R.id.menu_edit_source -> callBack.openSourceEditActivity()
                    R.id.menu_disable_source -> callBack.disableSource()
                }
                true
            }
        }
    }
    private val menuInListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            updateTopBarSourceAction()
            updateTopBarLoginAction()
            callBack.upSystemUiVisibility()
            configureTopBarFrostedGlass()
        }

        override fun onAnimationEnd(animation: Animation) {
            binding.vwMenuBg.setOnClickListener { handleBackgroundDismiss() }
            callBack.upSystemUiVisibility()
            if (!LocalConfig.readMenuHelpVersionIsLast) {
                callBack.showHelp()
            }
        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }
    private val menuOutListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            isMenuOutAnimating = true
            binding.vwMenuBg.setOnClickListener(null)
        }

        override fun onAnimationEnd(animation: Animation) {
            this@ReadMenu.invisible()
            binding.titleBarShell.invisible()
            binding.bottomMenu.invisible()
            dismissEditor()
            canShowMenu = false
            isMenuOutAnimating = false
            val afterDismiss = onMenuOutEnd
            onMenuOutEnd = null
            afterDismiss?.invoke()
            callBack.upSystemUiVisibility()
        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }

    init {
        binding.titleBar.applyStatusBarPadding(withInitialPadding = true)
        initAnimation()
        configureCompactReadToolbar()
        initView()
        bindEvent()
        workbench = ReadMenuWorkbench(context, callBack,
            dismissMenu = { action -> runMenuOut(onMenuOutEnd = action) },
            advanced = ::openWorkbenchAdvanced,
            setBrightness = { setScreenBrightness(it.toFloat()) }
        ).also {
            binding.bottomMenu.addView(it, LayoutParams(-1, -2, Gravity.BOTTOM))
            it.onPanelChange = ::dismissEditor
        }
        setScreenBrightness(AppConfig.readBrightness.toFloat())
    }

    fun showWorkbenchPage(page: ReadMenuWorkbench.Page) {
        if (!isVisible) runMenuIn()
        workbench.show(page)
    }

    fun showBookTurning() {
        if (!isVisible) runMenuIn()
        workbench.openTurning(bookOnly = true)
    }

    fun openSetting(key: String) {
        if (!isVisible) runMenuIn()
        workbench.openSetting(key)
    }

    fun refreshReaderSettings() {
        if (workbench.page == ReadMenuWorkbench.Page.TOOLS) workbench.refresh()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalLayoutListener(keyboardLayoutListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalLayoutListener(keyboardLayoutListener)
        editor?.releaseBackdrop()
        super.onDetachedFromWindow()
    }

    fun showBookmarks() = workbench.showBookmarks()

    fun showCurrentChapterList() {
        if (!isVisible) runMenuIn()
        workbench.showCurrentChapter()
    }

    fun refreshAloudPanel() {
        if (isVisible && (workbench.page == ReadMenuWorkbench.Page.ALOUD ||
                workbench.page == ReadMenuWorkbench.Page.ALOUD_DETAILS)) workbench.refresh()
    }

    fun updateAloudTimer(minutes: Int) {
        workbench.updateAloudTimer(minutes)
    }

    fun previewPage(index: Int?) = workbench.previewPage(index)

    fun refreshProgress() {
        if (isVisible) workbench.refreshProgress()
    }

    internal fun visiblePanelTop(): Int {
        if (editor?.isVisible != true) return binding.bottomMenu.top
        val panel = findViewById<View>(R.id.layout_margin_adjust_panel)
        val bounds = Rect()
        panel.getDrawingRect(bounds)
        offsetDescendantRectToMyCoords(panel, bounds)
        return bounds.top
    }

    private fun showEditor(mode: ReadMarginPreviewView.Mode) {
        val controls = editor ?: ReaderLayoutEditor(
            this, binding.readerLayoutEditorStub.inflate(),
            back = ::handleBackgroundDismiss,
            collapse = { workbench.show(ReadMenuWorkbench.Page.MAIN) }
        ).also { editor = it }
        workbench.setLayoutEditorVisible(true)
        controls.show(mode, bgColor)
        callBack.onReadMenuExpandedPanelVisibilityChanged(true)
    }

    private fun dismissEditor() {
        val controls = editor ?: return
        if (!controls.isVisible) return
        controls.hide()
        workbench.setLayoutEditorVisible(false)
    }

    private fun pickTextColor(paper: Boolean = false) {
        ColorPickerDialog.newBuilder()
            .setColor(if (paper) runCatching { Color.parseColor(ReadBookConfig.durConfig.curBgStr()) }
                .getOrDefault(bgColor) else ReadBookConfig.durConfig.curTextColor())
            .setShowAlphaSlider(false)
            .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
            .apply { if (paper) setDialogId(BG_COLOR) else setDialogId(TEXT_COLOR) }
            .show(activity)
    }

    private fun openWorkbenchAdvanced(action: ReadMenuWorkbench.Advanced) {
        when (action) {
            ReadMenuWorkbench.Advanced.FONT_IMPORT -> (activity as? ReadBookActivity)?.importReaderFonts()
            ReadMenuWorkbench.Advanced.FONT -> activity?.showDialogFragment<FontSelectDialog>()
            ReadMenuWorkbench.Advanced.BODY -> showEditor(ReadMarginPreviewView.Mode.Body)
            ReadMenuWorkbench.Advanced.TITLE -> showEditor(ReadMarginPreviewView.Mode.Title)
            ReadMenuWorkbench.Advanced.HEADER -> showEditor(ReadMarginPreviewView.Mode.Header)
            ReadMenuWorkbench.Advanced.FOOTER -> showEditor(ReadMarginPreviewView.Mode.Footer)
            ReadMenuWorkbench.Advanced.IMAGE_IMPORT -> (activity as? ReadBookActivity)?.importReaderBackground()
            ReadMenuWorkbench.Advanced.BACKGROUND -> activity?.showDialogFragment<BgTextConfigDialog>()
            ReadMenuWorkbench.Advanced.PAPER_COLOR -> pickTextColor(paper = true)
            ReadMenuWorkbench.Advanced.TEXT_COLOR -> pickTextColor()
            ReadMenuWorkbench.Advanced.VOICE -> activity?.showDialogFragment<SpeakEngineDialog>()
            ReadMenuWorkbench.Advanced.REPLACE -> callBack.openReplaceRule()
        }
    }

    private fun initView() = binding.run {
        upColorConfig()
        setupTopBarLoginAction()
        val topBarTextColor = readerToolbarTint()
        val additionTextColor = ColorUtils.withAlpha(topBarTextColor, 0.78f)
        titleBar.setBackgroundColor(Color.TRANSPARENT)
        titleBarAddition.root.isVisible = false
        titleBarAddition.tvChapterName.setTextColor(additionTextColor)
        titleBarAddition.tvChapterUrl.setTextColor(additionTextColor)
        titleBarAddition.tvSourceAction.background = null
        titleBarAddition.tvSourceAction.setTextColor(if (immersiveMenu) topBarTextColor else ReaderSheetStyle.textReader(context).accentTextColor)
        titleBarAddition.tvSourceAction.setPadding(6.dpToPx(), 0, 6.dpToPx(), 0)
        titleBarAddition.tvSourceAction.gone()
        if (AppConfig.isEInkMode) {
            titleBarGlassView.gone()
            titleBarShellOverlay.gone()
            titleBar.setBackgroundResource(R.drawable.bg_eink_border_bottom)
        } else {
            configureTopBarFrostedGlass()
        }
        /**
         * 确保视图不被导航栏遮挡
         */
        applyNavigationBarPadding(extraPaddingDp = 0)
    }

    private fun configureCompactReadToolbar() = binding.run {
        titleBar.toolbar.updateLayoutParams<ViewGroup.LayoutParams> {
            height = topBarButtonSize()
        }
        titleBarAddition.root.updateLayoutParams<ViewGroup.LayoutParams> {
            height = topBarButtonSize()
        }
        titleBar.toolbar.minimumHeight = topBarButtonSize()
        titleBar.toolbar.contentInsetStartWithNavigation = 0
        titleBar.toolbar.contentInsetEndWithActions = 0
        titleBar.toolbar.setTitleTextAppearance(context, R.style.ReaderFloatingTitle)
    }

    private fun topBarButtonSize(): Int {
        return resources.getDimensionPixelSize(R.dimen.read_top_bar_button_size)
    }

    private fun applyTopBarIconColor() {
        val tint = readerToolbarTint()
        binding.titleBar.setTextColor(tint)
        binding.titleBar.setColorFilter(tint)
        binding.titleBarAddition.readerSourcePrimary.setColorFilter(tint)
        binding.titleBarAddition.readerSourceSecondary.setColorFilter(tint)
    }

    private fun readerToolbarTint(): Int = when {
        AppConfig.isEInkMode -> Color.BLACK
        immersiveMenu -> textColor
        else -> ReaderSheetStyle.textReader(context).textColor
    }

    fun bindReaderActions(menu: Menu, showChoices: (View, Int) -> Unit) = binding.run {
        val local = ReadBook.isLocalBook
        fun bind(view: AppCompatImageButton, itemId: Int, choicesId: Int? = null) {
            val item = menu.findItem(itemId)
            view.isVisible = item?.isVisible == true
            if (item == null) return
            view.contentDescription = item.title
            view.setImageDrawable(item.icon?.constantState?.newDrawable()?.mutate() ?: item.icon)
            view.setColorFilter(readerToolbarTint())
            view.setOnClickListener { menu.performIdentifierAction(itemId, 0) }
            view.setOnLongClickListener(null)
            view.isLongClickable = choicesId != null
            if (choicesId != null) view.setOnLongClickListener {
                showChoices(it, choicesId)
                true
            }
        }
        if (local) {
            bind(titleBarAddition.readerSourceSecondary, R.id.menu_toc_regex)
            bind(titleBarAddition.readerSourcePrimary, R.id.menu_set_charset)
        } else {
            bind(titleBarAddition.readerSourceSecondary, R.id.menu_change_source, R.menu.book_read_change_source)
            bind(titleBarAddition.readerSourcePrimary, R.id.menu_refresh, R.menu.book_read_refresh)
        }
    }

    fun reset() {
        initView()
        updateTitle()
        workbench.refresh()
        activity?.invalidateOptionsMenu()
        editor?.refreshIfVisible(bgColor)
        if (isVisible) callBack.upSystemUiVisibility()
    }

    fun refreshMenuColorFilter() {
        applyTopBarIconColor()
    }

    private fun upColorConfig() {
        bgColor = if (immersiveMenu) {
            kotlin.runCatching {
                Color.parseColor(ReadBookConfig.durConfig.curBgStr())
            }.getOrDefault(context.bottomBackground)
        } else {
            context.bottomBackground
        }
        textColor = if (immersiveMenu) {
            ReadBookConfig.durConfig.curTextColor()
        } else {
            context.getPrimaryTextColor(ColorUtils.isColorLight(bgColor))
        }
    }

    fun upBrightnessState() {
        setScreenBrightness(AppConfig.readBrightness.toFloat())
        // Window focus can return from an IME; keep the active editor and its draft intact.
        if (workbench.page == ReadMenuWorkbench.Page.MAIN) workbench.refresh()
    }

    /**
     * 设置屏幕亮度
     */
    private fun setScreenBrightness(value: Float) {
        activity?.run {
            var brightness = BRIGHTNESS_OVERRIDE_NONE
            if (!brightnessAuto() && value != BRIGHTNESS_OVERRIDE_NONE) {
                brightness = value
                if (brightness < 1f) brightness = 1f
                brightness /= 255f
            }
            val params = window.attributes
            params.screenBrightness = brightness
            window.attributes = params
        }
    }

    fun runMenuIn(anim: Boolean = !AppConfig.isEInkMode) {
        callBack.onMenuShow()
        this.visible()
        binding.titleBarShell.visible()
        binding.bottomMenu.visible()
        dismissEditor()
        workbench.beginSession()
        if (anim) {
            binding.titleBarShell.startAnimation(menuTopIn)
            binding.bottomMenu.startAnimation(menuBottomIn)
        } else {
            menuInListener.onAnimationStart(menuBottomIn)
            menuInListener.onAnimationEnd(menuBottomIn)
        }
    }

    fun runMenuOut(anim: Boolean = !AppConfig.isEInkMode, onMenuOutEnd: (() -> Unit)? = null) {
        if (isMenuOutAnimating) {
            return
        }
        callBack.onMenuHide()
        this.onMenuOutEnd = onMenuOutEnd
        if (this.isVisible) {
            if (anim) {
                binding.titleBarShell.startAnimation(menuTopOut)
                binding.bottomMenu.startAnimation(menuBottomOut)
            } else {
                menuOutListener.onAnimationStart(menuBottomOut)
                menuOutListener.onAnimationEnd(menuBottomOut)
            }
        }
    }

    private fun brightnessAuto(): Boolean {
        return context.getPrefBoolean("brightnessAuto", true)
    }

    private fun setupTopBarLoginAction() = binding.run {
        if (titleBar.menu.findItem(R.id.menu_login) == null) {
            titleBar.menu.add(0, R.id.menu_login, 0, R.string.login).apply {
                setIcon(R.drawable.ic_lucide_link_2)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
        }
        titleBar.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.menu_login) {
                callBack.showLogin()
                true
            } else {
                activity?.onOptionsItemSelected(item) ?: false
            }
        }
        updateTopBarLoginAction()
    }

    private fun updateTopBarLoginAction() = binding.run {
        titleBar.menu.bindSourceAction(ReadBook.bookSource.takeUnless { ReadBook.isLocalBook })
        applyTopBarIconColor()
    }

    private fun updateTopBarSourceAction() = binding.run {
        if (ReadBook.isLocalBook) {
            titleBarAddition.tvSourceAction.gone()
            return@run
        }
        titleBarAddition.tvSourceAction.text =
            ReadBook.bookSource?.bookSourceName ?: context.getString(R.string.book_source)
        titleBarAddition.tvSourceAction.visible()
    }

    fun handleExpandedBack(): Boolean {
        if (!isVisible || !isExpandedPanelVisible) return false
        handleBackgroundDismiss()
        return true
    }

    private fun handleBackgroundDismiss() {
        when {
            editor?.isVisible == true -> {
                dismissEditor()
                workbench.refresh()
                callBack.onReadMenuExpandedPanelVisibilityChanged(workbench.expanded)
            }
            workbench.expanded -> workbench.goBack()
            else -> runMenuOut()
        }
    }

    private fun configureTopBarFrostedGlass() = binding.run {
        titleBarShell.clipToOutline = true
        val opacity = ReaderSheetStyle.menuOpacity
        if (!AppConfig.isEInkMode && !immersiveMenu && !titleBarAddition.root.isVisible) {
            titleBarGlassView.gone()
            titleBarShellOverlay.gone()
            titleBarShell.setBackgroundColor(Color.TRANSPARENT)
            GlassStyle.toolbarButtons(titleBar.toolbar, tint = ReaderSheetStyle.textReader(context).surface)
            return@run
        }
        if (AppConfig.isEInkMode || !immersiveMenu) {
            titleBarGlassView.gone()
            titleBarShellOverlay.gone()
            titleBarShell.setBackgroundColor(ColorUtils.withAlpha(ReaderSheetStyle.textReader(context).surface, opacity))
            return@run
        }

        topGlass.configureToolbar(titleBar, titleBarShell, titleBarShellOverlay, bgColor, opacity)
    }

    private fun bindEvent() = binding.run {
        vwMenuBg.setOnClickListener { handleBackgroundDismiss() }
        titleBar.toolbar.setOnClickListener { callBack.openBookInfoActivity() }
        titleBar.toolbar.setOnLongClickListener {
            if (!AppConfig.showReadTitleBarAddition) return@setOnLongClickListener false
            titleBarAddition.root.isVisible = !titleBarAddition.root.isVisible
            configureTopBarFrostedGlass()
            callBack.upSystemUiVisibility()
            true
        }
        val chapterViewClickListener = OnClickListener {
            if (ReadBook.isLocalBook) {
                return@OnClickListener
            }
            val url = titleBarAddition.tvChapterUrl.tag as? String ?: return@OnClickListener
            if (AppConfig.readUrlInBrowser) {
                context.openUrl(url.substringBefore(",{"))
            } else {
                Coroutine.async {
                    context.startActivity<WebViewActivity> {
                        val bookSource = ReadBook.bookSource
                        putExtra("title", titleBarAddition.tvChapterUrl.text)
                        putExtra("url", url)
                        putExtra("sourceOrigin", bookSource?.bookSourceUrl)
                        putExtra("sourceName", bookSource?.bookSourceName)
                        putExtra("sourceType", bookSource?.getSourceType())
                    }
                }
            }
        }
        val chapterViewLongClickListener = OnLongClickListener {
            if (ReadBook.isLocalBook) {
                return@OnLongClickListener true
            }
            context.alert(R.string.open_fun) {
                setMessage(R.string.use_browser_open)
                okButton {
                    AppConfig.readUrlInBrowser = true
                }
                noButton {
                    AppConfig.readUrlInBrowser = false
                }
            }
            true
        }
        titleBarAddition.tvChapterName.setOnClickListener(chapterViewClickListener)
        titleBarAddition.tvChapterName.setOnLongClickListener(chapterViewLongClickListener)
        titleBarAddition.tvChapterUrl.setOnClickListener(chapterViewClickListener)
        titleBarAddition.tvChapterUrl.setOnLongClickListener(chapterViewLongClickListener)
        //书源操作
        titleBarAddition.tvSourceAction.onClick {
            val hasLoginUrl = sourceMenu.menu.bindSourceAction(ReadBook.bookSource)
            sourceMenu.menu.findItem(R.id.menu_chapter_pay).isVisible =
                hasLoginUrl
                        && ReadBook.curTextChapter?.isVip == true
                        && ReadBook.curTextChapter?.isPay != true
            sourceMenu.show()
        }
    }

    private fun initAnimation() {
        menuTopIn.setAnimationListener(menuInListener)
        menuTopOut.setAnimationListener(menuOutListener)
    }

    fun upBookView() {
        if (isVisible) workbench.refreshBookInfo()
        updateTitle()
    }

    private fun updateTitle() {
        val hasChapter = ReadBook.curTextChapter != null
        if (!hasChapter && binding.titleBarAddition.root.isVisible) {
            binding.titleBar.title = null
        } else {
            val chapter = ReadBook.curTextChapter?.title?.trim()?.takeIf { it.isNotEmpty() }
            binding.titleBar.title = chapter?.substringAfterLast("　") ?: ReadBook.book?.name
        }
        binding.titleBar.subtitle = null
        binding.titleBarAddition.tvChapterName.text = ReadBook.book?.name.orEmpty()
        binding.titleBarAddition.tvChapterName.isVisible = !hasChapter
        updateTopBarSourceAction()
        updateTopBarLoginAction()
        ReadBook.curTextChapter?.let {
            binding.titleBarAddition.tvChapterUrl.text = it.title
            if (!ReadBook.isLocalBook) {
                binding.titleBarAddition.tvChapterUrl.tag = it.chapter.getAbsoluteURL()
            } else {
                binding.titleBarAddition.tvChapterUrl.tag = null
            }
            binding.titleBarAddition.tvChapterUrl.visible()
        } ?: let {
            binding.titleBarAddition.tvChapterUrl.tag = null
            binding.titleBarAddition.tvChapterUrl.gone()
        }
    }

    fun setAutoPage(autoPage: Boolean) = workbench.setAutoRunning(autoPage)

    fun refreshLayoutEditor() {
        editor?.refreshIfVisible(bgColor)
    }

    internal fun applyImportedBackground(name: String) {
        workbench.backgroundCategory = 2
        workbench.applyReaderBackground(2, name)
        showWorkbenchPage(ReadMenuWorkbench.Page.BACKGROUND)
    }

    fun refreshAppearance() {
        refreshLayoutEditor()
        workbench.refresh()
    }

    interface CallBack {
        fun drawPagePreview(canvas: android.graphics.Canvas, width: Int, height: Int)
        fun finishReading()
        fun autoPage()
        fun updateAutoPageConfig(resetTimer: Boolean)
        fun openReadingPreferences(focusKey: String?)
        fun openReplaceRule()
        fun openChapterList()
        fun openInlineSearchResult(searchResult: SearchResult, results: List<SearchResult>, index: Int)
        fun returnFromInlineSearch(chapter: Int, position: Int)
        fun openSourceEditActivity()
        fun openBookInfoActivity()
        fun prepareReaderActions(): Menu?
        fun upSystemUiVisibility()
        fun onClickReadAloud()
        fun showHelp()
        fun showLogin()
        fun payAction()
        fun disableSource()
        fun skipToChapter(index: Int)
        fun onMenuShow()
        fun onMenuHide()
        fun onReadMenuExpandedPanelVisibilityChanged(isVisible: Boolean)
    }
}
