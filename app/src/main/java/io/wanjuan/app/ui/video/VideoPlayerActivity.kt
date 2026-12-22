package io.wanjuan.app.ui.video

import io.wanjuan.app.ui.book.cache.showMediaCacheRange
import io.wanjuan.app.ui.book.IntroWebViewClient
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.view.textclassifier.TextClassifier
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import androidx.core.view.children
import androidx.core.view.isVisible
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.UiCorner
import android.graphics.Color
import android.content.res.ColorStateList
import androidx.core.view.WindowCompat
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import io.wanjuan.app.R
import io.wanjuan.app.ui.book.LinkedMedia
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.databinding.ActivityVideoPlayerBinding
import io.wanjuan.app.help.GlideImageGetter
import io.wanjuan.app.help.TextViewTagHandler
import io.wanjuan.app.help.WebCacheManager
import io.wanjuan.app.help.book.addType
import io.wanjuan.app.help.book.removeType
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.exoplayer.ExoPlayerHelper
import io.wanjuan.app.help.gsyVideo.VideoPlayer
import io.wanjuan.app.help.webView.PooledWebView
import io.wanjuan.app.help.webView.WebJsExtensions
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.nameCache
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.nameJava
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.nameSource
import io.wanjuan.app.help.webView.WebViewPool
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.backgroundColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.model.VideoPlay
import io.wanjuan.app.service.VideoPlayService
import io.wanjuan.app.ui.about.AppLogDialog
import io.wanjuan.app.model.SourceCallBack
import io.wanjuan.app.ui.book.cache.AudioCacheTaskManager
import io.wanjuan.app.ui.book.cache.CacheTaskStatus
import io.wanjuan.app.ui.book.cache.CacheManageViewModel
import io.wanjuan.app.ui.book.changesource.ChangeBookSourceDialog
import io.wanjuan.app.ui.book.info.BookInfoViewModel
import io.wanjuan.app.ui.book.source.edit.BookSourceEditActivity
import io.wanjuan.app.ui.book.toc.TocActivityResult
import io.wanjuan.app.ui.login.SourceLoginActivity
import io.wanjuan.app.ui.rss.favorites.RssFavoritesDialog
import io.wanjuan.app.ui.rss.source.edit.RssSourceEditActivity
import io.wanjuan.app.ui.video.config.SettingsDialog
import io.wanjuan.app.ui.widget.dialog.PhotoDialog
import io.wanjuan.app.ui.widget.text.ScrollTextView
import io.wanjuan.app.utils.StartActivityContract
import io.wanjuan.app.utils.applyNavigationBarMargin
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.observeEventSticky
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.setHtml
import io.wanjuan.app.utils.setMarkdown
import io.wanjuan.app.utils.setTintMutate
import io.wanjuan.app.utils.statusBarHeight
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.toggleSystemBar
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import io.wanjuan.app.utils.visible
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.glide.GlideImagesPlugin
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoPlayerActivity : VMBaseActivity<ActivityVideoPlayerBinding, VideoPlayerViewModel>(),
    RssFavoritesDialog.Callback,
    ChangeBookSourceDialog.CallBack {

    companion object {
        const val EXTRA_PREPARE_BOOK_INFO = "prepareBookInfo"
        private const val COLLAPSED_PANEL_HEIGHT_DP = 50
    }

    override val binding by viewBinding(ActivityVideoPlayerBinding::inflate)
    override val viewModel by viewModels<VideoPlayerViewModel>()
    private val cacheViewModel by viewModels<CacheManageViewModel>()
    private val bookInfoViewModel by viewModels<BookInfoViewModel>()
    private val videoHeading by lazy {
        TextView(this).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextAppearance(R.style.ReaderFloatingTitle)
            textSize = 17f
            setTextColor(Color.WHITE)
            binding.titleBar.title = null
            binding.titleBar.toolbar.addView(this, androidx.appcompat.widget.Toolbar.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 44.dpToPx(), Gravity.CENTER
            ))
        }
    }
    private val playerView: VideoPlayer by lazy { binding.playerView }
    private var starMenuItem: MenuItem? = null
    private var initIntroView = false
    private val introTextView by lazy {
        initIntroView = true
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.view_book_intro, binding.tvIntroContainer, false) as ScrollTextView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            view.revealOnFocusHint = false
        }
        view
    }
    private var pooledWebView: PooledWebView? = null
    private val imgAvailableWidth by lazy {
        val textView = introTextView
        textView.width - textView.paddingLeft - textView.paddingRight - 8.dpToPx()
    }
    private var initGetter = false
    private val glideImageGetter by lazy {
        initGetter = true
        GlideImageGetter(
            this,
            introTextView,
            lifecycle,
            imgAvailableWidth,
            VideoPlay.source?.getKey()
        )
    }

    private val textViewTagHandler by lazy {
        TextViewTagHandler(object : TextViewTagHandler.OnButtonClickListener {
            override fun onButtonClick(name: String, click: String) {
                viewModel.onButtonClick(this@VideoPlayerActivity, "info button $name" , click)
            }
        })
    }
    private var isNew = true
    private var isFullScreen = false
    private var isBottomPanelExpanded = false
    private var preparedVideoStarted = false
    private var detailTabIndex = 0
    private var orientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    private var menuCustomBtn: MenuItem? = null
    private val bookSourceEditResult =
        registerForActivityResult(StartActivityContract(BookSourceEditActivity::class.java)) {
            if (it.resultCode == RESULT_OK) {
                viewModel.upSource {
                    menuCustomBtn?.isVisible = (VideoPlay.source as? BookSource)?.customButton == true
                }
            }
        }
    private val rssSourceEditResult =
        registerForActivityResult(StartActivityContract(RssSourceEditActivity::class.java)) {
            if (it.resultCode == RESULT_OK) {
                viewModel.upSource()
            }
        }
    private val tocActivityResult = registerForActivityResult(TocActivityResult()) {
        it?.let {
            if (it[2] as Boolean) {
                VideoPlay.rememberEpisode()
                val durChapterPos = it[1] as Int
                VideoPlay.durVolumeIndex = it[3] as Int
                VideoPlay.chapterInVolumeIndex = it[4] as Int
                VideoPlay.upEpisodes()
                VideoPlay.resumeEpisode(durChapterPos)
                if (VideoPlay.episodes.isNullOrEmpty()) {
                    binding.chapters.visibility = View.GONE
                } else {
                    binding.chapters.visibility = View.VISIBLE
                    val adapter = binding.chapters.adapter as? ChapterAdapter
                    adapter?.updateData(VideoPlay.episodes)
                }
                upView()
                VideoPlay.startPlay(playerView)
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        binding.bottomPanelContainer.applyNavigationBarMargin(withInitialMargin = true)
        playerView.enlargeImageRes = R.drawable.ic_fullscreen
        isNew = intent.getBooleanExtra("isNew", true)
        setupPlayerView()
        setupBottomPanel()
        setupDetailTabs()
        if (isNew) {
            intent.getStringExtra("videoUrl")?.let {
                VideoPlay.videoUrl = it
                VideoPlay.singleUrl = true
            }
            intent.getStringExtra("videoTitle")?.let {
                videoHeading.text = it
                VideoPlay.videoTitle = it
            }
            val sourceKey = intent.getStringExtra("sourceKey")
            val sourceType = intent.getIntExtra("sourceType", 0)
            val bookUrl = intent.getStringExtra("bookUrl")
            val record = intent.getStringExtra("record")
            VideoPlay.inBookshelf = intent.getBooleanExtra("inBookshelf", true)
            if (intent.getBooleanExtra(EXTRA_PREPARE_BOOK_INFO, false)) {
                initView()
                prepareVideoBook()
            } else if (!VideoPlay.initSource(sourceKey, sourceType, bookUrl, record)) {
                finish()
                return
            } else {
                VideoPlay.startPlay(playerView)
                VideoPlay.saveRead(VideoPlay.durChapterPos)
                initView()
            }
        } else {
            VideoPlay.clonePlayState(playerView)
            playerView.setSurfaceToPlay()
            playerView.startAfterPrepared()
            videoHeading.text = VideoPlay.videoTitle
            initView()
        }
        upView()
        observeVideoCacheTasks()
        onBackPressedDispatcher.addCallback(this) {
            if (isFullScreen) {
                toggleFullScreen()
                return@addCallback
            }
            if (isBottomPanelExpanded) {
                setBottomPanelExpanded(false)
                return@addCallback
            }
            finish()
        }
    }

    private fun initView() {
        viewModel.upStarMenuData.observe(this) { upStarMenu() }
        binding.root.setBackgroundColor(0xff10191d.toInt())
        binding.bottomPanel.setBackgroundColor(Color.TRANSPARENT)
        binding.bottomPanelCollapsedBar.background = UiCorner.opaqueRounded(0xff243136.toInt(), 24f.dpToPx())
        binding.titleBar.setBackgroundColor(0xff10191d.toInt())
        binding.titleBar.setTextColor(Color.WHITE)
        binding.titleBar.setColorFilter(Color.WHITE)
        binding.titleBar.toolbar.minimumHeight = 68.dpToPx()
        GlassStyle.toolbarButtons(binding.titleBar.toolbar, dark = true)
        binding.detailTabs.background = null
        binding.tvName.setTextColor(Color.WHITE)
        binding.tvAuthor.setTextColor(0xffb8c4c3.toInt())
        binding.tvVideoSource.setTextColor(Color.WHITE)
        binding.tvVideoOrigin.setTextColor(0xffb8c4c3.toInt())
        binding.tvCollapsedEpisode.setTextColor(Color.WHITE)
        binding.btnCollapsedFloatWindow.setColorFilter(Color.WHITE)
        binding.btnExpandBottomPanelCollapse.setColorFilter(Color.WHITE)
        binding.autoNextEpisode.setTextColor(Color.WHITE)
        binding.autoNextEpisode.trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(0xff259274.toInt(), 0xff475152.toInt())
        )
        binding.autoNextEpisode.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        GlassStyle.pressFeedback(binding.btnExpandBottomPanelCollapse)
        GlassStyle.pressFeedback(binding.btnCollapsedFloatWindow)
        val book = VideoPlay.book
        if (book == null) {
            binding.bottomPanelContainer.invisible()
            return
        }
        binding.bottomPanelContainer.visible()
        videoHeading.text = book.name
        if (VideoPlay.episodes.orEmpty().size > 1 && detailTabIndex == 0 && binding.chapters.adapter == null) detailTabIndex = 1
        setBottomPanelExpanded(isBottomPanelExpanded)
        showBook(book)
        if (VideoPlay.episodes.isNullOrEmpty()) {
            binding.chapters.gone()
        } else {
            binding.chapters.visible()
            showToc(VideoPlay.episodes!!)
        }
        if (VideoPlay.volumes.isEmpty()) {
            binding.volumes.gone()
        } else {
            binding.volumes.visible()
            showVolumes(VideoPlay.volumes)
        }
        selectVideoDetailTab(detailTabIndex)
        updateCollapsedEpisodeText()
    }

    private fun setupRates() = with(binding) {
        playbackRates.background = UiCorner.opaqueRounded(0xff1d262a.toInt(), 23f.dpToPx())
        fun select(rate: Float) {
            playbackRates.children.forEach { child ->
                val label = child as TextView
                val selected = label.tag == rate
                label.isSelected = selected
                label.background = if (selected) WindowStyle.filledBackground(0xff436659.toInt(), 20f.dpToPx()) else null
                label.setTextColor(Color.WHITE)
            }
        }
        listOf(.75f, 1f, 1.25f, 1.5f, 2f).forEach { rate ->
            val label = TextView(this@VideoPlayerActivity).apply {
                tag = rate
                text = rate.toString().removeSuffix(".0") + "×"
                textSize = 14f
                gravity = Gravity.CENTER
                GlassStyle.pressFeedback(this)
                setOnClickListener { playerView.selectRate(rate) }
            }
            playbackRates.addView(label, LinearLayout.LayoutParams(0, -1, 1f))
        }
        playerView.onRateChanged = ::select
        select(1f)
        autoNextEpisode.isChecked = VideoPlay.autoNextEpisode
        autoNextEpisode.setOnCheckedChangeListener { _, checked -> VideoPlay.autoNextEpisode = checked }
    }

    private fun setupBottomPanel() {
        setupRates()
        binding.collapsedStatusBarSpacer.layoutParams =
            binding.collapsedStatusBarSpacer.layoutParams.apply {
                height = statusBarHeight
            }
        val showDetails = resources.configuration.screenHeightDp >= 600 &&
            (intent.hasExtra("bookUrl") || intent.getBooleanExtra(EXTRA_PREPARE_BOOK_INFO, false))
        setBottomPanelExpanded(showDetails)
        binding.bottomPanelCollapsedBar.setOnClickListener {
            setBottomPanelExpanded(true)
        }
        binding.btnCollapsedFloatWindow.setOnClickListener {
            startFloatingWindow()
        }
        binding.btnExpandBottomPanelCollapse.setOnClickListener {
            setBottomPanelExpanded(false)
        }
        binding.titleBar.toolbar.setOnClickListener {
            setBottomPanelExpanded(false)
        }
    }

    private fun setBottomPanelExpanded(expanded: Boolean) {
        isBottomPanelExpanded = expanded
        binding.titleBar.visibility = if (expanded) View.VISIBLE else View.GONE
        binding.collapsedStatusBarSpacer.visibility = if (expanded) View.GONE else View.VISIBLE
        binding.bottomPanel.visibility = if (expanded) View.VISIBLE else View.GONE
        binding.bottomPanelCollapsed.visibility = if (expanded) View.GONE else View.VISIBLE
        binding.bottomPanelContainer.layoutParams =
            (binding.bottomPanelContainer.layoutParams as LinearLayout.LayoutParams).apply {
                height = if (expanded) 0 else COLLAPSED_PANEL_HEIGHT_DP.dpToPx()
                weight = if (expanded) 1f else 0f
            }
        binding.root.post {
            updatePlayerViewSize(expanded)
        }
        if (!expanded) {
            updateCollapsedEpisodeText()
        }
    }

    private fun updatePlayerViewSize(panelExpanded: Boolean) {
        val rootHeight = binding.root.height
        if (rootHeight <= 0) {
            binding.root.post {
                updatePlayerViewSize(panelExpanded)
            }
            return
        }
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val videoWidth = playerView.currentVideoWidth
        val videoHeight = playerView.currentVideoHeight
        val aspectRatio = if (videoWidth > 0 && videoHeight > 0) {
            videoHeight.toFloat() / videoWidth.toFloat()
        } else {
            9f / 16f
        }
        val targetHeight = if (panelExpanded) {
            (screenWidth * aspectRatio).toInt()
        } else {
            val containerMarginBottom =
                (binding.bottomPanelContainer.layoutParams as? LinearLayout.LayoutParams)
                    ?.bottomMargin ?: 0
            rootHeight - statusBarHeight - COLLAPSED_PANEL_HEIGHT_DP.dpToPx() - containerMarginBottom
        }
        val maxHeight = if (panelExpanded) screenHeight / 2 else screenHeight
        playerView.layoutParams = playerView.layoutParams.apply {
            width = screenWidth
            height = targetHeight.coerceAtMost(maxHeight).coerceAtLeast(screenWidth * 9 / 16)
        }
    }

    private fun updateCollapsedEpisodeText() {
        val total = VideoPlay.episodes?.size?.takeIf { it > 0 }
            ?: VideoPlay.toc?.count { !it.isVolume }?.takeIf { it > 0 }
            ?: if (VideoPlay.singleUrl) 1 else 0
        val current = if (total > 0) {
            (VideoPlay.chapterInVolumeIndex + 1).coerceIn(1, total)
        } else {
            0
        }
        binding.tvCollapsedEpisode.text = "$current/$total"
    }

    private fun setupDetailTabs() {
        binding.videoSummary.setOnClickListener { selectVideoDetailTab(0) }
        binding.tabIntro.setOnClickListener { selectVideoDetailTab(0) }
        binding.tabToc.setOnClickListener { selectVideoDetailTab(1) }
        binding.tabInfo.setOnClickListener { selectVideoDetailTab(2) }
        selectVideoDetailTab(0)
    }

    private fun selectVideoDetailTab(index: Int) {
        detailTabIndex = index.coerceIn(0, 2)
        binding.episodeHeader.isVisible = detailTabIndex == 1
        binding.detailTabs.isVisible = detailTabIndex != 1
        binding.panelIntro.visibility = if (detailTabIndex == 0) View.VISIBLE else View.GONE
        binding.chaptersContainer.visibility = if (detailTabIndex == 1) View.VISIBLE else View.GONE
        binding.panelInfo.visibility = if (detailTabIndex == 2) View.VISIBLE else View.GONE
        val tabs = listOf(binding.tabIntro, binding.tabToc, binding.tabInfo)
        tabs.forEachIndexed { tabIndex, tab ->
            val selected = tabIndex == detailTabIndex
            tab.isSelected = selected
            tab.background = if (selected) UiCorner.opaqueRounded(0x2273e7c2, 20f.dpToPx()) else null
            tab.setTextColor(if (selected) 0xff8ce2cf.toInt() else 0xffc3cecb.toInt())
        }
    }

    private fun prepareVideoBook() {
        bookInfoViewModel.bookData.observe(this) { book ->
            if (preparedVideoStarted) {
                return@observe
            }
            videoHeading.text = book.name
            VideoPlay.book = book
            invalidateOptionsMenu()
            VideoPlay.source = bookInfoViewModel.bookSource
            VideoPlay.inBookshelf = bookInfoViewModel.inBookshelf
            initView()
        }
        bookInfoViewModel.chapterListData.observe(this) { chapters ->
            val book = bookInfoViewModel.getBook(false) ?: return@observe
            if (preparedVideoStarted || chapters.isEmpty()) {
                return@observe
            }
            preparedVideoStarted = true
            VideoPlay.book = book
            invalidateOptionsMenu()
            VideoPlay.source = bookInfoViewModel.bookSource
            VideoPlay.inBookshelf = bookInfoViewModel.inBookshelf
            VideoPlay.toc = chapters
            VideoPlay.volumes.clear()
            chapters.forEach { chapter ->
                if (chapter.isVolume) {
                    VideoPlay.volumes.add(chapter)
                }
            }
            VideoPlay.chapterInVolumeIndex = book.chapterInVolumeIndex
            VideoPlay.durVolumeIndex = book.durVolumeIndex
            VideoPlay.durChapterPos = book.durChapterPos
            VideoPlay.upEpisodes()
            lifecycleScope.launch(IO) {
                if (!VideoPlay.inBookshelf) {
                    book.addType(BookType.notShelf)
                }
                book.removeType(BookType.text, BookType.audio, BookType.image)
                book.addType(BookType.video)
                book.save()
                appDb.bookChapterDao.delByBook(book.bookUrl)
                appDb.bookChapterDao.insert(*chapters.toTypedArray())
            }
            SourceCallBack.callBackBook(
                SourceCallBack.START_READ,
                VideoPlay.source as? BookSource,
                book,
                VideoPlay.chapter
            )
            initView()
            upView()
            VideoPlay.startPlay(playerView)
            VideoPlay.saveRead(VideoPlay.durChapterPos)
        }
        bookInfoViewModel.initData(intent)
    }

    private fun showBook(book: Book) {
        binding.run {
            tvName.text = book.name
            book.getRealAuthor().takeIf { it.isNotEmpty() }?.let {
                tvAuthor.text = it
            } ?: tvAuthor.gone()
            showBookIntro(book)
            showSourceInfo(book)
            setupSourceActions(book)
        }
    }

    private fun showSourceInfo(book: Book) {
        val sourceName = when (val source = VideoPlay.source) {
            is BookSource -> source.bookSourceName.ifBlank { source.bookSourceUrl }
            is RssSource -> source.sourceName.ifBlank { source.sourceUrl }
            else -> book.origin
        }.ifBlank { getString(R.string.error_no_source) }
        binding.tvVideoSource.text = getString(R.string.origin_format, sourceName)
        binding.tvVideoOrigin.text = book.originName.ifBlank { book.origin }
    }

    private fun setupSourceActions(book: Book) {
        val source = VideoPlay.source
        binding.btnChangeSource.setOnClickListener {
            showDialogFragment(ChangeBookSourceDialog(book.name, book.author))
        }
        binding.btnEditSource.setOnClickListener {
            source?.let { s ->
                when (s) {
                    is BookSource -> bookSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                    is RssSource -> rssSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                }
            }
        }
        binding.llLoginSource.visibility =
            if (source?.loginUrl.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.btnLoginSource.setOnClickListener {
            source?.let { s ->
                when (s) {
                    is BookSource -> startActivity<SourceLoginActivity> {
                        putExtra("bookType", BookType.video)
                    }
                    is RssSource -> startActivity<SourceLoginActivity> {
                        putExtra("type", "rssSource")
                        putExtra("key", s.getKey())
                    }
                }
            }
        }
    }

    private fun showBookIntro(book: Book) {
        val intro = book.getDisplayIntro()
        val summary = intro?.trim()?.takeUnless { it.startsWith("<") }
        binding.videoSummary.text = summary
        binding.videoSummary.isVisible = !summary.isNullOrEmpty()
        if (intro?.startsWith("<useweb>") == true) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 8) {
                introTextView.text = intro
                return
            }
            val html = intro.substring(8, lastIndex)
            val pooledWebView = this.pooledWebView ?: let{
                val pooledWebView = WebViewPool.acquire(this)
                val webView = pooledWebView.realWebView
                webView.onResume()
                webView.webViewClient = IntroWebViewClient(binding.root) {
                    binding.tvIntroContainer.requestLayout()
                }
                webView.addJavascriptInterface(WebCacheManager, nameCache)
                VideoPlay.source?.let {
                    webView.addJavascriptInterface(it, nameSource)
                    val webJsExtensions = WebJsExtensions(it, null, webView)
                    webView.addJavascriptInterface(webJsExtensions, nameJava)
                }
                pooledWebView
            }
            val webView = pooledWebView.realWebView
            if (initIntroView || this.pooledWebView == null) {
                initIntroView = false
                this.pooledWebView = pooledWebView
                binding.tvIntroContainer.removeAllViews()
                binding.tvIntroContainer.addView(webView)
            }
            val bookUrl = VideoPlay.book?.bookUrl
                ?.takeIf { it.startsWith("http", true) }
                ?.substringBefore(",")
            webView.loadDataWithBaseURL(bookUrl, html, "text/html", "utf-8", bookUrl)
            return
        }
        if (!initIntroView || pooledWebView != null) {
            destroyWeb()
            binding.tvIntroContainer.removeAllViews()
            binding.tvIntroContainer.addView(introTextView)
        }
        if (intro.isNullOrBlank()) {
            return
        }
        val tvIntro = introTextView
        tvIntro.setTextColor(0xffb8c4c3.toInt())
        if (intro.startsWith("<usehtml>")) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 9) {
                tvIntro.text = intro
                return
            }
            val html = intro.substring(9, lastIndex)
            tvIntro.setHtml(
                html,
                glideImageGetter,
                textViewTagHandler,
                imgOnLongClickListener = {
                    showDialogFragment(PhotoDialog(it, VideoPlay.source?.getKey()))
                },
                imgOnClickListener = {
                    viewModel.onButtonClick(this@VideoPlayerActivity, "info image" , it)
                }
            )
        } else if (intro.startsWith("<md>")) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 4) {
                tvIntro.text = intro
                return
            }
            val mark = intro.substring(4, lastIndex)
            lifecycleScope.launch {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    tvIntro.setTextClassifier(TextClassifier.NO_OP)
                }
                val context = this@VideoPlayerActivity
                val markwon: Markwon
                val markdown = withContext(IO) {
                    markwon = Markwon.builder(context)
                        .usePlugin(
                            GlideImagesPlugin.create(
                                Glide.with(context)
                                    .applyDefaultRequestOptions(
                                        RequestOptions()
                                            .override(imgAvailableWidth)
                                            .encodeQuality(88)
                                    )
                            )
                        )
                        .usePlugin(HtmlPlugin.create())
                        .usePlugin(TablePlugin.create(context))
                        .build()
                    markwon.toMarkdown(mark)
                }
                tvIntro.setMarkdown(
                    markwon,
                    markdown,
                    imgOnLongClickListener = { source ->
                        showDialogFragment(PhotoDialog(source, VideoPlay.source?.getKey()))
                    }
                )
            }
        } else {
            tvIntro.text = intro
        }
    }

    private fun showToc(toc: List<BookChapter>) {
        val recyclerView = binding.chapters
        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        recyclerView.layoutManager = layoutManager
        val adapter = ChapterAdapter(
            chapters = toc,
            selectedPosition = VideoPlay.chapterInVolumeIndex,
            isVolume = false,
            isCached = { chapter -> ExoPlayerHelper.isMediaCached(chapter.resourceUrl) }
        ) { chapter, index ->
            if (index != VideoPlay.chapterInVolumeIndex) {
                VideoPlay.selectEpisode(index)
                upEpisodesView()
                VideoPlay.startPlay(playerView)
            }
        }
        recyclerView.adapter = adapter
        scrollToDurChapter(recyclerView, VideoPlay.chapterInVolumeIndex)
    }

    private fun showVolumes(volumes: List<BookChapter>) {
        val recyclerView = binding.volumes
        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerView.layoutManager = layoutManager
        val adapter = ChapterAdapter(
            chapters = volumes,
            selectedPosition = VideoPlay.durVolumeIndex,
            isVolume = true
        ) { chapter, index ->
            if (index != VideoPlay.durVolumeIndex) {
                VideoPlay.rememberEpisode()
                VideoPlay.durVolumeIndex = index
                VideoPlay.chapterInVolumeIndex = 0
                VideoPlay.upEpisodes()
                if (VideoPlay.episodes.isNullOrEmpty()) {
                    binding.chapters.visibility = View.GONE
                } else {
                    binding.chapters.visibility = View.VISIBLE
                    val adapter = binding.chapters.adapter as? ChapterAdapter
                    adapter?.updateData(VideoPlay.episodes)
                }
                VideoPlay.resumeEpisode()
                upView()
                VideoPlay.startPlay(playerView)
            }
        }
        recyclerView.adapter = adapter
        scrollToDurChapter(recyclerView, VideoPlay.durVolumeIndex)
    }

    private fun scrollToDurChapter(recyclerView: RecyclerView, index: Int) {
        recyclerView.postDelayed({
            val layoutManager = recyclerView.layoutManager as? LinearLayoutManager
            layoutManager?.scrollToPositionWithOffset(index.coerceAtLeast(0), 0)
            val adapter = recyclerView.adapter as? ChapterAdapter
            adapter?.updateSelectedPosition(index)
        }, 200)
    }

    override val oldBook: Book?
        get() = VideoPlay.book

    override fun changeTo(source: BookSource, book: Book, toc: List<BookChapter>) {
        VideoPlay.book = book
        VideoPlay.source = source
        VideoPlay.toc = toc
        VideoPlay.volumes.clear()
        toc.forEach { chapter ->
            if (chapter.isVolume) {
                VideoPlay.volumes.add(chapter)
            }
        }
        VideoPlay.durVolumeIndex = book.durVolumeIndex
        VideoPlay.chapterInVolumeIndex = book.chapterInVolumeIndex
        VideoPlay.upEpisodes()
        initView()
        upView()
        VideoPlay.resumeEpisode(book.durChapterPos)
        VideoPlay.startPlay(playerView)
    }

    private fun upView() {
        upEpisodesView()
        upVolumesView()
        updateCollapsedEpisodeText()
    }

    private fun upEpisodesView() {
        val episodes = VideoPlay.episodes.orEmpty()
        binding.autoNextEpisode.visibility = if (episodes.size > 1) View.VISIBLE else View.GONE
        val episode = episodes.getOrNull(VideoPlay.chapterInVolumeIndex)
        binding.playingTitle.isVisible = episode != null && episode.title != VideoPlay.book?.name
        binding.playingTitle.text = episode?.title
        videoHeading.text = VideoPlay.book?.name ?: VideoPlay.videoTitle
        if (!VideoPlay.episodes.isNullOrEmpty()) {
            scrollToDurChapter(binding.chapters, VideoPlay.chapterInVolumeIndex)
        }
    }

    private fun upVolumesView() {
        if (!VideoPlay.volumes.isEmpty()) {
            scrollToDurChapter(binding.volumes, VideoPlay.durVolumeIndex)
        }
    }

    private fun toggleFullScreen() {
        isFullScreen = !isFullScreen
        toggleSystemBar(!isFullScreen)
        if (isFullScreen) {
            orientation = requestedOrientation
            requestedOrientation = if (VideoPlay.isPortraitVideo) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT //竖屏
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE //横屏
            }
            supportActionBar?.hide()
            binding.bottomPanelContainer.gone()
            playerView.startWindowFullscreen(this, false, false)
        } else {
            requestedOrientation = orientation
            supportActionBar?.show()
            if (VideoPlay.book != null) {
                binding.bottomPanelContainer.visible()
                setBottomPanelExpanded(isBottomPanelExpanded)
                selectVideoDetailTab(detailTabIndex)
            }
            playerView.postDelayed({
                playerView.backFromFull(this)
            }, if (VideoPlay.isPortraitVideo) 300 else 0)
            upView()
        }
    }


    @Suppress("DEPRECATION")
    @SuppressLint("SwitchIntDef")
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isFullScreen) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN)
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN)
            when (newConfig.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> {
                    if (!VideoPlay.isPortraitVideo) {
                        toggleFullScreen()
                    }
                }
                Configuration.ORIENTATION_PORTRAIT -> {
                    if (VideoPlay.isPortraitVideo) {
                        toggleFullScreen()
                    }
                }
            }
        }
    }

    private fun setupPlayerView() {
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val layoutParams = playerView.layoutParams
        layoutParams.width = screenWidth
        val videoWidth = playerView.currentVideoWidth
        val videoHeight = playerView.currentVideoHeight
        val height = if (videoWidth > 0 && videoHeight > 0) (screenWidth * videoHeight / videoWidth) else (screenWidth * 9 / 16) //默认16:9
        //高度不超过一半屏幕
        layoutParams.height = if (height < screenHeight / 2) height else screenHeight / 2
        playerView.layoutParams = layoutParams
        updatePlayerViewSize(isBottomPanelExpanded)
        playerView.isNeedOrientationUtils = false //关闭自带的屏幕方向控制
        playerView.fullscreenButton.setOnClickListener { toggleFullScreen() }
        playerView.setBackFromFullScreenListener { toggleFullScreen() }
        playerView.setVideoAllCallBack(object : GSYSampleCallBack() {
            @SuppressLint("SourceLockedOrientationActivity")
            override fun onPrepared(url: String?, vararg objects: Any?) {
                super.onPrepared(url, *objects)
                setVideoKeepScreenOn(true)
                playerView.post {
                    val player = playerView.getCurrentPlayer()
                    if (VideoPlay.lockCurScreen &&  !player.getLockCurScreen()) {
                        player.lockTouchLogic()
                    }
                    //根据实际视频比例再次调整
                    val videoWidth = playerView.currentVideoWidth
                    val videoHeight = playerView.currentVideoHeight
                    if (videoWidth > 0 && videoHeight > 0) {
                        val layoutParams = playerView.layoutParams
                        val parentWidth = playerView.width
                        val aspectRatio = videoHeight.toFloat() / videoWidth.toFloat()
                        val isPortraitVideo = if (aspectRatio > 1.2) true else false
                        VideoPlay.isPortraitVideo = isPortraitVideo
                        if (isFullScreen && isPortraitVideo) {
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT //提前进入了全屏，并且默认横屏了，纠正回来
                            return@post
                        }
                        if (VideoPlay.startFull && VideoPlay.autoPlay && !isFullScreen) {
                            toggleFullScreen()
                            return@post
                        }
                        val height = (parentWidth * aspectRatio).toInt()
                        val displayMetrics = resources.displayMetrics
                        val screenHeight = displayMetrics.heightPixels
                        //高度不超过一半屏幕
                        layoutParams.height = if (height < screenHeight / 2) height else screenHeight / 2
                        playerView.layoutParams = layoutParams
                        updatePlayerViewSize(isBottomPanelExpanded)
                    }
                }
            }

            override fun onClickStartIcon(url: String?, vararg objects: Any?) {
                setVideoKeepScreenOn(true)
            }

            override fun onClickResume(url: String?, vararg objects: Any?) {
                setVideoKeepScreenOn(true)
            }

            override fun onClickStop(url: String?, vararg objects: Any?) {
                setVideoKeepScreenOn(false)
            }

            override fun onAutoComplete(url: String?, vararg objects: Any?) {
                setVideoKeepScreenOn(false)
            }
        })
    }

    private fun setVideoKeepScreenOn(enable: Boolean) {
        if (enable) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.video_play, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menuCustomBtn = menu.findItem(R.id.menu_custom_btn)?.also {
            it.isVisible = (VideoPlay.source as? BookSource)?.customButton == true
        }
        starMenuItem = menu.findItem(R.id.menu_rss_star)
        updateVideoMenu(menu)
        menu.findItem(R.id.menu_video_cache)?.icon?.setTintMutate(Color.WHITE)
        upStarMenu()
        return super.onPrepareOptionsMenu(menu)
    }

    private fun upStarMenu() {
        if (VideoPlay.rssStar != null) {
            starMenuItem?.isVisible = true
            starMenuItem?.setIcon(R.drawable.ic_star)
            starMenuItem?.setTitle(R.string.in_favorites)
            starMenuItem?.icon?.setTintMutate(Color.WHITE)
        } else if(VideoPlay.rssRecord != null) {
            starMenuItem?.isVisible = true
            starMenuItem?.setIcon(R.drawable.ic_star_border)
            starMenuItem?.setTitle(R.string.out_favorites)
            starMenuItem?.icon?.setTintMutate(Color.WHITE)
        } else {
            starMenuItem?.isVisible = false
        }
    }

    private fun updateVideoMenu(menu: Menu) {
        LinkedMedia.update(this, menu, VideoPlay.book)
        val hasBook = VideoPlay.book != null
        val source = VideoPlay.source
        menu.setGroupVisible(R.id.video_detail_actions, hasBook)
        menu.findItem(R.id.menu_video_cache)?.isVisible = hasBook
        menu.findItem(R.id.menu_view_toc)?.isVisible = hasBook
        menu.findItem(R.id.menu_refresh_chapter)?.isVisible = hasBook && source is BookSource
        menu.findItem(R.id.menu_refresh_chapter)?.isEnabled = VideoPlay.chapter != null
        menu.findItem(R.id.menu_login)?.isVisible = !source?.loginUrl.isNullOrBlank()
        menu.findItem(R.id.menu_edit_source)?.isVisible = source is BookSource || source is RssSource
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        updateVideoMenu(menu)
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_linked_media, R.id.menu_edit_media_link -> {
                LinkedMedia.open(this, VideoPlay.book, item.itemId == R.id.menu_edit_media_link)
                return true
            }
            R.id.menu_video_intro -> selectVideoDetailTab(0)
            R.id.menu_video_info -> selectVideoDetailTab(2)
            R.id.menu_video_collapse -> setBottomPanelExpanded(false)
            R.id.menu_custom_btn -> {
                (VideoPlay.source as? BookSource)?.let {source ->
                    VideoPlay.book?.let { book ->
                        SourceCallBack.callBackBtn(
                            this,
                            SourceCallBack.CLICK_CUSTOM_BUTTON,
                            source,
                            book,
                            VideoPlay.chapter,
                            BookType.video
                        )
                    }
                }
            }
            R.id.menu_rss_star -> (VideoPlay.rssStar ?: VideoPlay.rssRecord?.toStar())?.let {
                showDialogFragment(RssFavoritesDialog(it, VideoPlay.rssStar != null))
            }
            R.id.menu_float_window -> startFloatingWindow()
            R.id.menu_config_settings -> showDialogFragment(SettingsDialog())
            R.id.menu_login -> VideoPlay.source?.let {s ->
               when (s) {
                    is BookSource -> {
                        startActivity<SourceLoginActivity> {
                            putExtra("bookType", BookType.video)
                        }
                    }
                    is RssSource -> {
                        startActivity<SourceLoginActivity> {
                            putExtra("type", "rssSource")
                            putExtra("key", s.getKey())
                        }
                    }
                }
            }

            R.id.menu_copy_video_url -> {
                val url = VideoPlay.videoUrl
                if (url.isNullOrBlank()){
                    this.toastOnUi("暂无播放地址")
                    return true
                }
                VideoPlay.book?.let {
                    SourceCallBack.callBackBtn(
                        this,
                        SourceCallBack.CLICK_COPY_PLAY_URL,
                        VideoPlay.source as? BookSource,
                        it,
                        VideoPlay.chapter,
                        BookType.video,
                        url
                    ) {
                        sendToClip(url)
                    }
                }
            }
            R.id.menu_video_cache -> VideoPlay.book?.let {
                showMediaCacheRange(it, VideoPlay.toc?.size ?: 0, cacheViewModel, video = true)
            }
            R.id.menu_view_toc -> {
                VideoPlay.book?.bookUrl?.let {
                    tocActivityResult.launch(it)
                }
            }
            R.id.menu_refresh_chapter -> {
                VideoPlay.refreshCurrentChapter(playerView)
            }
            R.id.menu_open_other_video_player -> {
                val url = VideoPlay.videoUrl
                if (url.isNullOrBlank()){
                    this.toastOnUi("暂无播放地址")
                    return true
                }
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(url.toUri(), "video/*")
                }
                startActivity(intent)
            }
            R.id.menu_edit_source -> VideoPlay.source?.let {s  ->
                when (s) {
                    is BookSource -> bookSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                    is RssSource -> rssSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                }
            }

            R.id.menu_log -> showDialogFragment<AppLogDialog>()
        }
        return super.onCompatOptionsItemSelected(item)
    }

    private fun observeVideoCacheTasks() {
        lifecycleScope.launch {
            AudioCacheTaskManager.states.collectLatest { states ->
                val bookUrl = VideoPlay.book?.bookUrl ?: return@collectLatest
                val state = states[bookUrl] ?: return@collectLatest
                if (!state.active && state.status.isTerminalForVideoCacheRefresh()) {
                    refreshVideoCacheState(bookUrl)
                }
            }
        }
    }

    private suspend fun refreshVideoCacheState(bookUrl: String) {
        val chapters = withContext(IO) {
            appDb.bookChapterDao.getChapterList(bookUrl)
        }
        if (chapters.isEmpty()) return
        VideoPlay.toc = chapters
        invalidateOptionsMenu()
        VideoPlay.volumes.clear()
        chapters.forEach { chapter ->
            if (chapter.isVolume) {
                VideoPlay.volumes.add(chapter)
            }
        }
        VideoPlay.upEpisodes()
        (binding.chapters.adapter as? ChapterAdapter)?.updateData(VideoPlay.episodes)
        (binding.volumes.adapter as? ChapterAdapter)?.updateData(VideoPlay.volumes)
        updateCollapsedEpisodeText()
    }

    private fun startFloatingWindow() {
        VideoPlay.savePlayState(playerView)
        // 启动悬浮窗服务
        val intent = Intent(this, VideoPlayService::class.java).apply {
            putExtra("isNew", false)
        }
        ContextCompat.startForegroundService(this, intent)
        playerView.needDestroy = false
        finish() //如果在播放器复刻前活动被销毁，会导致状态继承异常（这里服务创建很快，没发现异常）
    }

    override fun observeLiveBus() {

        observeEventSticky<String>(EventBus.VIDEO_SUB_TITLE) {
            videoHeading.text = VideoPlay.book?.name ?: it
            if (VideoPlay.book != null) binding.playingTitle.text = it
        }

        observeEvent<ArrayList<Int>>(EventBus.UP_VIDEO_INFO) {
            it.forEach { value ->
                when (value) {
                    1 -> upEpisodesView()
                }
            }
            updateCollapsedEpisodeText()
        }

    }

    override fun finish() {
        val book = VideoPlay.book ?: return super.finish()
        if (VideoPlay.inBookshelf) {
            callBackBookEnd()
            return super.finish()
        }
        if (!AppConfig.showAddToShelfAlert) {
            callBackBookEnd()
            viewModel.removeFromBookshelf { super.finish() }
        } else {
            alert(title = getString(R.string.add_to_bookshelf)) {
                setMessage(getString(R.string.check_add_bookshelf, book.name))
                okButton {
                    VideoPlay.book?.removeType(BookType.notShelf)
                    VideoPlay.book?.save()
                    VideoPlay.inBookshelf = true
                    setResult(RESULT_OK)
                }
                noButton {
                    callBackBookEnd()
                    viewModel.removeFromBookshelf { super.finish() }
                }
            }
        }
    }

    private fun callBackBookEnd() {
        SourceCallBack.callBackBook(SourceCallBack.END_READ, VideoPlay.source as BookSource?, VideoPlay.book, VideoPlay.chapter)
    }

    override fun updateFavorite(title: String?, group: String?) {
        viewModel.updateFavorite(title, group)
    }

    override fun deleteFavorite() {
        viewModel.delFavorite()
    }

    override fun onStart() {
        super.onStart()
        if (initGetter) {
            glideImageGetter.start()
        }
    }

    override fun onStop() {
        super.onStop()
        if (initGetter) {
            glideImageGetter.stop()
        }
    }

    override fun onDestroy() {
        destroyWeb()
        super.onDestroy()
        if (initGetter) {
            glideImageGetter.clear()
        }
        VideoPlay.saveRead()
        VideoPlay.stopLoading()
        playerView.getCurrentPlayer().release()
        setVideoKeepScreenOn(false)
    }

    private fun destroyWeb() {
        pooledWebView?.let { WebViewPool.release(it) }
        pooledWebView = null
    }
}

private fun CacheTaskStatus.isTerminalForVideoCacheRefresh(): Boolean {
    return this == CacheTaskStatus.COMPLETED ||
        this == CacheTaskStatus.PAUSED ||
        this == CacheTaskStatus.CANCELLED ||
        this == CacheTaskStatus.FAILED
}
