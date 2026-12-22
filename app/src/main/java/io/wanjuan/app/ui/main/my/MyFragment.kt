package io.wanjuan.app.ui.main.my

import io.wanjuan.app.ui.book.cache.CacheActivity
import android.content.res.XmlResourceParser
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.preference.Preference
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomnavigation.BottomNavigationView
import io.wanjuan.app.data.appDb
import io.wanjuan.app.help.book.isAudio
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.book.isNotShelf
import io.wanjuan.app.help.book.isVideo
import io.wanjuan.app.ui.book.read.ReadBookActivity
import io.wanjuan.app.ui.widget.SourceSelectDialog
import io.wanjuan.app.lib.dialogs.alert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.applyMistHeader
import io.wanjuan.app.base.BaseFragment
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.FragmentMyConfigBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.prefs.fragment.PreferenceFragment
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.sync.remote.SyncSettings
import io.wanjuan.app.service.WebService
import io.wanjuan.app.ui.about.ReadRecordActivity
import io.wanjuan.app.ui.book.bookmark.AllBookmarkActivity
import io.wanjuan.app.ui.book.source.manage.BookSourceActivity
import io.wanjuan.app.ui.config.AppSettingsAdapter
import io.wanjuan.app.ui.config.AppSettingsPage
import io.wanjuan.app.ui.config.ConfigActivity
import io.wanjuan.app.ui.config.SettingsMatch
import io.wanjuan.app.ui.main.MainFragmentInterface
import io.wanjuan.app.ui.rss.source.manage.RssSourceActivity
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.navigationBarHeight
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.setOnApplyWindowInsetsListenerCompat
import io.wanjuan.app.utils.showHelp
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import org.xmlpull.v1.XmlPullParser

class MyFragment() : BaseFragment(R.layout.fragment_my_config), MainFragmentInterface {

    constructor(position: Int) : this() {
        val bundle = Bundle()
        bundle.putInt("position", position)
        arguments = bundle
    }

    override val position: Int? get() = arguments?.getInt("position")

