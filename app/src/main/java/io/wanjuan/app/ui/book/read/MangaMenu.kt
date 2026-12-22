package io.wanjuan.app.ui.book.read

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.ViewGroup
import android.view.animation.Animation
import android.widget.FrameLayout
import android.widget.TextView
import android.view.Gravity
import androidx.appcompat.widget.Toolbar
import io.wanjuan.app.lib.theme.GlassStyle
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.children
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.databinding.ViewMangaMenuBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.source.getSourceType
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.model.ReadManga
import io.wanjuan.app.ui.browser.WebViewActivity
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.activity
import io.wanjuan.app.utils.applyNavigationBarPadding
import io.wanjuan.app.utils.applyStatusBarPadding
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.loadAnimation
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MangaMenu @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val binding = ViewMangaMenuBinding.inflate(LayoutInflater.from(context), this, true)
    private val callBack: CallBack get() = activity as CallBack
    var canShowMenu: Boolean = false
    private val menuTopIn: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_in)
    }
    private val menuTopOut: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_out)
    }
    private var isMenuOutAnimating = false
    private var bgColor = context.bottomBackground
    private var toolbarIconColor = Color.WHITE
    private val topGlass = ReaderGlassLayer(this, binding.titleBarGlassView, R.id.webtoon_frame)
    private val heading = TextView(context).apply {
        textSize = 17f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    private var chapterPanel: ReaderChapterListPanel? = null
    private var chapterListJob: Job? = null
    val isExpandedPanelVisible: Boolean get() = binding.bottomMenu.isVisible

    private val menuOutListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            isMenuOutAnimating = true
            binding.vwMenuBg.setOnClickListener(null)
        }

        override fun onAnimationEnd(animation: Animation) {
            this@MangaMenu.invisible()
            binding.titleBarShell.invisible()
            binding.bottomMenu.invisible()
            isMenuOutAnimating = false
            canShowMenu = false
            callBack.upSystemUiVisibility(false)
        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }
    private val menuInListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            binding.tvSourceAction.text =
                ReadManga.bookSource?.bookSourceName ?: context.getString(R.string.book_source)
            callBack.upSystemUiVisibility(true)
            binding.tvSourceAction.isGone = false
            upBookView()
            configureTopBarFrostedGlass()
        }

        @SuppressLint("RtlHardcoded")
        override fun onAnimationEnd(animation: Animation) {
            binding.run {
                vwMenuBg.setOnClickListener { if (!hideChapterList()) runMenuOut() }
            }
        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }

    init {
        binding.titleBar.applyStatusBarPadding(withInitialPadding = true)
        binding.bottomMenu.setPadding(8.dpToPx(), 0, 8.dpToPx(), 8.dpToPx())
        binding.bottomMenu.applyNavigationBarPadding(withInitialPadding = true, extraPaddingDp = 0)
        initView()
        bindEvent()
    }

    fun showChapterList() {
        val book = ReadManga.book ?: return
        if (!isVisible) runMenuIn()
        chapterListJob?.cancel()
        animateChapterPanel()
        val panel = ReaderChapterListPanel(context, ReadManga.durChapterIndex,
            close = { hideChapterList() },
            select = { chapter ->
                runMenuOut(anim = false)
                callBack.skipToChapter(chapter.index)
            })
        panel.manga = book
        chapterPanel = panel
        binding.bottomMenu.removeAllViews()
        val availableHeight = rootView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val height = (availableHeight * .52f).toInt().coerceAtMost(420.dpToPx()).coerceAtLeast(180.dpToPx())
        binding.bottomMenu.addView(panel, ViewGroup.LayoutParams(-1, height))
        binding.bottomMenu.visible()
        callBack.onExpandedPanelVisibilityChanged()
        chapterListJob = activity?.lifecycleScope?.launch {
            runCatching { withContext(Dispatchers.IO) { appDb.bookChapterDao.getChapterList(book.bookUrl) } }
                .onSuccess {
                    if (chapterPanel === panel && ReadManga.book?.bookUrl == book.bookUrl) {
                        panel.submitChapters(it)
                        val shortHeight = (158 + it.size.coerceAtMost(4) * 78).dpToPx()
                        if (it.size <= 3 && shortHeight < height) {
                            panel.layoutParams = panel.layoutParams.apply { this.height = shortHeight }
                        }
                    }
                }
                .onFailure {
                    if (it !is kotlinx.coroutines.CancellationException && chapterPanel === panel) panel.showLoadError()
                }
        }
    }

    fun hideChapterList(animate: Boolean = true): Boolean {
        if (!isExpandedPanelVisible) return false
        if (animate) animateChapterPanel()
        chapterListJob?.cancel()
        chapterPanel?.closeKeyboard()
        chapterPanel = null
        binding.bottomMenu.gone()
        binding.bottomMenu.removeAllViews()
        callBack.onExpandedPanelVisibilityChanged()
        return true
    }

    private fun animateChapterPanel() {
        if (isLaidOut && !AppConfig.isEInkMode) {
            TransitionManager.beginDelayedTransition(binding.vwMenuRoot,
                TransitionSet().addTransition(ChangeBounds()).addTransition(Fade()).setDuration(220))
        }
    }

    override fun onDetachedFromWindow() {
        chapterListJob?.cancel()
        TransitionManager.endTransitions(binding.vwMenuRoot)
        super.onDetachedFromWindow()
    }

    private fun initView() = binding.run {
        initAnimation()
        val textColor = if (AppConfig.isEInkMode) Color.BLACK else Color.WHITE
        val secondaryTextColor = ColorUtils.withAlpha(textColor, 0.78f)
        toolbarIconColor = textColor
        configureCompactMangaToolbar()
        setupTopBarLoginAction()
        titleBar.setTextColor(textColor)
        titleBar.setColorFilter(toolbarIconColor)
        tvChapterName.setTextColor(textColor)
        tvMangaPage.setTextColor(secondaryTextColor)
        tvSourceAction.setRadius(18)
        tvChapterUrl.setTextColor(secondaryTextColor)
        if (AppConfig.isEInkMode) {
            titleBarGlassView.gone()
            titleBarShellOverlay.gone()
            titleBar.setBackgroundResource(R.drawable.bg_eink_border_bottom)
            titleBar.toolbar.background = null
            titleBarAddition.background = null
            llTitleInfo.background = null
        } else {
            titleBar.setBackgroundColor(0x66101b20)
            titleBar.toolbar.background = null
            titleBarAddition.background = null
            llTitleInfo.background = null
            configureTopBarFrostedGlass()
        }
        titleBarAddition.gone()
        (tvMangaPage.parent as ViewGroup).removeView(tvMangaPage)
        val caption = android.widget.LinearLayout(context).apply {
            gravity = Gravity.CENTER
            orientation = android.widget.LinearLayout.VERTICAL
            addView(heading, ViewGroup.LayoutParams(-1, -2))
            addView(tvMangaPage, ViewGroup.LayoutParams(-2, -2))
            setOnClickListener { callBack.openBookInfoActivity() }
            setOnLongClickListener {
                titleBarAddition.isVisible = !titleBarAddition.isVisible
                configureTopBarFrostedGlass()
                true
            }
        }
        heading.setTextColor(textColor)
        titleBar.toolbar.addView(caption, Toolbar.LayoutParams(-1, topBarButtonSize(), Gravity.CENTER))
        /**
         * 确保视图不被导航栏遮挡
         */
    }

    private fun configureCompactMangaToolbar() = binding.run {
        titleBar.toolbar.updateLayoutParams<ViewGroup.LayoutParams> {
            height = topBarButtonSize()
        }
        titleBarAddition.updateLayoutParams<ViewGroup.LayoutParams> {
            height = topBarButtonSize()
        }
        titleBar.toolbar.minimumHeight = topBarButtonSize()
        titleBar.toolbar.contentInsetStartWithNavigation = 0
        titleBar.toolbar.contentInsetEndWithActions = 0
        titleBar.toolbar.navigationIcon = toolbarLucideIcon(R.drawable.ic_lucide_chevron_left)
        titleBar.toolbar.overflowIcon = toolbarLucideIcon(R.drawable.ic_lucide_more_vertical)
        syncToolbarActionIconSize()
    }

    private fun toolbarLucideIcon(@DrawableRes resId: Int): Drawable? {
        return AppCompatResources.getDrawable(context, resId)?.mutate()?.also(::fitToolbarIcon)
    }

    private fun syncToolbarActionIconSize() = binding.run {
        titleBar.toolbar.navigationIcon?.let(::fitToolbarIcon)
        titleBar.toolbar.overflowIcon?.let(::fitToolbarIcon)
        titleBar.toolbar.menu.children.forEach { item ->
            item.icon = item.icon?.mutate()?.also(::fitToolbarIcon)
        }
    }

    private fun fitToolbarIcon(drawable: Drawable) {
        val iconSize = topBarIconSize()
        drawable.setBounds(0, 0, iconSize, iconSize)
        drawable.colorFilter = PorterDuffColorFilter(toolbarIconColor, PorterDuff.Mode.SRC_ATOP)
    }

    fun refreshMenuColorFilter() {
        toolbarIconColor = if (AppConfig.isEInkMode) Color.BLACK else Color.WHITE
        binding.titleBar.setColorFilter(toolbarIconColor)
        syncToolbarActionIconSize()
    }

    private fun setupTopBarLoginAction() = binding.run {
        val loginItem = titleBar.menu.findItem(R.id.menu_login)
            ?: titleBar.menu.add(0, R.id.menu_login, 0, R.string.login).apply {
                setIcon(R.drawable.ic_lucide_link_2)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            }
        loginItem.setIcon(R.drawable.ic_lucide_link_2)
        loginItem.title = context.getString(R.string.login)
        titleBar.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.menu_login) {
                callBack.showLogin()
                true
            } else {
                false
            }
        }
        updateTopBarLoginAction()
    }

    private fun updateTopBarLoginAction() = binding.run {
        titleBar.menu.bindSourceAction(ReadManga.bookSource)
        syncToolbarActionIconSize()
    }

    private fun topBarButtonSize(): Int {
        return resources.getDimensionPixelSize(R.dimen.read_top_bar_button_size)
    }

    private fun topBarIconSize(): Int {
        return resources.getDimensionPixelSize(R.dimen.read_top_bar_icon_size)
    }

    private fun configureTopBarFrostedGlass() = binding.run {
        if (!AppConfig.isEInkMode) {
            GlassStyle.toolbarButtons(titleBar.toolbar, dark = true)
            if (titleBarAddition.isVisible) {
                topGlass.configureToolbar(titleBar, titleBarShell, titleBarShellOverlay, bgColor)
            } else {
                titleBarGlassView.gone()
                titleBarShellOverlay.gone()
                titleBarShell.background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0xeb10191d.toInt(), 0x0010191d)
                )
                titleBar.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    private fun initAnimation() {
        menuTopIn.setAnimationListener(menuInListener)
        menuTopOut.setAnimationListener(menuOutListener)
    }

    fun runMenuOut(anim: Boolean = !AppConfig.isEInkMode) {
        if (isMenuOutAnimating) {
            return
        }
        if (this.isVisible) {
            hideChapterList(animate = false)
            if (anim) {
                binding.titleBarShell.startAnimation(menuTopOut)
            } else {
                menuOutListener.onAnimationStart(menuTopOut)
                menuOutListener.onAnimationEnd(menuTopOut)
            }
        }
    }

    fun runMenuIn(anim: Boolean = !AppConfig.isEInkMode) {
        this.visible()
        binding.titleBarShell.visible()
        if (anim) {
            binding.titleBarShell.startAnimation(menuTopIn)
        } else {
            menuInListener.onAnimationStart(menuTopIn)
            menuInListener.onAnimationEnd(menuTopIn)
        }
    }

    private fun bindEvent() = binding.run {
        vwMenuBg.setOnClickListener { if (!hideChapterList()) runMenuOut() }
        titleBar.toolbar.setOnClickListener {
            callBack.openBookInfoActivity()
        }
        val chapterViewClickListener = OnClickListener {
            val url = tvChapterUrl.tag as? String ?: return@OnClickListener
            if (url.isBlank()) return@OnClickListener
            context.startActivity<WebViewActivity> {
                val bookSource = ReadManga.bookSource
                putExtra("title", tvChapterName.text)
                putExtra("url", url)
                putExtra("sourceOrigin", bookSource?.bookSourceUrl)
                putExtra("sourceName", bookSource?.bookSourceName)
                putExtra("sourceType", bookSource?.getSourceType())
            }
        }
        val chapterViewLongClickListener = OnLongClickListener {
            val url = tvChapterUrl.tag as? String ?: return@OnLongClickListener true
            if (url.isNotBlank()) {
                context.alert(R.string.open_fun) {
                    setMessage(R.string.use_browser_open)
                    okButton {
                        context.openUrl(url)
                    }
                    noButton()
                }
            }
            true
        }
        tvChapterName.setOnClickListener(chapterViewClickListener)
        tvChapterName.setOnLongClickListener(chapterViewLongClickListener)
        tvChapterUrl.setOnClickListener(chapterViewClickListener)
        tvChapterUrl.setOnLongClickListener(chapterViewLongClickListener)

    }

    fun updatePageNumber(index: Int, count: Int) {
        val label = binding.tvMangaPage
        label.isVisible = count > 0
        val value = "${(index + 1).coerceAtMost(count)}/$count"
        if (label.text != value) label.text = value
    }

    fun upBookView() = binding.run {
        updateTopBarLoginAction()
        titleBar.title = null
        heading.text = ReadManga.curMangaChapter?.chapter?.title?.ifBlank { null } ?: ReadManga.book?.name
        tvChapterName.text = ReadManga.book?.name.orEmpty()
        tvChapterName.visible(tvChapterName.text.isNotBlank())
        ReadManga.curMangaChapter?.let {
            tvChapterUrl.text = it.chapter.title
            tvChapterUrl.tag = it.chapter.getAbsoluteURL()
            tvChapterUrl.visible()
        } ?: let {
            tvChapterUrl.tag = null
            tvChapterUrl.gone()
        }
    }

    interface CallBack {
        fun openBookInfoActivity()
        fun upSystemUiVisibility(menuIsVisible: Boolean)
        fun showLogin()
        fun skipToChapter(index: Int)
        fun onExpandedPanelVisibilityChanged()
    }
}
