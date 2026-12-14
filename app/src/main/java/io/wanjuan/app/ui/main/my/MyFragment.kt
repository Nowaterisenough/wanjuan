package io.wanjuan.app.ui.main.my

import android.content.SharedPreferences
import android.content.res.XmlResourceParser
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseFragment
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.FragmentMyConfigBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.lib.dialogs.selector
import io.wanjuan.app.lib.prefs.NameListPreference
import io.wanjuan.app.lib.prefs.SwitchPreference
import io.wanjuan.app.lib.prefs.fragment.PreferenceFragment
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.service.WebService
import io.wanjuan.app.sync.remote.SyncSettings
import io.wanjuan.app.ui.about.AboutActivity
import io.wanjuan.app.ui.about.ReadRecordActivity
import io.wanjuan.app.ui.book.bookmark.AllBookmarkActivity
import io.wanjuan.app.ui.book.cache.CacheManageActivity
import io.wanjuan.app.ui.book.source.manage.BookSourceActivity
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.config.AppSettingsAdapter
import io.wanjuan.app.ui.config.AppSettingsPage
import io.wanjuan.app.ui.config.ConfigActivity
import io.wanjuan.app.ui.config.NavigationBarManageActivity
import io.wanjuan.app.ui.config.SettingsMatch
import io.wanjuan.app.ui.config.ThemeManageActivity
import io.wanjuan.app.ui.config.prepareSettingsLayout
import io.wanjuan.app.ui.dict.rule.DictRuleActivity
import io.wanjuan.app.ui.file.FileManageActivity
import io.wanjuan.app.ui.main.MainFragmentInterface
import io.wanjuan.app.ui.replace.ReplaceRuleActivity
import io.wanjuan.app.ui.rss.source.manage.RssSourceActivity
import io.wanjuan.app.utils.LogUtils
import io.wanjuan.app.utils.canvasrecorder.CanvasRecorderFactory
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.navigationBarHeight
import io.wanjuan.app.utils.observeEventSticky
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.sendToClip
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
        setSupportToolbar(binding.titleBar.toolbar)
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
        background = UiCorner.rounded(
            ContextCompat.getColor(context, R.color.background_card), UiCorner.searchRadius(14f)
        )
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
    class MyPreferenceFragment : PreferenceFragment(),
        SharedPreferences.OnSharedPreferenceChangeListener {

        private data class SubSearchItem(
            val page: AppSettingsPage,
            val title: String,
            val summary: String,
            val key: String,
            val categoryKey: String = "",
            val readerPath: Int? = null
        ) {
            fun available(): Boolean = when {
                key == PreferKey.onlyUpdateRead -> AppConfig.autoRefreshBook
                categoryKey == "webdav_config" -> SyncSettings.provider != SyncSettings.GitHub
                categoryKey == "github_config" -> SyncSettings.provider == SyncSettings.GitHub
                else -> true
            }

            val searchText = listOf(title, summary, key).joinToString(" ").lowercase()
        }

        private val subSearchItems by lazy(LazyThreadSafetyMode.NONE) {
            val pages = AppSettingsPage.entries.flatMap { buildPreferenceXmlSearchItems(it) }
            // Book-only controls are discoverable without a second copy of their settings.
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
                guide(R.string.settings_reader_font, "readerFont", R.string.settings_path_type),
                guide(R.string.settings_reader_spacing, "readerSpacing", R.string.settings_path_layout),
                guide(R.string.settings_reader_background, "readerBackground", R.string.settings_path_background),
                guide(R.string.settings_reader_turn_effect, "readerAnimation", R.string.settings_path_turn)
            )
            (pages + display + reader).distinctBy { it.key }
        }
        private lateinit var results: PreferenceCategory

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            putPrefBoolean(PreferKey.webService, WebService.isRun)
            addPreferencesFromResource(R.xml.pref_main)
            preferenceScreen.prepareSettingsLayout()
            results = PreferenceCategory(requireContext()).apply {
                title = getString(R.string.settings_result)
                layoutResource = R.layout.item_settings_heading
                isVisible = false
                isPersistent = false
            }
            preferenceScreen.addPreference(results)
            findPreference<SwitchPreference>("webService")?.onLongClick {
                if (!WebService.isRun) {
                    return@onLongClick false
                }
                context?.selector(arrayListOf("复制地址", "浏览器打开")) { _, i ->
                    when (i) {
                        0 -> context?.sendToClip(it.summary.toString())
                        1 -> context?.openUrl(it.summary.toString())
                    }
                }
                true
            }
            observeEventSticky<String>(EventBus.WEB_SERVICE) {
                findPreference<SwitchPreference>(PreferKey.webService)?.let {
                    it.isChecked = WebService.isRun
                    it.summary = if (WebService.isRun) {
                        WebService.hostAddress
                    } else {
                        getString(R.string.web_service_desc)
                    }
                }
            }
            findPreference<NameListPreference>(PreferKey.themeMode)?.let {
                it.setOnPreferenceChangeListener { _, _ ->
                    view?.post { ThemeConfig.applyDayNight(requireContext()) }
                    true
                }
            }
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
            preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onPause() {
            preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onSharedPreferenceChanged(
            sharedPreferences: SharedPreferences?,
            key: String?
        ) {
            when (key) {
                PreferKey.webService -> {
                    if (requireContext().getPrefBoolean("webService")) {
                        WebService.start(requireContext())
                    } else {
                        WebService.stop(requireContext())
                    }
                }

                "recordLog" -> LogUtils.upLevel()
            }
        }

        private inline fun PreferenceGroup.forEachPreference(action: (Preference) -> Unit) {
            for (index in 0 until preferenceCount) action(getPreference(index))
        }

        fun filterMainPreferences(query: String?): Boolean {
            val keyword = query?.trim().orEmpty().lowercase()
            results.removeAll()
            var found = false
            preferenceScreen.forEachPreference { item ->
                if (item === results) return@forEachPreference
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
                for (match in subSearchItems) {
                    if (!match.searchText.contains(keyword) || !match.available()) continue
                    results.addPreference(SettingsMatch(requireContext()).apply {
                        title = match.title
                        summary = getString(match.readerPath ?: match.page.title)
                        icon = findPreference<Preference>(match.page.key)?.icon
                        isSelectable = match.readerPath == null
                        if (isSelectable) {
                            setOnPreferenceClickListener {
                                openPage(match.page, match.key)
                                true
                            }
                        }
                    })
                }
            }
            results.isVisible = results.preferenceCount > 0
            if (view != null) listView.scrollToPosition(0)
            return found || results.isVisible
        }

        private fun Preference.matches(keyword: String): Boolean {
            val aliases = when (key) {
                "setting" -> getString(R.string.settings_legacy) + getString(R.string.settings_preferences_hint)
                "theme_setting" -> getString(R.string.settings_look_hint)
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
                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    if (eventType == XmlPullParser.END_TAG && parser.name.endsWith("PreferenceCategory")) {
                        categoryKey = ""
                    }
                    if (eventType == XmlPullParser.START_TAG) {
                        val title = collectPreferenceAttr(parser, "title").orEmpty()
                        val key = collectPreferenceAttr(parser, "key").orEmpty()
                        if (parser.name.endsWith("PreferenceCategory")) categoryKey = key
                        val supported = when (key) {
                            PreferKey.optimizeRender -> CanvasRecorderFactory.isSupport
                            "launcherIcon" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            else -> true
                        }
                        if (supported && title.isNotBlank() && key.isNotBlank() &&
                            !parser.name.endsWith("PreferenceCategory") && findPreference<Preference>(key) == null
                        ) {
                            items.add(SubSearchItem(page, title,
                                collectPreferenceAttr(parser, "summary").orEmpty(), key.removePrefix("search_jump_"),
                                categoryKey, readerPath))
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
                "replaceManage" -> startActivity<ReplaceRuleActivity>()
                "dictRuleManage" -> startActivity<DictRuleActivity>()
                "txtTocRuleManage" -> startActivity<TxtTocRuleActivity>()
                "bookmark" -> startActivity<AllBookmarkActivity>()
                "cacheManage" -> startActivity<CacheManageActivity>()

                "theme_manage" -> startActivity<ThemeManageActivity>()

                "navigation_bar_manage" -> startActivity<NavigationBarManageActivity>()

                "fileManage" -> startActivity<FileManageActivity>()
                "readRecord" -> startActivity<ReadRecordActivity>()
                "about" -> startActivity<AboutActivity>()
                "exit" -> activity?.finish()
                else -> Unit
            }
            return super.onPreferenceTreeClick(preference)
        }


    }
}