    private val binding by viewBinding(FragmentMyConfigBinding::bind)
    private val settingsSearchView get() = binding.searchView

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        view.applyMistHeader()
        setSupportToolbar(binding.titleBar.toolbar)
        binding.titleBar.setTitleTextAppearance(R.style.SettingsTitle)
        binding.titleBar.toolbar.minimumHeight = 76.dpToPx()
        GlassStyle.toolbarButtons(binding.titleBar.toolbar)
        val fragmentTag = "prefFragment"
        var preferenceFragment = childFragmentManager.findFragmentByTag(fragmentTag)
        if (preferenceFragment == null) preferenceFragment = MyPreferenceFragment()
        childFragmentManager.beginTransaction()
            .replace(R.id.pre_fragment, preferenceFragment, fragmentTag).commit()
        binding.resetSearch.setOnClickListener {
            settingsSearchView.setQuery("", false)
            settingsSearchView.clearFocus()
        }
        initSearchView()
        applySearchBarStyle()
    }

    override fun onCompatCreateOptionsMenu(menu: Menu) {
        menuInflater.inflate(R.menu.main_my, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem) {
        when (item.itemId) {
            R.id.menu_help -> showHelp("appHelp")
        }
    }

    private fun initSearchView() {
        settingsSearchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                applySearchQuery(query)
                settingsSearchView.clearFocus()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                applySearchQuery(newText)
                return true
            }
        })
        settingsSearchView.setOnCloseListener {
            applySearchQuery("")
            false
        }
    }

    private fun applySearchQuery(query: String?) {
        val page = childFragmentManager.findFragmentByTag("prefFragment") as? MyPreferenceFragment ?: return
        if (page.view == null) return
        val hasResults = page.filterMainPreferences(query)
        binding.preFragment.isVisible = hasResults
        binding.emptySearch.isVisible = !hasResults
    }

    private fun applySearchBarStyle() = with(settingsSearchView) {
        background = GlassStyle.surface(context, 23)
        findViewById<TextView>(androidx.appcompat.R.id.search_src_text).apply {
            textSize = 14f
            setTextColor(context.primaryTextColor)
            setHintTextColor(context.secondaryTextColor)
        }
        findViewById<ImageView>(androidx.appcompat.R.id.search_mag_icon).setColorFilter(context.secondaryTextColor)
        findViewById<ImageView>(androidx.appcompat.R.id.search_close_btn).setColorFilter(context.secondaryTextColor)
    }

    /**
     * 配置
     */
    class MyPreferenceFragment : PreferenceFragment() {

        private data class SubSearchItem(
            val page: AppSettingsPage,
            val title: String,
            val summary: String,
            val key: String,
            val categoryKey: String = "",
            val categoryLabel: String = "",
            val readerPath: Int? = null
        ) {
            fun available(): Boolean = when {
                key == PreferKey.onlyUpdateRead -> AppConfig.autoRefreshBook
                key == "copyWebAddress" || key == "openWebAddress" ->
                    WebService.isRun && WebService.hostAddress.startsWith("http")
                categoryKey == "webdav_config" -> SyncSettings.provider != SyncSettings.GitHub
                categoryKey == "github_config" -> SyncSettings.provider == SyncSettings.GitHub
                else -> true
            }

            private val aliases = when (key) {
                PreferKey.ttsEngine -> "tts 语音 声音 听书 发音人"
                "sysTtsConfig" -> "tts 系统语音 文字转语音"
                PreferKey.ttsTimer -> "朗读 听书 定时 关闭"
                "navigation_bar_manage" -> "底栏 导航栏 图标 侧栏"
                "discoverySubscriptionSettings" -> "发现 订阅 底栏入口"
                "cacheManage" -> "缓存 下载 离线 管理"
                "batchExport" -> "下载 批量 导出 书籍 epub txt 编码 文件夹"
                "themeMode" -> "暗色 亮色 夜间 护眼 墨水屏 跟随系统"
                "readerFont" -> "字大小 字号 字体 字重 字间距 行距"
                "readerSpacing" -> "边距 页眉 页脚 缩进 段间距 段落"
                "readerAnimation" -> "翻页效果 动效 自动滚动 翻页速度"
                "readerBackground" -> "背景纸张 文字颜色 段评颜色"
                else -> ""
            }

            fun rank(query: String): Int = when {
                title.equals(query, true) -> 0
                title.contains(query, true) -> 1
                aliases.contains(query, true) -> 2
                categoryLabel.contains(query, true) || summary.contains(query, true) -> 3
                key.contains(query, true) -> 4
                else -> Int.MAX_VALUE
            }
        }

        private val subSearchItems by lazy(LazyThreadSafetyMode.NONE) {
            val pages = AppSettingsPage.entries.flatMap { buildPreferenceXmlSearchItems(it) }
            // Reader results guide the user to a selected book without duplicating editors.
            val display = buildPreferenceXmlSearchItems(AppSettingsPage.READER,
                R.xml.pref_reader_display, R.string.settings_path_display)
            fun guide(title: Int, key: String, path: Int, aliases: String = "") =
                SubSearchItem(AppSettingsPage.READER, getString(title), aliases, key, readerPath = path)
            val reader = listOf(
                guide(R.string.screen_direction, PreferKey.screenOrientation, R.string.settings_path_screen, "横屏 竖屏"),
                guide(R.string.settings_screen_timeout, PreferKey.keepLight, R.string.settings_path_screen,
                    getString(R.string.keep_light)),
                guide(R.string.pt_hide_status_bar, PreferKey.hideStatusBar, R.string.settings_path_screen),
                guide(R.string.settings_area, "clickRegionalConfig", R.string.settings_path_screen, "九宫格 左右手"),
                guide(R.string.text_full_justify, PreferKey.textFullJustify, R.string.settings_path_layout, "左对齐"),
                guide(R.string.reader_minimap_setting, PreferKey.showChapterMinimap, R.string.settings_path_menu, "缩略图 进度条"),
                guide(R.string.reader_warmth_setting, PreferKey.readWarmth, R.string.settings_path_light, "色温 暖色"),
                guide(R.string.settings_reader_font, "readerFont", R.string.settings_path_type),
                guide(R.string.settings_reader_spacing, "readerSpacing", R.string.settings_path_layout),
                guide(R.string.settings_reader_background, "readerBackground", R.string.settings_path_background),
                guide(R.string.settings_reader_turn_effect, "readerAnimation", R.string.settings_path_turn)
            )
            val export = SubSearchItem(AppSettingsPage.STORAGE, getString(R.string.settings_batch_download),
                getString(R.string.group_actions), "batchExport")
            (pages + display + reader + export).distinctBy { it.key }
        }
        private lateinit var results: PreferenceCategory
        private lateinit var readerResults: PreferenceCategory

        private fun resultGroup(label: Int) = PreferenceCategory(requireContext()).apply {
            title = getString(label)
            layoutResource = R.layout.item_settings_heading
            isVisible = false
            isPersistent = false
            preferenceScreen.addPreference(this)
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            addPreferencesFromResource(R.xml.pref_main)
            results = resultGroup(R.string.settings_result)
            readerResults = resultGroup(R.string.settings_in_reader)
        }

        override fun onCreateLayoutManager(): RecyclerView.LayoutManager {
            val config = resources.configuration
            val columns = if (config.screenWidthDp < 350 || config.fontScale > 1.2f) 2 else 4
            return GridLayoutManager(requireContext(), columns)
        }

        override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
            val manager = listView.layoutManager as GridLayoutManager
            return AppSettingsAdapter(preferenceScreen, home = true).also {
                manager.spanSizeLookup = it.spans(manager.spanCount)
            }
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            listView.clipToPadding = true
            // The grid can take focus after clearing the search. Highlight its rows individually.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) listView.defaultFocusHighlightEnabled = false
            listView.isVerticalFadingEdgeEnabled = !AppConfig.isEInkMode
            listView.setFadingEdgeLength(14.dpToPx())
            listView.setOnApplyWindowInsetsListenerCompat { list, insets ->
                val dock = if (AppConfig.bottomBarLayoutMode == "sidebar") 0 else
                    resources.getDimensionPixelSize(R.dimen.main_content_bottom_bar_padding)
                list.updatePadding(bottom = dock + insets.navigationBarHeight)
                insets
            }
            (parentFragment as? MyFragment)?.let { parent ->
                parent.applySearchQuery(parent.settingsSearchView.query.toString())
            }
            listView.setEdgeEffectColor(primaryColor)
        }

        override fun onResume() {
            super.onResume()
            (parentFragment as? MyFragment)?.let { it.applySearchQuery(it.settingsSearchView.query.toString()) }
        }

        private inline fun PreferenceGroup.forEachPreference(action: (Preference) -> Unit) {
            for (index in 0 until preferenceCount) action(getPreference(index))
        }

        fun filterMainPreferences(query: String?): Boolean {
            val keyword = query?.trim().orEmpty().lowercase()
            results.removeAll()
            readerResults.removeAll()
            var found = false
            preferenceScreen.forEachPreference { item ->
                if (item === results || item === readerResults) return@forEachPreference
                val groupMatch = keyword.isEmpty() || item.matches(keyword)
                if (item is PreferenceGroup) {
                    var any = false
                    item.forEachPreference { child ->
                        child.isVisible = groupMatch || child.matches(keyword)
                        any = any || child.isVisible
                    }
                    item.isVisible = any
                } else {
                    item.isVisible = groupMatch
                }
                found = found || item.isVisible
            }
            if (keyword.isNotEmpty()) {
                val matches = subSearchItems.filter { it.available() && it.rank(keyword) != Int.MAX_VALUE }
                    .sortedBy { it.rank(keyword) }
                for (match in matches) {
                    val group = if (match.readerPath == null) results else readerResults
                    group.addPreference(SettingsMatch(requireContext()).apply {
                        title = match.title
                        summary = if (match.readerPath == null)
                            listOf(getString(match.page.title), match.categoryLabel)
                                .filter { it.isNotBlank() }.distinct().joinToString(" → ")
                        else getString(match.readerPath) + " · " + getString(R.string.settings_reader_choose)
                        icon = findPreference<Preference>(match.page.parentKey ?: match.page.key)?.icon
                        setOnPreferenceClickListener {
                            if (match.key == "batchExport") startActivity<CacheActivity>()
                            else if (match.readerPath != null) chooseBook(match)
                            else {
                                val child = AppSettingsPage.entries.firstOrNull { it.key == match.key }
                                if (child != null) openPage(child) else openPage(match.page, match.key)
                            }
                            true
                        }
                    })
                }
            }
            results.isVisible = results.preferenceCount > 0
            readerResults.isVisible = readerResults.preferenceCount > 0
            if (view != null) listView.scrollToPosition(0)
            return found || results.isVisible || readerResults.isVisible
        }

        private fun chooseBook(match: SubSearchItem) {
            viewLifecycleOwner.lifecycleScope.launch {
                val books = withContext(Dispatchers.IO) {
                    appDb.bookDao.all.filterNot { it.isNotShelf || it.isAudio || it.isVideo || it.isImage }
                        .sortedByDescending { it.durChapterTime }
                }
                if (!isResumed) return@launch
                if (books.isEmpty()) {
                    alert(R.string.settings_reader_choose) {
                        setMessage(getString(R.string.settings_empty_reader))
                        positiveButton(R.string.settings_back_shelf) {
                            requireActivity().findViewById<BottomNavigationView>(R.id.bottom_navigation_view)
                                ?.selectedItemId = R.id.menu_bookshelf
                        }
                        cancelButton()
                    }
                    return@launch
                }
                SourceSelectDialog.show(
                    context = requireContext(),
                    title = getString(R.string.record_open_settings) + " · " + match.title,
                    items = books,
                    selectedKey = null,
                    displayName = { it.name },
                    detail = { it.author },
                    searchHint = getString(R.string.pick_book),
                    searchTexts = { listOf(it.name, it.author) },
                    itemKey = { it.bookUrl }
                ) { book ->
                    startActivity<ReadBookActivity> {
                        putExtra("bookUrl", book.bookUrl)
                        putExtra(ConfigActivity.EXTRA_FOCUS_PREFERENCE, match.key)
                    }
                }
            }
        }

        private fun Preference.matches(keyword: String): Boolean {
            val aliases = when (key) {
                "setting" -> getString(R.string.settings_legacy) + getString(R.string.settings_preferences_hint)
                "theme_setting" -> getString(R.string.settings_look_hint) + "界面设置"
                "storage_setting" -> "下载 离线 存储 清理 缓存管理"
                "rules_setting" -> "规则 目录 净化 替换 字典"
                "media_setting" -> "TTS 语音 听书 漫画 视频 朗读"
                "network_setting" -> "Web 网络 服务"
                "library_setting" -> "启动 主页 书架 更新"
                "read_setting" -> getString(R.string.read_config) + getString(R.string.settings_read_hint)
                else -> ""
            }
            return listOf(title, summary, key, aliases).any { it?.contains(keyword, ignoreCase = true) == true }
        }

        private fun buildPreferenceXmlSearchItems(
            page: AppSettingsPage, resource: Int = page.resource, readerPath: Int? = null
        ): List<SubSearchItem> {
            val items = ArrayList<SubSearchItem>()
            val parser: XmlResourceParser = resources.getXml(resource)
            try {
                var categoryKey = ""
                var categoryLabel = ""
                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    if (eventType == XmlPullParser.END_TAG && parser.name.endsWith("PreferenceCategory")) {
                        categoryKey = ""
                        categoryLabel = ""
                    }
                    if (eventType == XmlPullParser.START_TAG) {
                        val title = collectPreferenceAttr(parser, "title").orEmpty()
                        val key = collectPreferenceAttr(parser, "key").orEmpty()
                        if (parser.name.endsWith("PreferenceCategory")) {
                            categoryKey = key
                            categoryLabel = title
                        }
                        val supported = key != "launcherIcon" || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        if (supported && title.isNotBlank() && key.isNotBlank() &&
                            !parser.name.endsWith("PreferenceCategory") && findPreference<Preference>(key) == null
                        ) {
                            items.add(SubSearchItem(page, title,
                                collectPreferenceAttr(parser, "summary").orEmpty(), key.removePrefix("search_jump_"),
                                categoryKey, categoryLabel, readerPath))
                        }
                    }
                    eventType = parser.next()
                }
            } finally {
                parser.close()
            }
            return items
        }

        private fun collectPreferenceAttr(parser: XmlResourceParser, attrName: String): String? {
            val namespace = "http://schemas.android.com/apk/res/android"
            val attrValue = parser.getAttributeValue(namespace, attrName)?.trim().orEmpty()
            if (attrValue.isBlank()) return null
            val attrRes = parser.getAttributeResourceValue(namespace, attrName, 0)
            return if (attrRes != 0) {
                runCatching { getString(attrRes) }.getOrNull()?.trim().orEmpty().takeIf { it.isNotBlank() }
            } else {
                attrValue.removePrefix("@").takeIf { it.isNotBlank() }
            }
        }

        private fun openPage(page: AppSettingsPage, focusKey: String? = null) {
            startActivity<ConfigActivity> {
                putExtra("configTag", page.configTag)
                if (focusKey != null) putExtra(ConfigActivity.EXTRA_FOCUS_PREFERENCE, focusKey)
            }
        }

        override fun onPreferenceTreeClick(preference: Preference): Boolean {
            AppSettingsPage.entries.firstOrNull { it.key == preference.key }?.let {
                openPage(it)
                return true
            }
            when (preference.key) {
                "bookSourceManage" -> startActivity<BookSourceActivity>()
                "rssSourceManage" -> startActivity<RssSourceActivity>()
                "bookmark" -> startActivity<AllBookmarkActivity>()

                "readRecord" -> startActivity<ReadRecordActivity>()
                else -> Unit
            }
            return super.onPreferenceTreeClick(preference)
        }

    }
}
