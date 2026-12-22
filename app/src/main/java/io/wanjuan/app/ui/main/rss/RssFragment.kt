package io.wanjuan.app.ui.main.rss

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.core.content.res.ResourcesCompat
import io.wanjuan.app.ui.rss.read.ReadRss
import io.wanjuan.app.ui.rss.source.manage.RssSourceActivity
import io.wanjuan.app.utils.applyMainBottomBarPadding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.isVisible
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.applyMistHeader
import io.wanjuan.app.base.VMBaseFragment
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.SourceType
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.databinding.FragmentRssBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.source.sortUrls
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.ui.browser.WebViewActivity
import io.wanjuan.app.ui.login.SourceLoginActivity
import io.wanjuan.app.ui.main.MainFragmentInterface
import io.wanjuan.app.ui.main.updateSourceTitleWidth
import io.wanjuan.app.ui.rss.article.RssArticlesFragment
import io.wanjuan.app.ui.rss.article.RssSortActivity
import io.wanjuan.app.ui.rss.article.RssSortViewModel
import io.wanjuan.app.ui.rss.favorites.RssFavoritesActivity
import io.wanjuan.app.ui.widget.SourceSelectDialog
import io.wanjuan.app.utils.applyStatusBarPadding
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.flowWithLifecycleAndDatabaseChange
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.navigationBarHeight
import io.wanjuan.app.utils.setOnApplyWindowInsetsListenerCompat
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.visible
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * 订阅界面
 */
class RssFragment() : VMBaseFragment<RssViewModel>(R.layout.fragment_rss), MainFragmentInterface {

    constructor(position: Int) : this() {
        val bundle = Bundle()
        bundle.putInt("position", position)
        arguments = bundle
    }

    override val position: Int? get() = arguments?.getInt("position")

    private val binding by viewBinding(FragmentRssBinding::bind)
    override val viewModel by viewModels<RssViewModel>()
    private val sortHostViewModel by viewModels<RssSortViewModel>()
    private var rssWebView: WebView? = null
    private var selectedRssSource: RssSource? = null
    private val rssSources = mutableListOf<RssSource>()
    private val currentSorts = mutableListOf<Pair<String, String>>()
    private var selectedTagIndex = 0
    private var webSourceVersion = 0L
    private var lastRenderedWebSourceUrl: String? = null

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        view.applyMistHeader()
        with(binding) {
            GlassStyle.control(llRssSourceSelect)
            listOf(btnRssSourceSearch, btnRssSourceStar, btnRssSourceRefresh, btnRssSourceLogin).forEach { GlassStyle.control(it) }
            rvRssTags.useUnderlineStyle()
        }
        setupSubscriptions()
        applyWebContainerBottomPadding()
        bindRssActions()
        observeRssSources()
    }

    override fun onDestroyView() {
        webSourceVersion += 1
        lastRenderedWebSourceUrl = null
        rssWebView?.let { webView ->
            binding.rssWebContainer.removeView(webView)
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        rssWebView = null
        super.onDestroyView()
    }

    private fun bindRssActions() {
        binding.llRssSourceRow.applyStatusBarPadding(withInitialPadding = true)
        binding.root.setColorSchemeColors(accentColor)
        binding.root.setProgressViewOffset(true, (-28).dpToPx(), 56.dpToPx())
        binding.root.setOnChildScrollUpCallback { _, _ ->
            currentRssScrollTarget()?.canScrollVertically(-1) == true
        }
        val updateSourceNameWidth = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateRssSourceNameWidth()
        }
        binding.llRssSourceRow.addOnLayoutChangeListener(updateSourceNameWidth)
        binding.llRssSourceRow.post(::updateRssSourceNameWidth)
        binding.root.setOnRefreshListener {
            refreshCurrentRssContent()
        }
        binding.llRssSourceSelect.setOnClickListener {
            showSourceSelector()
        }
        binding.btnRssSourceLogin.setOnClickListener {
            selectedRssSource?.let(::openSelectedRssSourceAction)
        }
        binding.btnRssSourceStar.setOnClickListener {
            startActivity<RssFavoritesActivity>()
        }
        binding.btnRssSourceRefresh.setOnClickListener {
            refreshCurrentRssContent(forceWebRefresh = true)
        }
        binding.btnRssSourceSearch.setOnClickListener {
            openRssSearch()
        }
        binding.rvRssTags.setOnTagClickListener { index ->
            if (index == selectedTagIndex) return@setOnTagClickListener
            selectedTagIndex = index
            binding.rvRssTags.setSelectedIndex(index)
            renderCurrentSort()
        }
    }

    private fun updateRssSourceNameWidth() = with(binding) {
        tvRssSourceSelect.updateSourceTitleWidth(
            llRssSourceRow,
            btnRssSourceSearch, btnRssSourceStar, btnRssSourceRefresh, btnRssSourceLogin
        )
    }

    private fun updateRssSourceActionButtonState(source: RssSource?) {
        if (source == null) {
            binding.btnRssSourceLogin.gone()
            binding.llRssSourceRow.post(::updateRssSourceNameWidth)
            return
        }
        val hasLoginUrl = !source.loginUrl.isNullOrBlank()
        binding.btnRssSourceLogin.visible()
        binding.btnRssSourceLogin.setImageResource(
            if (hasLoginUrl) R.drawable.ic_lucide_user else R.drawable.ic_lucide_link_2
        )
        binding.btnRssSourceLogin.contentDescription = getString(
            if (hasLoginUrl) R.string.login else R.string.open_in_app_webview
        )
        binding.llRssSourceRow.post(::updateRssSourceNameWidth)
    }

    private fun currentRssScrollTarget(): View? = when {
        binding.rssWebContainer.isVisible -> rssWebView
        binding.rssFragmentContainer.isVisible ->
            childFragmentManager.findFragmentById(R.id.rss_fragment_container)
                ?.view?.findViewById<View>(R.id.recycler_view)
        else -> null
    }

    private fun setupSubscriptions() = with(binding) {
        subscriptionHeader.root.applyStatusBarPadding(withInitialPadding = true)
        subscriptionHeader.root.setPadding(0, subscriptionHeader.root.paddingTop, 0, 16.dpToPx())
        subscriptionHeader.tvBookshelfTitle.typeface = ResourcesCompat.getFont(requireContext(), R.font.wanjuan_wordmark)
        subscriptionHeader.wordmarkSeal.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 4f.dpToPx()
            setColor(0xffb14732.toInt())
        }
        subscriptionHeader.btnMore.gone()
        GlassStyle.control(subscriptionHeader.shelfSearch)
        GlassStyle.control(subscriptionHeader.shelfAdd)
        subscriptionHeader.shelfAdd.contentDescription = getString(R.string.rss_source_manage)
        subscriptionHeader.shelfAdd.setOnClickListener { startActivity<RssSourceActivity>() }
        subscriptionHeader.shelfSearch.setOnClickListener { showSourceSelector() }
        subscriptionHeader.llTitleSelect.setOnClickListener { startActivity<RssFavoritesActivity>() }
        backToSubscriptions.setOnClickListener { backToOverview() }
        subscriptions.applyMainBottomBarPadding()
        root.isEnabled = false
    }

    fun backToOverview(): Boolean {
        if (view == null || binding.subscriptions.isVisible) return false
        showOverview(true)
        return true
    }

    private fun showOverview(overview: Boolean) = with(binding) {
        subscriptionHeader.root.isVisible = overview
        subscriptionLabel.isVisible = overview
        subscriptions.isVisible = overview
        llRssSourceRow.isVisible = !overview
        flRssContent.isVisible = !overview
        rvRssTags.isVisible = !overview && currentSorts.any { it.first.isNotBlank() }
        root.isEnabled = !overview && !rssWebContainer.isVisible
        if (overview) {
            root.isRefreshing = false
            rssWebView?.onPause()
        } else {
            rssWebView?.onResume()
        }
    }

    private fun observeRssSources() {
        val adapter = SubscriptionAdapter(
            openSource = { selectSource(it, reload = true) },
            openArticle = { source, item ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val article = withContext(IO) { appDb.rssArticleDao.get(item.origin, item.link, item.sort) }
                    if (article != null) ReadRss.readRss(this@RssFragment, article, source)
                }
            },
            toggle = { source ->
                viewLifecycleOwner.lifecycleScope.launch(IO) {
                    appDb.rssSourceDao.enable(source.sourceUrl, !source.enabled)
                }
            }
        )
        binding.subscriptions.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            combine(appDb.rssSourceDao.flowAll(), appDb.rssArticleDao.recentHeadlines()) { sources, articles ->
                val latest = articles.groupBy { it.origin }
                sources.map { SubscriptionRow(it, latest[it.sourceUrl].orEmpty()) }
            }.flowWithLifecycleAndDatabaseChange(
                viewLifecycleOwner.lifecycle,
                Lifecycle.State.RESUMED,
                AppDatabase.RSS_SOURCE_TABLE_NAME
            ).catch {
                AppLog.put("订阅界面更新数据出错", it)
            }.flowOn(IO).collect { rows ->
                adapter.submitList(rows)
                rssSources.clear()
                rssSources.addAll(rows.map { it.source }.filter { it.enabled })
                if (!binding.subscriptions.isVisible) {
                    val active = rssSources.firstOrNull { it.sourceUrl == selectedRssSource?.sourceUrl }
                    if (active == null) showOverview(true) else selectSource(active, reload = false)
                }
            }
        }
    }

    private fun selectSource(source: RssSource, reload: Boolean) {
        showOverview(false)
        val changed = selectedRssSource?.sourceUrl != source.sourceUrl
        selectedRssSource = source
        AppConfig.rssSourceUrl = source.sourceUrl
        binding.tvRssSourceSelect.text = source.sourceName
        updateRssSourceActionButtonState(source)
        binding.btnRssSourceSearch.isVisible = !source.searchUrl.isNullOrBlank()
        binding.btnRssSourceRefresh.isVisible = source.ruleArticles.isNullOrBlank()
        binding.llRssSourceRow.post(::updateRssSourceNameWidth)
        if (changed) {
            selectedTagIndex = 0
        }
        if (changed || reload) {
            viewLifecycleOwner.lifecycleScope.launch {
                presentSource(source)
            }
        }
    }

    private suspend fun presentSource(source: RssSource) {
        if (binding.root.isRefreshing) {
            binding.pbRssLoading.gone()
        } else {
            binding.pbRssLoading.visible()
        }
        binding.tvEmptyMsg.gone()
        sortHostViewModel.url = source.sourceUrl
        sortHostViewModel.rssSource = source
        sortHostViewModel.sourceName = source.sourceName
        sortHostViewModel.searchKey = null

        if (source.ruleArticles.isNullOrBlank()) {
            currentSorts.clear()
            binding.rvRssTags.gone()
            renderWebSource(source)
            return
        }

        val sorts = kotlin.runCatching { source.sortUrls() }
            .getOrElse {
                AppLog.put("订阅界面加载分类失败\n${it.localizedMessage}", it)
                listOf(Pair("", source.sourceUrl))
            }.ifEmpty {
                listOf(Pair("", source.sourceUrl))
            }
        currentSorts.clear()
        currentSorts.addAll(sorts)
        if (binding.subscriptions.isVisible || selectedRssSource?.sourceUrl != source.sourceUrl) return
        val visibleTags = currentSorts.filter { it.first.isNotBlank() }
        if (visibleTags.size > 1 || (currentSorts.size == 1 && currentSorts.first().first.isNotBlank())) {
            binding.rvRssTags.visible()
            binding.rvRssTags.submitItems(
                currentSorts.map { io.wanjuan.app.ui.widget.RoundedTagBarView.Item(it.first) },
                selectedTagIndex.coerceIn(0, currentSorts.lastIndex)
            )
        } else {
            binding.rvRssTags.gone()
        }
        renderCurrentSort()
    }

    private fun renderCurrentSort() {
        val source = selectedRssSource ?: return
        if (currentSorts.isEmpty()) {
            binding.pbRssLoading.gone()
            renderEmptyState()
            return
        }
        binding.root.isEnabled = true
        selectedTagIndex = selectedTagIndex.coerceIn(0, currentSorts.lastIndex)
        binding.rvRssTags.setSelectedIndex(selectedTagIndex, smooth = false)
        val sort = currentSorts[selectedTagIndex]
        binding.rssWebContainer.gone()
        binding.rssFragmentContainer.visible()
        binding.pbRssLoading.gone()
        childFragmentManager.commit {
            replace(
                R.id.rss_fragment_container,
                RssArticlesFragment(sort.first, sort.second, null),
                "rss_articles_${source.sourceUrl}_${selectedTagIndex}"
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun renderWebSource(source: RssSource) {
        webSourceVersion += 1
        val currentVersion = webSourceVersion
        binding.root.isRefreshing = false
        binding.root.isEnabled = false
        binding.rssFragmentContainer.gone()
        binding.rssWebContainer.visible()
        val webView = rssWebView ?: WebView(requireContext()).also { created ->
            created.layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
            created.overScrollMode = View.OVER_SCROLL_NEVER
            created.settings.javaScriptEnabled = true
            created.settings.domStorageEnabled = true
            created.settings.cacheMode = WebSettings.LOAD_DEFAULT
            created.settings.loadsImagesAutomatically = true
            created.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            created.webViewClient = WebViewClient()
            created.webChromeClient = WebChromeClient()
            binding.rssWebContainer.addView(created)
            rssWebView = created
        }
        webView.settings.javaScriptEnabled = source.enableJs
        webView.settings.loadWithOverviewMode = true
        webView.settings.useWideViewPort = true
        webView.stopLoading()
        if (lastRenderedWebSourceUrl != source.sourceUrl) {
            webView.clearHistory()
            webView.loadUrl("about:blank")
        }
        viewModel.launchRssWithHtml(source, {
            if (currentVersion != webSourceVersion || selectedRssSource?.sourceUrl != source.sourceUrl) {
                return@launchRssWithHtml
            }
            if (source.singleUrl) {
                viewModel.getSingleUrl(source) { url ->
                    if (currentVersion != webSourceVersion || selectedRssSource?.sourceUrl != source.sourceUrl) {
                        return@getSingleUrl
                    }
                    binding.pbRssLoading.gone()
                    binding.root.isRefreshing = false
                    lastRenderedWebSourceUrl = source.sourceUrl
                    if (url.startsWith("http", true)) {
                        webView.loadUrl(url)
                    } else {
                        context?.openUrl(url)
                    }
                }
            } else {
                if (currentVersion != webSourceVersion || selectedRssSource?.sourceUrl != source.sourceUrl) {
                    return@launchRssWithHtml
                }
                binding.pbRssLoading.gone()
                binding.root.isRefreshing = false
                lastRenderedWebSourceUrl = source.sourceUrl
                webView.loadUrl(source.sourceUrl)
            }
        }) { html ->
            if (currentVersion != webSourceVersion || selectedRssSource?.sourceUrl != source.sourceUrl) {
                return@launchRssWithHtml
            }
            binding.pbRssLoading.gone()
            binding.root.isRefreshing = false
            lastRenderedWebSourceUrl = source.sourceUrl
            webView.loadDataWithBaseURL(
                source.sourceUrl,
                html,
                "text/html",
                "utf-8",
                source.sourceUrl
            )
        }
    }

    private fun refreshCurrentRssContent(forceWebRefresh: Boolean = false) {
        selectedRssSource?.let { source ->
            if (source.ruleArticles.isNullOrBlank()) {
                if (forceWebRefresh) {
                    lastRenderedWebSourceUrl = null
                }
                renderWebSource(source)
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    presentSource(source)
                    binding.root.isRefreshing = false
                }
            }
        } ?: run {
            binding.root.isRefreshing = false
        }
    }

    private fun renderEmptyState() {
        selectedRssSource = null
        currentSorts.clear()
        binding.tvRssSourceSelect.text = getString(R.string.rss)
        updateRssSourceActionButtonState(null)
        binding.btnRssSourceSearch.gone()
        binding.btnRssSourceRefresh.gone()
        binding.root.isEnabled = true
        binding.rvRssTags.gone()
        binding.rssFragmentContainer.gone()
        binding.rssWebContainer.gone()
        binding.pbRssLoading.gone()
        binding.tvEmptyMsg.visible()
    }

    private fun applyWebContainerBottomPadding() {
        val initialPadding = binding.rssWebContainer.paddingBottom
        val webBottomSpace =
            resources.getDimensionPixelSize(R.dimen.main_bottom_controls_bottom_padding) +
                resources.getDimensionPixelSize(R.dimen.main_bottom_bar_height) +
                5.dpToPx()
        binding.rssWebContainer.setOnApplyWindowInsetsListenerCompat { view, windowInsets ->
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                initialPadding + windowInsets.navigationBarHeight + webBottomSpace
            )
            windowInsets
        }
    }

    private fun showSourceSelector() {
        if (rssSources.isEmpty()) {
            startActivity<RssSourceActivity>()
            return
        }
        SourceSelectDialog.show(
            context = requireContext(),
            title = getString(R.string.rss),
            items = rssSources,
            selectedKey = selectedRssSource?.sourceUrl,
            displayName = { it.sourceName },
            detail = { it.sourceGroup },
            searchTexts = {
                listOfNotNull(it.sourceName, it.sourceUrl, it.sourceGroup, it.sourceComment)
            },
            searchHint = getString(R.string.screen),
            itemKey = { it.sourceUrl }
        ) {
            selectSource(it, reload = true)
        }
    }

    private fun openRssSearch() {
        val source = selectedRssSource ?: return
        if (source.searchUrl.isNullOrBlank()) return
        RssSortActivity.start(requireContext(), null, source.sourceUrl, focusSearch = true)
    }

    private fun openSelectedRssSourceAction(rssSource: RssSource) {
        if (rssSource.loginUrl.isNullOrBlank()) {
            openRssSourceLink(rssSource)
        } else {
            openRssLogin(rssSource)
        }
    }

    private fun openRssSourceLink(rssSource: RssSource) {
        if (rssSource.singleUrl) {
            viewModel.getSingleUrl(rssSource) { url ->
                openRssSourceLinkUrl(rssSource, url)
            }
        } else {
            openRssSourceLinkUrl(rssSource, rssSource.sourceUrl)
        }
    }

    private fun openRssSourceLinkUrl(rssSource: RssSource, url: String) {
        val targetUrl = url.takeIf { it.isNotBlank() } ?: rssSource.sourceUrl
        if (!targetUrl.startsWith("http", true)) {
            context?.openUrl(targetUrl)
            return
        }
        startActivity<WebViewActivity> {
            putExtra("url", targetUrl)
            putExtra("title", rssSource.sourceName)
            putExtra("sourceName", rssSource.sourceName)
            putExtra("sourceOrigin", rssSource.sourceUrl)
            putExtra("sourceType", SourceType.rss)
            putExtra("refetchAfterSuccess", false)
        }
    }

    private fun openRssLogin(rssSource: RssSource) {
        startActivity<SourceLoginActivity> {
            putExtra("type", "rssSource")
            putExtra("key", rssSource.sourceUrl)
        }
    }

    fun gotoTop() {
        if (binding.subscriptions.isVisible) {
            binding.subscriptions.scrollToPosition(0)
            return
        }
        val target = currentRssScrollTarget()
        when (target) {
            is WebView -> target.scrollTo(0, 0)
            is androidx.recyclerview.widget.RecyclerView -> target.scrollToPosition(0)
        }
    }
}
