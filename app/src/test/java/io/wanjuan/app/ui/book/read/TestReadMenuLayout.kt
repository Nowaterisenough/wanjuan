package io.wanjuan.app.ui.book.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TestReadMenuLayout {

    @Test
    fun readerPanelsStayBetweenTheToolbarAndBottomNavigation() {
        val layout = readMenuLayout()
        val bottom = layout.elementById("bottom_menu")
        val editor = layout.elementById("reader_layout_editor_stub")
        assertEquals("@id/title_bar_shell", bottom.appAttr("layout_constraintTop_toBottomOf"))
        assertEquals("true", bottom.appAttr("layout_constrainedHeight"))
        assertEquals("1", bottom.appAttr("layout_constraintVertical_bias"))
        assertEquals("@id/title_bar_shell", editor.appAttr("layout_constraintTop_toBottomOf"))
        assertEquals("@id/bottom_menu", editor.appAttr("layout_constraintBottom_toTopOf"))
    }

    @Test
    fun mainBottomNavigationKeepsCompactSizingAndSeparateSearch() {
        val mainLayout = parseXml(repoFile("app/src/main/res/layout/activity_main.xml"))
        val dimens = repoFile("app/src/main/res/values/dimens.xml").readText()
        val mainActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/main/MainActivity.kt").readText()
        val bottomNavigationGlass = mainLayout.elementById("bottom_navigation_glass")
        val searchButtonContainer = mainLayout.elementById("search_button_container")
        val bottomNavigation = mainLayout.elementById("bottom_navigation_view")
        val indicatorContainer = mainLayout.elementById("bottom_navigation_indicator_container")
        val updateIndicator = mainActivity.substringAfter("private fun updateBottomNavigationIndicator(")
            .substringBefore("private fun findBottomNavigationItemView")

        assertEquals("@id/search_button_container", bottomNavigationGlass.appAttr("layout_constraintEnd_toStartOf"))
        assertEquals("@dimen/main_bottom_bar_gap", bottomNavigationGlass.androidAttr("layout_marginEnd"))
        assertEquals("@dimen/main_search_button_size", searchButtonContainer.androidAttr("layout_width"))
        assertEquals("@dimen/main_search_button_size", searchButtonContainer.androidAttr("layout_height"))
        assertFalse(searchButtonContainer.hasAncestor(bottomNavigationGlass))
        assertFalse(bottomNavigationGlass.hasAncestor(searchButtonContainer))

        assertEquals("@dimen/main_bottom_bar_height", bottomNavigationGlass.androidAttr("layout_height"))
        assertEquals("@dimen/main_bottom_bar_height", bottomNavigation.androidAttr("minHeight"))
        assertTrue(dimens.contains("<dimen name=\"main_bottom_bar_height\">56dp</dimen>"))
        assertTrue(dimens.contains("<dimen name=\"main_search_button_size\">56dp</dimen>"))
        assertTrue(dimens.contains("<dimen name=\"main_bottom_bar_corner_radius\">28dp</dimen>"))
        assertTrue(dimens.contains("<dimen name=\"main_search_button_corner_radius\">28dp</dimen>"))
        assertEquals("@dimen/read_top_bar_icon_size", bottomNavigation.appAttr("itemIconSize"))
        assertEquals("@dimen/read_bottom_nav_horizontal_padding", bottomNavigation.androidAttr("paddingStart"))
        assertEquals("@dimen/read_bottom_nav_horizontal_padding", bottomNavigation.androidAttr("paddingEnd"))
        assertEquals("@drawable/bg_read_menu_tab_selected", indicatorContainer.androidAttr("background"))
        assertEquals("selected", bottomNavigation.appAttr("labelVisibilityMode"))

        assertEquals("@dimen/main_bottom_indicator_width", indicatorContainer.androidAttr("layout_width"))
        assertEquals("@dimen/main_bottom_indicator_height", indicatorContainer.androidAttr("layout_height"))
        assertTrue(dimens.contains("<dimen name=\"main_bottom_indicator_width\">68dp</dimen>"))
        assertTrue(dimens.contains("<dimen name=\"main_bottom_indicator_height\">48dp</dimen>"))
        assertEquals("invisible", indicatorContainer.androidAttr("visibility"))
        assertTrue(updateIndicator.contains("bottomNavigationIndicatorContainer.isVisible = true"))
        assertTrue(updateIndicator.contains("NavigationBarView.ITEM_ICON_GRAVITY_START"))
        assertTrue(updateIndicator.contains("80.dpToPx()"))
        assertTrue(updateIndicator.contains("else 68.dpToPx()"))
        assertEquals("@style/MainNavHorizontalLabel", bottomNavigation.appAttr("horizontalItemTextAppearanceActive"))
        assertEquals("@style/MainNavHorizontalLabel", bottomNavigation.appAttr("horizontalItemTextAppearanceInactive"))
        assertTrue(updateIndicator.contains("val horizontalInset = 4.dpToPx()"))
        assertTrue(updateIndicator.contains("val minWidth = 48.dpToPx()"))
        assertFalse(updateIndicator.contains("bottomNavigationIndicatorContainer.isVisible = false"))
        assertTrue(mainActivity.contains("bottomNavigationIndicatorContainer.background = createBottomNavigationIndicatorBackground()"))
        assertTrue(mainActivity.contains("cornerRadius = resources.getDimension(R.dimen.main_bottom_indicator_corner_radius)"))
        assertTrue(mainActivity.contains("setColor(primaryColor)"))
        assertTrue(mainActivity.contains("bottomNavigationView.restoreThemeIconTint()"))
        assertFalse(mainActivity.contains("bottomNavigationView.itemIconTintList = ColorStateList.valueOf(Color.WHITE)"))
        assertFalse(mainActivity.contains("bottomNavigationView.itemTextColor = ColorStateList.valueOf(Color.WHITE)"))
        assertFalse(mainActivity.contains("bottomNavigationIndicatorGlassView"))
    }

    @Test
    fun mainBottomNavigationSelectedLabelUsesWhiteOnThemeIndicator() {
        val bottomNavigationView = repoFile(
            "app/src/main/java/io/wanjuan/app/lib/theme/view/ThemeBottomNavigationVIew.kt"
        ).readText()
        val colorStateList = bottomNavigationView.substringAfter("fun createThemeColorStateList(): ColorStateList")
            .substringBefore("fun restoreThemeIconTint()")

        assertTrue(colorStateList.contains("val textColor = if (AppConfig.isNightTheme) Color.WHITE else Color.BLACK"))
        assertTrue(colorStateList.contains(".setDefaultColor(textColor)"))
        assertTrue(colorStateList.contains(".setSelectedColor(Color.WHITE)"))
        assertFalse(colorStateList.contains("ThemeStore.accentColor(context)"))
        assertFalse(colorStateList.contains("getSecondaryTextColor"))
        assertFalse(colorStateList.contains("ColorUtils.isColorLight"))
    }

    @Test
    fun mainBottomNavigationSelectionKeepsOutlineIconAndUsesReaderLabelAnimation() {
        val mainLayout = parseXml(repoFile("app/src/main/res/layout/activity_main.xml"))
        val mainActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/main/MainActivity.kt").readText()
        val navConfig = repoFile("app/src/main/java/io/wanjuan/app/help/config/NavigationBarIconConfig.kt").readText()
        val bottomNavigation = mainLayout.elementById("bottom_navigation_view")
        val pageSelected = mainActivity.substringAfter("override fun onPageSelected(position: Int)")
            .substringBefore("\n        }\n\n    }")
        val animationBlock = mainActivity.substringAfter("private fun animateBottomNavigationSelectedItem(")
            .substringBefore("private fun resetBottomNavigationItemAnimations")
        val menuDrawableBlock = navConfig.substringAfter("private fun createMenuDrawable(")
            .substringBefore("private fun iconPath")

        assertEquals("selected", bottomNavigation.appAttr("labelVisibilityMode"))
        assertTrue(mainActivity.contains("private fun setBottomNavigationSelection(itemId: Int, animate: Boolean)"))
        assertTrue(mainActivity.contains("val wasSelectedItemId = checkedBottomNavigationItemId(nav)"))
        assertTrue(mainActivity.contains("animateBottomNavigationSelectedItem(nav, itemId, animate && wasSelectedItemId != itemId)"))
        assertTrue(mainActivity.contains("private fun checkedBottomNavigationItemId(nav: BottomNavigationView): Int?"))
        assertTrue(mainActivity.contains("private fun resetBottomNavigationItemAnimations(nav: BottomNavigationView)"))
        assertTrue(pageSelected.contains("setBottomNavigationSelection(getBottomNavigationItemId(position), animate = true)"))
        assertTrue(animationBlock.contains("doOnPreDraw"))
        assertTrue(animationBlock.contains("com.google.android.material.R.id.navigation_bar_item_content_container"))
        assertTrue(animationBlock.contains("com.google.android.material.R.id.navigation_bar_item_labels_group"))
        assertTrue(animationBlock.contains("contentContainer.translationY = startOffset"))
        assertTrue(animationBlock.contains(".translationY(0f)"))
        assertTrue(animationBlock.contains("labelsGroup?.animate()"))
        assertFalse(menuDrawableBlock.contains("STATE_SELECTED"))
    }

    @Test
    fun mainBottomNavigationMyTabUsesGearIcon() {
        val mainMenu = parseXml(repoFile("app/src/main/res/menu/main_bnv.xml"))
        val mainLayout = parseXml(repoFile("app/src/main/res/layout/activity_main.xml"))
        val myFragmentLayout = parseXml(repoFile("app/src/main/res/layout/fragment_my_config.xml"))
        val navConfig = repoFile("app/src/main/java/io/wanjuan/app/help/config/NavigationBarIconConfig.kt").readText()
        val myItem = mainMenu.elementById("menu_my_config")
        val sideNavMyConfig = mainLayout.elementById("side_nav_my_config")
        val sideNavMyConfigText = mainLayout.elementById("side_nav_my_config_text")
        val myTitleBar = myFragmentLayout.elementById("title_bar")

        assertEquals("@drawable/ic_lucide_settings", myItem.androidAttr("icon"))
        assertEquals("@string/setting", myItem.androidAttr("title"))
        assertEquals("@string/setting", sideNavMyConfig.androidAttr("contentDescription"))
        assertEquals("@string/setting", sideNavMyConfigText.androidAttr("text"))
        assertEquals("@string/setting", myTitleBar.appAttr("title"))
        assertTrue(navConfig.contains(
            "NavItem(\"my\", R.string.setting, R.id.menu_my_config, R.drawable.ic_lucide_settings)"
        ))
    }

    @Test
    fun readRecordOpensFromBookshelfShortcutWithActivityBackInsteadOfBottomTab() {
        val mainMenu = parseXml(repoFile("app/src/main/res/menu/main_bnv.xml"))
        val mainActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/main/MainActivity.kt").readText()
        val readRecordLayout = parseXml(repoFile("app/src/main/res/layout/activity_read_record.xml"))
        val readRecordActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/about/ReadRecordActivity.kt").readText()
        val bottomItemIds = mainMenu.childElements("item").map { it.androidAttr("id") }

        assertFalse(bottomItemIds.contains("@+id/menu_read_record"))
        assertFalse(mainActivity.contains("val showReadRecord = AppConfig.showReadRecord"))
        assertFalse(mainActivity.contains("realPositions[index] = idReadRecord"))
        assertTrue(mainActivity.contains("fun openReadRecordPage() {\n        startActivity(Intent(this, ReadRecordActivity::class.java))\n    }"))
        assertEquals("@string/read_record", readRecordLayout.elementById("title_bar").appAttr("title"))
        assertTrue(readRecordActivity.contains("binding.titleBar.setNavigationOnClickListener"))
        assertTrue(readRecordActivity.contains("finish()"))
    }

    @Test
    fun readRecordActivityTintsTitleBarActionsFromCurrentThemeTextColor() {
        val readRecordActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/about/ReadRecordActivity.kt").readText()

        assertTrue(readRecordActivity.contains("private fun applyTitleBarColor()"))
        assertTrue(readRecordActivity.contains("binding.titleBar.setColorFilter(primaryTextColor)"))
        assertTrue(readRecordActivity.contains("binding.titleBar.setTextColor(primaryTextColor)"))
        assertTrue(readRecordActivity.contains("applyTitleBarColor()"))
    }

    @Test
    fun bookInfoTopBarOpensBookUrlInAppWebViewAndUsesThemeTint() {
        val bookInfoMenu = parseXml(repoFile("app/src/main/res/menu/book_info.xml"))
        val bookInfoActivity =
            repoFile("app/src/main/java/io/wanjuan/app/ui/book/info/BookInfoActivity.kt").readText()
        val openBookUrl = bookInfoMenu.elementById("menu_open_book_url")
        val openCurrentBookUrlBlock = bookInfoActivity
            .substringAfter("private fun openCurrentBookUrl()")
            .substringBefore("override fun observeLiveBus()")

        assertEquals("@drawable/ic_lucide_link_2", openBookUrl.androidAttr("icon"))
        assertEquals("@string/open_in_app_webview", openBookUrl.androidAttr("title"))
        assertEquals("always", openBookUrl.appAttr("showAsAction"))
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_link_2.xml").isFile)

        assertTrue(bookInfoActivity.contains("toolBarTheme = Theme.Auto"))
        assertFalse(bookInfoActivity.contains("toolBarTheme = Theme.Dark"))
        assertTrue(bookInfoActivity.contains("private fun applyTitleBarColor()"))
        assertTrue(bookInfoActivity.contains("binding.titleBar.setColorFilter(primaryTextColor)"))
        assertTrue(bookInfoActivity.contains("binding.titleBar.setTextColor(primaryTextColor)"))
        assertTrue(bookInfoActivity.contains("applyTitleBarColor()"))

        assertTrue(bookInfoActivity.contains("R.id.menu_open_book_url -> openCurrentBookUrl()"))
        assertTrue(openCurrentBookUrlBlock.contains("val book = viewModel.getBook() ?: return"))
        assertTrue(openCurrentBookUrlBlock.contains("val url = book.bookUrl.takeIf { it.isNotBlank() } ?: return"))
        assertTrue(openCurrentBookUrlBlock.contains("startActivity<WebViewActivity>"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"url\", url)"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"sourceOrigin\", source?.bookSourceUrl)"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"sourceName\", source?.bookSourceName)"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"sourceType\", source?.getSourceType())"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"sourceVerificationEnable\", source != null)"))
        assertTrue(openCurrentBookUrlBlock.contains("putExtra(\"refetchAfterSuccess\", false)"))
        assertFalse(openCurrentBookUrlBlock.contains(".let(::openUrl)"))
    }

    @Test
    fun textChapterPagesUseSnapshotForMinimapReads() {
        val textChapter =
            repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/page/entities/TextChapter.kt")
                .readText()
        val textChapterLayout =
            repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/page/provider/TextChapterLayout.kt")
                .readText()
        val getContentBlock = textChapter.substringAfter("fun getContent(): String")
            .substringBefore("fun getUnRead")
        val onPageCompletedBlock = textChapterLayout.substringAfter("private fun onPageCompleted()")
            .substringBefore("private fun onCompleted()")

        assertTrue(textChapter.contains("private val textPagesLock = Any()"))
        assertTrue(textChapter.contains("val pages: List<TextPage> get() = pageSnapshot()"))
        assertTrue(textChapter.contains("private fun pageSnapshot(): List<TextPage> = synchronized(textPagesLock)"))
        assertTrue(textChapter.contains("fun appendPage(page: TextPage): Int = synchronized(textPagesLock)"))
        assertTrue(textChapter.contains("fun nextPageIndex(): Int = synchronized(textPagesLock)"))
        assertTrue(textChapter.contains("fun lastPageForLayout(): TextPage? = synchronized(textPagesLock)"))
        assertTrue(getContentBlock.contains("pageSnapshot().forEach"))
        assertTrue(onPageCompletedBlock.contains("textPage.index = textChapter.nextPageIndex()"))
        assertTrue(onPageCompletedBlock.contains("?: textChapter.lastPageForLayout()?.let"))
        assertTrue(onPageCompletedBlock.contains("val pageIndex = textChapter.appendPage(textPage)"))
        assertTrue(onPageCompletedBlock.contains("listener?.onLayoutPageCompleted(pageIndex, textPage)"))
        assertFalse(onPageCompletedBlock.contains("textPages.add(textPage)"))
    }

    @Test
    fun discoverSettingsButtonOnlyShowsWhenSettingsExist() {
        val exploreFragment =
            repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()
        val updateButtonBlock = exploreFragment
            .substringAfter("private fun updateDiscoverTagFilterButtonState()")
            .substringBefore("private fun buildDiscoverSettingItems()")

        assertTrue(updateButtonBlock.contains("val enabled = discoverSettingItems.isNotEmpty()"))
        assertFalse(updateButtonBlock.contains("normalizeDiscoverBookLayout(AppConfig.modernDiscoveryLayout) == DISCOVER_LAYOUT_GRID"))
    }

    @Test
    fun discoverLoginActionFallsBackToInAppWebViewForSourcesWithoutLoginUrl() {
        val exploreFragment =
            repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()
        val openLoginBlock = exploreFragment
            .substringAfter("private fun openSelectedSourceLogin()")
            .substringBefore("private fun updateDiscoverLoginButtonState()")
        val updateButtonBlock = exploreFragment
            .substringAfter("private fun updateDiscoverLoginButtonState()")
            .substringBefore("private fun switchDiscoverBookLayout()")

        assertTrue(openLoginBlock.contains("openSelectedDiscoverPageInWebView(source)"))
        assertFalse(openLoginBlock.contains("toastOnUi(R.string.source_no_login)"))
        assertTrue(updateButtonBlock.contains("setImageResource("))
        assertTrue(updateButtonBlock.contains("R.drawable.ic_lucide_link_2"))
        assertTrue(updateButtonBlock.contains("R.drawable.ic_lucide_user"))
        assertTrue(exploreFragment.contains("startActivity<WebViewActivity>"))
        assertTrue(exploreFragment.contains("putExtra(\"sourceOrigin\", source.bookSourceUrl)"))
        assertTrue(exploreFragment.contains("putExtra(\"sourceType\", SourceType.book)"))
    }

    @Test
    fun readerTopBarsUseLucideIconsAndSharedIconMetrics() {
        val bookReadMenu = parseXml(repoFile("app/src/main/res/menu/book_read.xml"))
        val bookMangaMenu = parseXml(repoFile("app/src/main/res/menu/book_manga.xml"))
        val mainExploreMenu = parseXml(repoFile("app/src/main/res/menu/main_explore.xml"))
        val actionButton = parseXml(repoFile("app/src/main/res/layout/view_action_button.xml"))
        val titleBar = repoFile("app/src/main/java/io/wanjuan/app/ui/widget/TitleBar.kt").readText()
        val toolbarExtensions = repoFile("app/src/main/java/io/wanjuan/app/utils/ToolBarExtensions.kt").readText()
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val readActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadBookActivity.kt").readText()
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()

        assertEquals(
            "@drawable/ic_lucide_shuffle",
            bookReadMenu.elementById("menu_change_source").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_refresh_cw",
            bookReadMenu.elementById("menu_refresh").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_download",
            bookReadMenu.elementById("menu_download").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_list",
            bookReadMenu.elementById("menu_toc_regex").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_languages",
            bookReadMenu.elementById("menu_set_charset").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_link_2",
            bookReadMenu.elementById("menu_login").androidAttr("icon")
        )
        assertEquals("@string/login", bookReadMenu.elementById("menu_login").androidAttr("title"))
        assertEquals("always", bookReadMenu.elementById("menu_login").appAttr("showAsAction"))
        assertEquals(
            "@drawable/ic_lucide_link_2",
            bookMangaMenu.elementById("menu_login").androidAttr("icon")
        )
        assertEquals("@string/login", bookMangaMenu.elementById("menu_login").androidAttr("title"))
        assertEquals("always", bookMangaMenu.elementById("menu_login").appAttr("showAsAction"))
        assertEquals(
            "@drawable/ic_lucide_tags",
            mainExploreMenu.elementById("menu_group").androidAttr("icon")
        )
        assertEquals("@dimen/read_top_bar_button_size", actionButton.androidAttr("layout_width"))
        assertEquals("@dimen/read_top_bar_button_size", actionButton.androidAttr("layout_height"))
        assertEquals("@dimen/read_top_bar_icon_padding", actionButton.androidAttr("padding"))
        assertTrue(titleBar.contains("R.drawable.ic_lucide_arrow_left"))
        assertTrue(titleBar.contains("R.drawable.ic_lucide_more_vertical"))
        assertTrue(toolbarExtensions.contains("fun Toolbar.applyTopBarIconMetrics"))
        assertTrue(readMenu.contains("private fun applyTopBarIconColor()"))
        assertTrue(readMenu.contains("val tint = readerToolbarTint()"))
        assertTrue(readMenu.contains("binding.titleBar.setColorFilter(tint)"))
        assertTrue(readMenu.contains("binding.titleBarAddition.readerSourcePrimary.setColorFilter(tint)"))
        assertTrue(readMenu.contains("binding.titleBarAddition.readerSourceSecondary.setColorFilter(tint)"))
        assertTrue(readMenu.contains("fun refreshMenuColorFilter()"))
        assertTrue(readActivity.contains("menu.findItem(R.id.menu_login)?.isVisible =\n            onLine && ReadBook.bookSource != null"))
        assertTrue(readActivity.contains("R.drawable.ic_lucide_user"))
        assertTrue(readActivity.contains("R.string.open_in_app_webview"))
        assertTrue(readActivity.contains("R.id.menu_login -> showLogin()"))
        assertTrue(mangaActivity.contains("menu.findItem(R.id.menu_login)?.isVisible =\n            ReadManga.bookSource != null"))
        assertTrue(mangaActivity.contains("R.drawable.ic_lucide_user"))
        assertTrue(mangaActivity.contains("R.string.open_in_app_webview"))
        assertTrue(mangaActivity.contains("R.id.menu_login -> {\n                showLogin()\n            }"))
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_languages.xml").exists())
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_tags.xml").exists())
    }

    @Test
    fun lucideDrawablesUseSupportedSquareIntrinsicSizes() {
        val drawableDir = repoFile("app/src/main/res/drawable")
        val lucideDrawables = drawableDir.listFiles { file ->
            file.name.startsWith("ic_lucide_") && file.extension == "xml"
        }.orEmpty()

        assertTrue("Expected lucide drawables to exist", lucideDrawables.isNotEmpty())
        lucideDrawables.forEach { file ->
            val vector = parseXml(file)
            assertTrue("${file.name} width", vector.androidAttr("width") in setOf("22dp", "24dp"))
            assertEquals("${file.name} must remain square", vector.androidAttr("width"), vector.androidAttr("height"))
        }
    }

    @Test
    fun discoverTopActionLayoutToggleSwitchesBetweenListAndGridOnly() {
        val exploreFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()

        assertTrue(exploreFragment.contains("binding.btnDiscoverLayoutToggle.setOnClickListener"))
        assertTrue(exploreFragment.contains("private fun switchDiscoverBookLayout()"))
        assertTrue(exploreFragment.contains("const val DISCOVER_LAYOUT_LIST = 0"))
        assertTrue(exploreFragment.contains("const val DISCOVER_LAYOUT_GRID = 1"))
        assertTrue(exploreFragment.contains("R.drawable.ic_lucide_layout_grid"))
        assertTrue(exploreFragment.contains("R.drawable.ic_lucide_layout_list"))
        assertTrue(exploreFragment.contains("DISCOVER_LAYOUT_GRID -> GridLayoutManager(requireContext(), AppConfig.modernDiscoveryGridColumns)"))
        assertFalse(exploreFragment.contains("DISCOVER_LAYOUT_COUNT = 3"))
    }

    @Test
    fun bookshelfAndDiscoverLayoutTogglesOpenColumnSliderOnLongPress() {
        val bookshelfFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/BookshelfFragment1.kt").readText()
        val exploreFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()
        val sliderPopup = repoFile("app/src/main/java/io/wanjuan/app/ui/widget/GridColumnsPopup.kt").readText()
        val bookshelfConfig = repoFile("app/src/main/res/layout/dialog_bookshelf_config.xml").readText()
        val defaultStrings = repoFile("app/src/main/res/values/strings.xml").readText()
        val zhStrings = repoFile("app/src/main/res/values-zh/strings.xml").readText()

        assertTrue(bookshelfFragment.contains("binding.btnBookshelfLayoutToggle.setOnLongClickListener"))
        assertTrue(bookshelfFragment.contains("showBookshelfGridColumnsPopup(it)"))
        assertTrue(bookshelfFragment.contains("GridColumnsPopup.show("))
        assertTrue(bookshelfFragment.contains("minColumns = BOOKSHELF_GRID_COLUMNS_MIN"))
        assertTrue(bookshelfFragment.contains("maxColumns = BOOKSHELF_GRID_COLUMNS_MAX"))
        assertTrue(bookshelfFragment.contains("private const val BOOKSHELF_GRID_COLUMNS_MIN = 2"))
        assertTrue(bookshelfFragment.contains("private const val BOOKSHELF_GRID_COLUMNS_MAX = 7"))
        assertTrue(bookshelfFragment.contains("initialSpacing = AppConfig.bookshelfMargin"))
        assertTrue(bookshelfFragment.contains("spacingTitleRes = R.string.margin"))
        assertTrue(bookshelfFragment.contains("onSpacingChanging = ::setBookshelfGridSpacing"))
        assertTrue(bookshelfFragment.contains("onSpacingChanged = ::setBookshelfGridSpacing"))
        assertTrue(bookshelfFragment.contains("fragment.updateBookshelfLayout(gridColumns)"))
        assertTrue(bookshelfFragment.contains("fragment.updateBookshelfSpacing(spacing)"))
        assertFalse(bookshelfFragment.contains("activity?.recreate()"))

        assertTrue(exploreFragment.contains("binding.btnDiscoverLayoutToggle.setOnLongClickListener"))
        assertTrue(exploreFragment.contains("showDiscoverGridColumnsPopup(it)"))
        assertTrue(exploreFragment.contains("GridColumnsPopup.show("))
        assertTrue(exploreFragment.contains("minColumns = DISCOVER_GRID_COLUMNS_MIN"))
        assertTrue(exploreFragment.contains("maxColumns = DISCOVER_GRID_COLUMNS_MAX"))

        assertTrue(sliderPopup.contains("object GridColumnsPopup"))
        assertTrue(sliderPopup.contains("initialSpacing: Int? = null"))
        assertTrue(sliderPopup.contains("onSpacingChanging: ((Int) -> Unit)? = null"))
        assertTrue(sliderPopup.contains("addSlider("))
        assertTrue(sliderPopup.contains("spacingTitleRes"))
        assertTrue(sliderPopup.contains("max = maxColumns - minColumns"))
        assertTrue(sliderPopup.contains("progress = (initialColumns - minColumns).coerceIn(0, max)"))
        assertTrue(sliderPopup.contains("valueFormat = { (it + minColumns).toString() }"))

        assertTrue(bookshelfConfig.contains("@string/layout_grid7"))
        assertTrue(defaultStrings.contains("<string name=\"layout_grid7\">Grid-7</string>"))
        assertTrue(zhStrings.contains("<string name=\"layout_grid7\">网格七列</string>"))
    }

    @Test
    fun bookshelfStyle1LayoutSwitchSkipsDestroyedChildViews() {
        val booksFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/books/BooksFragment.kt")
            .readText()
            .replace("\r\n", "\n")
        val updateLayout = booksFragment.substringAfter("fun updateBookshelfLayout(layout: Int)")
            .substringBefore("fun updateBookshelfSpacing(spacing: Int)")
        val updateSpacing = booksFragment.substringAfter("fun updateBookshelfSpacing(spacing: Int)")
            .substringBefore("private fun upFastScrollerBar")
        val lifecycleGuardIndex = updateLayout.indexOf("if (view == null) return")
        val layoutManagerIndex = updateLayout.indexOf("updateLayoutManager()")
        val spacingLifecycleGuardIndex = updateSpacing.indexOf("if (view == null) return")
        val invalidateDecorationsIndex = updateSpacing.indexOf("binding.rvBookshelf.invalidateItemDecorations()")

        assertTrue(
            "BooksFragment must remember the selected layout before skipping a destroyed view",
            updateLayout.contains("bookshelfLayout = newLayout\n        if (view == null) return")
        )
        assertTrue(
            "BooksFragment must not access binding/updateLayoutManager after its view is destroyed",
            lifecycleGuardIndex in 0 until layoutManagerIndex
        )
        assertTrue(
            "BooksFragment must remember the selected spacing before skipping a destroyed view",
            updateSpacing.contains("bookshelfMargin = newSpacing\n        if (view == null) return")
        )
        assertTrue(
            "BooksFragment must not access binding/invalidateItemDecorations after its view is destroyed",
            spacingLifecycleGuardIndex in 0 until invalidateDecorationsIndex
        )
    }

    @Test
    fun bookshelfLayoutSwitchPreservesGridColumnsAndSpacingPreferences() {
        val style1Fragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/BookshelfFragment1.kt")
            .readText()
            .replace("\r\n", "\n")
        val style2Fragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BookshelfFragment2.kt")
            .readText()
            .replace("\r\n", "\n")
        val appConfig = repoFile("app/src/main/java/io/wanjuan/app/help/config/AppConfig.kt")
            .readText()
            .replace("\r\n", "\n")
        val preferKey = repoFile("app/src/main/java/io/wanjuan/app/constant/PreferKey.kt").readText()

        assertTrue(preferKey.contains("const val bookshelfGridColumns = \"bookshelfGridColumns\""))
        assertTrue(appConfig.contains("var bookshelfGridColumns: Int"))
        assertTrue(
            appConfig.contains(
                "get() = appCtx.getPrefInt(\n" +
                    "            PreferKey.bookshelfGridColumns,\n" +
                    "            appCtx.getPrefInt(PreferKey.bookshelfLayout, 2).coerceAtLeast(2)\n" +
                    "        ).coerceIn(2, 7)"
            )
        )
        assertTrue(appConfig.contains("set(value) = appCtx.putPrefInt(PreferKey.bookshelfGridColumns, value.coerceIn(2, 7))"))

        listOf(style1Fragment, style2Fragment).forEach { fragment ->
            val switchBlock = fragment.substringAfter("private fun switchBookshelfLayout()")
                .substringBefore("private fun showBookshelfGridColumnsPopup")
            val columnsBlock = fragment.substringAfter("private fun setBookshelfGridColumns(columns: Int)")
                .substringBefore("private fun setBookshelfGridSpacing")
            val spacingBlock = fragment.substringAfter("private fun setBookshelfGridSpacing(spacing: Int)")
                .substringBefore("private fun updateBookshelfLayoutToggleIcon")

            assertTrue(switchBlock.contains("val currentLayout = AppConfig.bookshelfLayout"))
            assertTrue(switchBlock.contains("AppConfig.bookshelfGridColumns = currentLayout"))
            assertTrue(switchBlock.contains("else AppConfig.bookshelfGridColumns"))
            assertFalse(switchBlock.contains("else 2"))
            assertTrue(fragment.contains("initialColumns = AppConfig.bookshelfGridColumns"))
            assertTrue(columnsBlock.contains("AppConfig.bookshelfGridColumns = gridColumns"))
            assertTrue(columnsBlock.contains("AppConfig.bookshelfLayout = gridColumns"))
            assertTrue(spacingBlock.contains("AppConfig.bookshelfMargin = gridSpacing"))
        }
    }

    @Test
    fun bookshelfFolderStyleKeepsLayoutTogglePopupAndPrimaryTextOverflow() {
        val layout = parseXml(repoFile("app/src/main/res/layout/fragment_bookshelf2.xml"))
        val fragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BookshelfFragment2.kt").readText()
        val toggle = layout.elementById("btn_bookshelf_layout_toggle")

        assertEquals("@string/switchLayout", toggle.androidAttr("contentDescription"))
        assertEquals("@drawable/ic_lucide_layout_grid", toggle.androidAttr("src"))
        assertEquals("@color/primaryText", toggle.androidAttr("tint"))
        assertEquals("@dimen/discover_top_action_button_size", toggle.androidAttr("layout_marginEnd"))
        assertEquals("parent", toggle.appAttr("layout_constraintEnd_toEndOf"))
        assertTrue(fragment.contains("import io.wanjuan.app.lib.theme.primaryTextColor"))
        assertTrue(fragment.contains("binding.titleBar.setColorFilter(primaryTextColor)"))
        assertTrue(fragment.contains("binding.btnBookshelfLayoutToggle.setOnClickListener"))
        assertTrue(fragment.contains("binding.btnBookshelfLayoutToggle.setOnLongClickListener"))
        assertTrue(fragment.contains("showBookshelfGridColumnsPopup(it)"))
        assertTrue(fragment.contains("GridColumnsPopup.show("))
        assertTrue(fragment.contains("initialSpacing = AppConfig.bookshelfMargin"))
        assertTrue(fragment.contains("onColumnsChanging = ::setBookshelfGridColumns"))
        assertTrue(fragment.contains("onSpacingChanging = ::setBookshelfGridSpacing"))
        assertTrue(fragment.contains("fun updateBookshelfLayout(layout: Int)"))
        assertTrue(fragment.contains("fun updateBookshelfSpacing(spacing: Int)"))
        assertFalse(fragment.contains("activity?.recreate()"))
    }

    @Test
    fun bookshelfTopBarsShowAiSeriesShortcutInBothStyles() {
        val style1Layout = parseXml(repoFile("app/src/main/res/layout/fragment_bookshelf1.xml"))
        val style2Layout = parseXml(repoFile("app/src/main/res/layout/fragment_bookshelf2.xml"))
        val style1Fragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/BookshelfFragment1.kt").readText()
        val style2Fragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BookshelfFragment2.kt").readText()
        val mainActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/main/MainActivity.kt").readText()
        val style1AiSeries = style1Layout.elementById("btn_bookshelf_ai_series")
        val style2AiSeries = style2Layout.elementById("btn_bookshelf_ai_series")

        listOf(style1AiSeries, style2AiSeries).forEach { button ->
            assertEquals("@string/ai_organize_series", button.androidAttr("contentDescription"))
            assertEquals("@drawable/ic_bookshelf_ai", button.androidAttr("src"))
            assertEquals("@color/primaryText", button.androidAttr("tint"))
            assertEquals("@dimen/discover_top_action_button_size", button.androidAttr("layout_width"))
            assertEquals("@dimen/discover_top_action_button_size", button.androidAttr("layout_height"))
        }
        assertEquals(
            "@id/btn_bookshelf_ai_series",
            style1Layout.elementById("title_row").appAttr("layout_constraintEnd_toStartOf")
        )
        assertEquals(
            "@id/btn_bookshelf_layout_toggle",
            style1AiSeries.appAttr("layout_constraintEnd_toStartOf")
        )
        assertEquals(
            "@id/btn_bookshelf_layout_toggle",
            style2AiSeries.appAttr("layout_constraintEnd_toStartOf")
        )
        assertTrue(style1Fragment.contains("binding.btnBookshelfAiSeries.setOnClickListener"))
        assertTrue(style2Fragment.contains("binding.btnBookshelfAiSeries.setOnClickListener"))
        assertTrue(style1Fragment.contains("organizeShelfSeries()"))
        assertTrue(style2Fragment.contains("organizeShelfSeries()"))
        assertTrue(mainActivity.contains("fun openReadRecordPage()"))
        assertTrue(mainActivity.contains("ReadRecordActivity::class.java"))
    }

    @Test
    fun mangaReaderToolbarUsesCompactLucideActionsMatchingDiscoverIconScale() {
        val mangaMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/MangaMenu.kt").readText()
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val bookMangaMenu = parseXml(repoFile("app/src/main/res/menu/book_manga.xml"))
        val dimens = repoFile("app/src/main/res/values/dimens.xml").readText()

        assertTrue(mangaMenu.contains("R.dimen.read_top_bar_button_size"))
        assertTrue(mangaMenu.contains("R.dimen.read_top_bar_icon_size"))
        assertTrue(mangaMenu.contains("titleBar.toolbar.updateLayoutParams<ViewGroup.LayoutParams>"))
        assertTrue(mangaMenu.contains("height = topBarButtonSize()"))
        assertTrue(mangaMenu.contains("titleBar.toolbar.minimumHeight = topBarButtonSize()"))
        assertTrue(mangaMenu.contains("R.drawable.ic_lucide_arrow_left"))
        assertTrue(mangaMenu.contains("R.drawable.ic_lucide_more_vertical"))
        assertTrue(mangaMenu.contains("private fun syncToolbarActionIconSize()"))
        assertTrue(mangaMenu.contains("val iconSize = topBarIconSize()"))
        assertTrue(mangaMenu.contains("toolbarIconColor = Color.WHITE"))
        assertTrue(mangaMenu.contains("fun refreshMenuColorFilter()"))
        assertTrue(mangaActivity.contains("binding.mangaMenu.refreshMenuColorFilter()"))
        assertTrue(dimens.contains("<dimen name=\"discover_top_action_button_size\">48dp</dimen>"))
        assertTrue(dimens.contains("<dimen name=\"discover_top_action_button_padding\">13dp</dimen>"))

        assertEquals(
            "@drawable/ic_lucide_shuffle",
            bookMangaMenu.elementById("menu_change_source").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_refresh_cw",
            bookMangaMenu.elementById("menu_refresh").androidAttr("icon")
        )
        assertEquals(
            "@drawable/ic_lucide_list",
            bookMangaMenu.elementById("menu_catalog").androidAttr("icon")
        )
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_shuffle.xml").exists())
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_refresh_cw.xml").exists())
        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_more_vertical.xml").exists())
    }

    @Test
    fun mangaReaderMovesBookTitleBelowToolbarLikeTextReader() {
        val mangaMenuLayout = parseXml(repoFile("app/src/main/res/layout/view_manga_menu.xml"))
        val mangaMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/MangaMenu.kt").readText()

        assertEquals("18sp", mangaMenuLayout.elementById("tv_chapter_name").androidAttr("textSize"))
        assertEquals("12sp", mangaMenuLayout.elementById("tv_chapter_url").androidAttr("textSize"))
        assertTrue(mangaMenu.contains("titleBar.title = null"))
        assertFalse(mangaMenu.contains("titleBar.title = ReadManga.book?.name"))
        assertTrue(mangaMenu.contains("tvChapterName.text = ReadManga.book?.name.orEmpty()"))
        assertTrue(mangaMenu.contains("tvChapterUrl.text = it.chapter.title"))
        assertTrue(mangaMenu.contains("tvChapterUrl.tag = it.chapter.getAbsoluteURL()"))
        assertTrue(mangaMenu.contains("val url = tvChapterUrl.tag as? String ?: return@OnClickListener"))
        assertTrue(mangaMenu.contains("ReadManga.bookSource"))
        assertFalse(mangaMenu.contains("val url = tvChapterUrl.text.toString().trim()"))
    }

    @Test
    fun discoverGridLayoutColumnsAreConfigurableFromSettings() {
        val exploreFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()
        val exploreShowAdapter = repoFile("app/src/main/java/io/wanjuan/app/ui/book/explore/ExploreShowAdapter.kt").readText()
        val appConfig = repoFile("app/src/main/java/io/wanjuan/app/help/config/AppConfig.kt").readText()
        val preferKey = repoFile("app/src/main/java/io/wanjuan/app/constant/PreferKey.kt").readText()
        val defaultStrings = repoFile("app/src/main/res/values/strings.xml").readText()
        val zhStrings = repoFile("app/src/main/res/values-zh/strings.xml").readText()

        assertTrue(preferKey.contains("const val modernDiscoveryGridColumns = \"modernDiscoveryGridColumns\""))
        assertTrue(appConfig.contains("var modernDiscoveryGridColumns: Int"))
        assertTrue(appConfig.contains("get() = appCtx.getPrefInt(PreferKey.modernDiscoveryGridColumns, 2).coerceIn(2, 7)"))
        assertTrue(appConfig.contains("set(value) = appCtx.putPrefInt(PreferKey.modernDiscoveryGridColumns, value.coerceIn(2, 7))"))
        assertTrue(exploreFragment.contains("private const val DISCOVER_GRID_COLUMNS_MIN = 2"))
        assertTrue(exploreFragment.contains("private const val DISCOVER_GRID_COLUMNS_MAX = 7"))
        assertTrue(exploreFragment.contains("addDiscoverGridColumnsSeekBar"))
        assertTrue(exploreFragment.contains("discoverBookAdapter.gridColumns = AppConfig.modernDiscoveryGridColumns"))
        assertTrue(exploreShowAdapter.contains("var gridColumns: Int = 2"))
        assertTrue(exploreShowAdapter.contains("val isCompact = gridColumns >= 3"))
        assertTrue(defaultStrings.contains("<string name=\"discover_grid_columns\">Items per row</string>"))
        assertTrue(zhStrings.contains("<string name=\"discover_grid_columns\">每行数量</string>"))
    }

    @Test
    fun discoverSourcePickerHighlightsAndScrollsToSelectedSource() {
        val exploreFragment = repoFile("app/src/main/java/io/wanjuan/app/ui/main/explore/ExploreFragment.kt").readText()
        val sourceSelectDialog = repoFile("app/src/main/java/io/wanjuan/app/ui/widget/SourceSelectDialog.kt").readText()

        assertTrue(exploreFragment.contains("selectedKey = selectedDiscoverSourcePart?.bookSourceUrl"))
        assertTrue(sourceSelectDialog.contains("val selectedIndex = filteredItems.indexOfFirst"))
        assertTrue(sourceSelectDialog.contains("recyclerView.scrollToPosition(selectedIndex)"))
        assertTrue(sourceSelectDialog.contains("holder.bind(displayName(item), selected)"))
        assertTrue(sourceSelectDialog.contains("val accentColor = context.accentColor"))
        assertTrue(sourceSelectDialog.contains("ColorUtils.adjustAlpha(accentColor, 0.16f)"))
        assertFalse(sourceSelectDialog.contains("selectedPrefix + displayName(item)"))
    }

    @Test
    fun onlyTheActiveWorkbenchIsMountedWhenTheReaderOpens() {
        val layout = readMenuLayout()
        val dock = layout.elementById("bottom_menu")
        assertEquals(0, dock.getElementsByTagName("*").length)
        val stub = layout.elementById("reader_layout_editor_stub")
        assertEquals("ViewStub", stub.tagName)
        assertEquals("@layout/view_reader_layout_editor", stub.androidAttr("layout"))
        assertEquals("@+id/layout_margin_adjust_overlay", stub.androidAttr("inflatedId"))
        val editor = editorLayout()
        assertEquals("@+id/layout_margin_adjust_overlay", editor.androidAttr("id"))
        assertEquals("gone", editor.androidAttr("visibility"))
        assertTrue(layout.elementsByName("SeekBar").isEmpty())
        for (id in listOf("fl_expanded_panel", "bottom_tab_bar", "layout_margin_adjust_content")) {
            assertFalse(layout.hasElementById(id))
        }
        val host = readerSource("ReadMenu")
        assertTrue(host.contains("binding.bottomMenu.addView("))
        assertFalse(host.contains("BottomTabMode"))
        assertFalse(host.contains("performClick()"))
    }

    @Test
    fun tocAndBookmarksUseAnAnchoredFastScroller() {
        val list = readerSource("ReadMenuWorkbench").substringAfter("private fun createList(")
            .substringBefore("private data class Entry")
        assertTrue(list.contains("FastScrollRecyclerView(context)"))
        assertTrue(list.contains("id = View.generateViewId()"))
        assertTrue(list.contains("setFastScrollEnabled(true)"))
        assertTrue(list.contains("setHideScrollbar(true)"))
        assertTrue(list.contains("FrameLayout(context)"))
    }

    @Test
    fun fastScrollerHidesHandleWhenContentDoesNotOverflow() {
        val fastScroller =
            repoFile("app/src/main/java/io/wanjuan/app/ui/widget/recycler/scroller/FastScroller.kt")
                .readText()
        val fastScrollRecyclerView =
            repoFile("app/src/main/java/io/wanjuan/app/ui/widget/recycler/scroller/FastScrollRecyclerView.kt")
                .readText()

        assertTrue(fastScroller.contains("private fun isRecyclerScrollable(): Boolean"))
        assertTrue(fastScroller.contains("return recyclerView.computeVerticalScrollRange() > scrollExtent"))
        assertTrue(fastScroller.contains("private fun syncScrollbarVisibility()"))
        assertTrue(fastScroller.contains("val scrollable = isEnabled && isRecyclerScrollable()"))
        assertTrue(fastScroller.contains("mScrollbar.visibility = View.INVISIBLE"))
        assertTrue(fastScroller.contains("if (!isRecyclerScrollable()) {\n                    syncScrollbarVisibility()\n                    return false\n                }"))
        assertTrue(fastScroller.contains("adapter?.registerAdapterDataObserver(mAdapterDataObserver)"))
        assertTrue(fastScrollRecyclerView.contains("mFastScroller.onRecyclerViewAdapterChanged()"))
        assertTrue(fastScrollRecyclerView.contains("fun setFastScrollHandlePadding(start: Int, end: Int)"))
    }

    @Test
    fun readMenuTopBarUsesFrostedGlassMenuSurface() {
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val initBlock = readMenu.substringAfter("private fun initView")
            .substringBefore("private fun configureCompactReadToolbar")

        assertTrue(initBlock.contains("titleBar.setBackgroundColor(Color.TRANSPARENT)"))
        assertTrue(readMenu.contains("private fun configureTopBarFrostedGlass()"))
        assertTrue(readMenu.contains("binding.titleBar.applyStatusBarPadding(withInitialPadding = true)"))
        assertFalse(initBlock.contains("} else if (reset) {"))
    }

    @Test
    fun readerTopBarShowsBookAndChapterInAdditionWithLoginIconAction() {
        val layout = readMenuLayout()
        val mangaLayout = parseXml(repoFile("app/src/main/res/layout/view_manga_menu.xml"))
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val mangaMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/MangaMenu.kt").readText()
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val shell = layout.elementById("title_bar_shell")
        val mangaShell = mangaLayout.elementById("title_bar_shell")
        val addition = parseXml(repoFile("app/src/main/res/layout/view_reader_title_addition.xml"))
        assertEquals("@layout/view_reader_title_addition", layout.elementById("title_bar_addition").getAttribute("layout"))
        val titleAddition = addition
        val mangaTitleAddition = mangaLayout.elementById("title_bar_addition")
        val titleInfo = addition.elementById("ll_title_info")
        val mangaTitleInfo = mangaLayout.elementById("ll_title_info")
        val sourceAction = addition.elementById("tv_source_action")
        val mangaSourceAction = mangaLayout.elementById("tv_source_action")

        assertTrue(repoFile("app/src/main/res/drawable/ic_lucide_link_2.xml").exists())
        assertEquals(mangaShell.androidAttr("layout_width"), shell.androidAttr("layout_width"))
        assertEquals(mangaShell.androidAttr("clipChildren"), shell.androidAttr("clipChildren"))
        assertEquals(mangaShell.androidAttr("clipToPadding"), shell.androidAttr("clipToPadding"))
        assertEquals(mangaShell.appAttr("layout_constraintStart_toStartOf"), shell.appAttr("layout_constraintStart_toStartOf"))
        assertEquals(mangaShell.appAttr("layout_constraintEnd_toEndOf"), shell.appAttr("layout_constraintEnd_toEndOf"))
        assertEquals(mangaTitleAddition.androidAttr("layout_height"), titleAddition.androidAttr("layout_height"))
        assertEquals(mangaTitleAddition.androidAttr("paddingStart"), titleAddition.androidAttr("paddingStart"))
        assertEquals(mangaTitleAddition.androidAttr("paddingTop"), titleAddition.androidAttr("paddingTop"))
        assertEquals(mangaTitleAddition.androidAttr("paddingEnd"), titleAddition.androidAttr("paddingEnd"))
        assertEquals(mangaTitleAddition.androidAttr("paddingBottom"), titleAddition.androidAttr("paddingBottom"))
        assertEquals(mangaTitleInfo.androidAttr("minHeight"), titleInfo.androidAttr("minHeight"))
        assertEquals(mangaTitleInfo.appAttr("layout_constraintVertical_bias"), titleInfo.appAttr("layout_constraintVertical_bias"))
        assertEquals("16sp", addition.elementById("tv_chapter_name").androidAttr("textSize"))
        assertEquals("12sp", addition.elementById("tv_chapter_url").androidAttr("textSize"))
        assertEquals("36dp", sourceAction.androidAttr("layout_height"))
        assertEquals(mangaSourceAction.androidAttr("minWidth"), sourceAction.androidAttr("minWidth"))
        assertEquals(mangaSourceAction.appAttr("radius"), sourceAction.appAttr("radius"))
        assertTrue(readMenu.contains("setupTopBarLoginAction()"))
        assertTrue(readMenu.contains("titleBar.menu.add(0, R.id.menu_login"))
        assertTrue(readMenu.contains("setIcon(R.drawable.ic_lucide_link_2)"))
        assertTrue(readMenu.contains("R.drawable.ic_lucide_user"))
        assertTrue(readMenu.contains("R.string.open_in_app_webview"))
        assertTrue(readMenu.contains("callBack.showLogin()"))
        assertTrue(mangaMenu.contains("setupTopBarLoginAction()"))
        assertTrue(mangaMenu.contains("titleBar.menu.add(0, R.id.menu_login"))
        assertTrue(mangaMenu.contains("setIcon(R.drawable.ic_lucide_link_2)"))
        assertTrue(mangaMenu.contains("R.drawable.ic_lucide_user"))
        assertTrue(mangaMenu.contains("R.string.open_in_app_webview"))
        assertTrue(mangaMenu.contains("callBack.showLogin()"))
        assertTrue(mangaMenu.contains("val source = ReadManga.bookSource"))
        assertTrue(mangaMenu.contains("isVisible = source != null"))
        assertTrue(readMenu.contains("binding.titleBarAddition.tvChapterUrl.tag = it.chapter.getAbsoluteURL()"))
        assertTrue(readMenu.contains("context.startActivity<WebViewActivity>"))
        assertTrue(readMenu.contains("putExtra(\"url\", url)"))
        assertTrue(mangaActivity.contains("override fun showLogin()"))
        assertTrue(mangaActivity.contains("startActivity<WebViewActivity>"))
        assertTrue(mangaActivity.contains("ReadManga.curMangaChapter?.chapter?.getAbsoluteURL()"))
        assertTrue(mangaActivity.contains("putExtra(\"url\", url)"))
        assertTrue(readMenu.contains("private fun updateTopBarSourceAction()"))
        assertTrue(readMenu.contains("ReadBook.bookSource?.bookSourceName ?: context.getString(R.string.book_source)"))
        assertTrue(readMenu.contains("titleBarAddition.tvSourceAction.visible()"))
        assertTrue(readMenu.contains("updateTopBarSourceAction()"))
        assertTrue(readMenu.contains("binding.titleBar.title = null"))
        assertTrue(readMenu.contains("binding.titleBarAddition.tvChapterName.text = ReadBook.book?.name.orEmpty()"))
        assertTrue(readMenu.contains("binding.titleBarAddition.tvChapterUrl.text = it.title"))
        assertTrue(readMenu.contains("binding.titleBarAddition.tvChapterUrl.tag = it.chapter.getAbsoluteURL()"))
        assertTrue(readMenu.contains("val url = titleBarAddition.tvChapterUrl.tag as? String ?: return@OnClickListener"))
        assertFalse(readMenu.contains("binding.titleBar.title = ReadBook.curTextChapter?.title"))
    }

    @Test
    fun readerNavigationSpacerUsesBookBackground() {
        val activityLayout = parseXml(repoFile("app/src/main/res/layout/activity_book_read.xml"))
        val baseReadActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/BaseReadBookActivity.kt").readText()

        assertEquals("", activityLayout.elementById("navigation_bar").androidAttr("background"))
        assertTrue(baseReadActivity.contains("binding.navigationBar.setBackgroundColor("))
        assertTrue(baseReadActivity.contains("private fun updateNavigationSpacerBackground(color: Int = ReadBookConfig.bgMeanColor)"))
        assertTrue(baseReadActivity.contains("ColorUtils.withAlpha(color, 1f)"))
    }

    @Test
    fun readerNavigationBarAlwaysUsesBookBackgroundWithoutSystemContrastScrim() {
        val baseReadActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/BaseReadBookActivity.kt").readText()
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val navBlock = baseReadActivity.substringAfter("override fun upNavigationBarColor()")
            .substringBefore("@SuppressLint(\"RtlHardcoded\")")

        assertTrue(navBlock.contains("updateReaderNavigationBarColor()"))
        assertFalse(navBlock.contains("super.upNavigationBarColor()"))
        assertTrue(baseReadActivity.contains("window.isNavigationBarContrastEnforced = false"))
        assertTrue(baseReadActivity.contains("private fun updateReaderNavigationBarColor()"))
        assertTrue(baseReadActivity.contains("val navigationColor = ReadBookConfig.bgMeanColor"))
        assertTrue(baseReadActivity.contains("setNavigationBarColorAuto(navigationColor)"))
        assertFalse(readMenu.contains("fun navigationBarSpacerColor(): Int"))
        assertFalse(readMenu.contains("bottomTabNavigationSurfaceColor"))
    }

    @Test
    fun readerPageFooterNavigationSpacerDoesNotAddExtraBottomPadding() {
        val pageView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/page/PageView.kt").readText()
        val viewExtensions = repoFile("app/src/main/java/io/wanjuan/app/utils/ViewExtensions.kt").readText()

        assertTrue(viewExtensions.contains("fun View.applyNavigationBarPadding("))
        assertTrue(pageView.contains("binding.vwNavigationBar.applyNavigationBarPadding(extraPaddingDp = 0)"))
        assertFalse(pageView.contains("binding.vwNavigationBar.applyNavigationBarPadding()"))
    }

    @Test
    fun chapterCachingTracksInFlightWorkAndChecksTheBookBeforeUpdatingTheList() {
        val workbench = readerSource("ReadMenuWorkbench")
        val download = workbench.substringAfter("private fun cacheChapter").substringBefore("private fun renderChapters")
        assertTrue(download.contains("!downloadingChapters.add(index)"))
        assertTrue(download.contains("ReadBook.loadContentAwait(index, upContent = false)"))
        assertTrue(download.contains("BookHelp.hasContent(book, chapter)"))
        assertTrue(download.contains("currentBookUrl == book.bookUrl"))
        assertTrue(download.substringAfter("finally").contains("downloadingChapters.remove(index)"))
        assertTrue(workbench.contains("ReadBook.isLocalBook || cached || downloading"))
        assertTrue(workbench.contains("context.getString(R.string.downloading)"))
    }

    @Test
    fun animationPreviewsApplyTheChosenModeAndClearAnExplicitBookOverride() {
        val panel = readerSource("ReadMenuWorkbench").substringAfter("private fun buildTurning(")
            .substringBefore("private fun buildBackground(")
        for (anim in listOf("coverPageAnim", "linkedCoverPageAnim", "slidePageAnim", "simulationPageAnim", "scrollPageAnim", "noAnim")) {
            assertTrue(anim, panel.contains("PageAnim.$anim"))
        }
        assertTrue(panel.contains("PageAnimPreviewDrawable("))
        assertTrue(panel.contains("ReadBookConfig.pageAnim = mode"))
        assertTrue(panel.contains("ReadBook.book?.setPageAnim(null)"))
        assertTrue(panel.contains("ReadBook.saveRead()"))
    }

    @Test
    fun legacyPageAnimSelectorPersistsBookOverrideImmediately() {
        val activity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/BaseReadBookActivity.kt").readText()
        val selectorBlock = activity.substringAfter("fun showPageAnimConfig(success: () -> Unit) {")
            .substringBefore("\n    fun isPrevKey")

        assertTrue(selectorBlock.contains("ReadBook.book?.setPageAnim(items.getOrNull(i)?.second ?: -1)"))
        assertTrue(selectorBlock.contains("ReadBook.saveRead()"))
        assertTrue(selectorBlock.contains("success()"))
    }

    @Test
    fun readerControlsPreviewChangesButProgressCommitsOnlyAfterRelease() {
        val workbench = readerSource("ReadMenuWorkbench")
        val slider = workbench.substringAfter("private fun readerSlider").substringBefore("private fun slider(")
        assertTrue(slider.contains("preview(progress + min)"))
        assertTrue(slider.contains("if (!commitOnly || !tracking) change(progress + min)"))
        assertTrue(slider.contains("if (cancelled) pendingRefresh = true else change(seekBar.progress + min)"))
        assertTrue(workbench.substringAfter("private fun progressSlider").substringBefore("private fun buildProgress")
            .contains("commitOnly = true"))
    }

    @Test
    fun mangaProgressMinimapPreviewScrollsWithinCurrentChapterPixelsWhileCommitSavesProgress() {
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val minimapView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt").readText()
        val progressScrollBody = mangaActivity.substringAfter("private fun scrollToMangaProgress(ratio: Float, commit: Boolean)")
            .substringBefore("private data class MangaChapterScrollTarget")
        val continuousScrollBody = mangaActivity.substringAfter("private fun scrollMangaBodyToProgressRatio(")
            .substringBefore("private fun scrollMangaBodyToChapterBoundaryIfNeeded")
        val progressUpdateBody = mangaActivity.substringAfter("private fun syncMangaProgressAfterScroll(commit: Boolean, targetPage: Int? = null)")
            .substringBefore("private fun adapterPositionForMangaPage")

        assertTrue(minimapView.contains("fun clearPinnedProgressRatio()"))
        assertTrue(mangaActivity.contains("binding.mangaProgressMinimap.clearPinnedProgressRatio()"))
        assertTrue(progressScrollBody.contains("binding.recyclerView.stopScroll()"))
        assertTrue(progressScrollBody.contains("val target = scrollMangaBodyToProgressRatio(ratio)"))
        assertTrue(progressScrollBody.contains("syncMangaProgressAfterScroll(commit, target?.pageIndex)"))
        assertFalse(progressScrollBody.contains("mangaProgressMinimapDragScrollRange"))
        assertFalse(progressScrollBody.contains("targetMangaPageForProgress"))
        assertFalse(progressScrollBody.contains("upMangaProgressAfterScroll(targetPage, commit)"))
        assertFalse(progressScrollBody.contains("scrollToMangaPage(targetPage, commit)"))
        assertTrue(continuousScrollBody.contains("val target = targetMangaChapterScrollOffsetForProgress(ratio) ?: return null"))
        assertTrue(continuousScrollBody.contains("scrollToCurrentMangaChapterOffset(target.pageIndex, target.offsetPx)"))
        assertTrue(continuousScrollBody.contains("return target"))
        assertTrue(mangaActivity.contains("private data class MangaChapterScrollTarget("))
        assertTrue(mangaActivity.contains("private fun targetMangaChapterScrollOffsetForProgress(ratio: Float): MangaChapterScrollTarget?"))
        assertFalse(mangaActivity.contains("private fun targetMangaPageForProgress(ratio: Float): Int?"))
        assertFalse(mangaActivity.contains("targetMangaScrollOffsetForProgress("))
        assertFalse(mangaActivity.contains("computeVerticalScrollRange()"))
        assertFalse(progressScrollBody.contains("smoothScrollToPositionWithOffset"))
        assertTrue(progressUpdateBody.contains("val currentPage = targetPage?.let(::currentMangaPageAt)"))
        assertTrue(progressUpdateBody.indexOf("ReadManga.curPageChanged()") > progressUpdateBody.indexOf("if (commit) {"))
        assertTrue(progressUpdateBody.indexOf("ReadManga.saveRead(true)") > progressUpdateBody.indexOf("if (commit) {"))
    }

    @Test
    fun mangaProgressMinimapDragTargetsCurrentChapterOffsetsInsteadOfGlobalScrollRange() {
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val bodyScrollBody = mangaActivity.substringAfter("private fun scrollMangaBodyToProgressRatio(")
            .substringBefore("private fun scrollMangaBodyToChapterBoundaryIfNeeded")
        val progressRatioBody = mangaActivity.substringAfter("private fun currentMangaScrollProgressRatio(): Float?")
            .substringBefore("private fun currentMangaChapterScrollProgressRatio")

        assertTrue(mangaActivity.contains("private fun targetMangaChapterScrollOffsetForProgress(ratio: Float): MangaChapterScrollTarget?"))
        assertTrue(bodyScrollBody.contains("val target = targetMangaChapterScrollOffsetForProgress(ratio) ?: return null"))
        assertTrue(bodyScrollBody.contains("scrollToCurrentMangaChapterOffset(target.pageIndex, target.offsetPx)"))
        assertTrue(bodyScrollBody.contains("return target"))
        assertFalse(mangaActivity.contains("private fun targetMangaPageForProgress(ratio: Float): Int?"))
        assertFalse(bodyScrollBody.contains("targetMangaScrollOffsetForProgress"))
        assertTrue(progressRatioBody.contains("currentMangaChapterScrollProgressRatio()?.let { return it }"))
        assertTrue(progressRatioBody.contains("return pageProgressRatio(progressPageCount(pageCount), progressPageIndex(ReadManga.durChapterPos))"))
        assertFalse(progressRatioBody.contains("currentMangaProgressMinimapScrollRange()"))
    }

    @Test
    fun mangaProgressMinimapDragUsesThumbCenterAsProgressBaseline() {
        val minimapView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt").readText()
        val ratioBody = minimapView.substringAfter("private fun ratioForY(y: Float): Float")
            .substringBefore("private fun ratioForThumbCenterY")
        val beginDragBody = minimapView.substringAfter("private fun beginDrag(y: Float): Boolean")
            .substringBefore("private fun isTouchInsideThumb")
        val drawThumbBody = minimapView.substringAfter("private fun drawThumb(canvas: Canvas)")
            .substringBefore("private fun thumbHeight")

        assertTrue(minimapView.contains("private var dragThumbTouchOffset = 0f"))
        assertTrue(beginDragBody.contains("dragThumbTouchOffset = ProgressMinimapDragCalculator.dragTouchOffset("))
        assertTrue(ratioBody.contains("val thumbHeight = thumbHeight(trackRect.height())"))
        assertTrue(ratioBody.contains("val centerY = y - dragThumbTouchOffset + thumbHeight / 2f"))
        assertTrue(ratioBody.contains("return ratioForThumbCenterY(centerY)"))
        assertTrue(minimapView.contains("private fun ratioForThumbCenterY(centerY: Float): Float"))
        assertTrue(minimapView.contains("ProgressMinimapDragCalculator.ratioForTrackY("))
        assertTrue(ratioBody.contains("dragThumbTouchOffset"))
        assertTrue(drawThumbBody.contains("val centerY = thumbCenterYForRatio(ratio)"))
        assertTrue(drawThumbBody.contains("top = centerY - thumbHeight / 2f"))
    }

    @Test
    fun mangaProgressMinimapStartsDraggingBeforeTrackPreviewScroll() {
        val minimapView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt").readText()
        val actionDownBody = minimapView.substringAfter("MotionEvent.ACTION_DOWN -> {")
            .substringBefore("MotionEvent.ACTION_MOVE -> {")

        assertTrue(actionDownBody.contains("isDragging = true"))
        assertTrue(
            actionDownBody.indexOf("isDragging = true") <
                    actionDownBody.indexOf("beginDrag(event.y)")
        )
    }

    @Test
    fun mangaProgressMinimapPreviewStaysWithinCurrentChapterPageRange() {
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val preScrollBody = mangaActivity.substringAfter("private fun trackScrolledPage(")
            .substringBefore("private inline fun forEachMangaAdapter")
        val bindBody = mangaActivity.substringAfter("private fun bindMangaProgressMinimap()")
            .substringBefore("private fun setupMangaMinimapAppearance()")
        val previewBody = mangaActivity.substringAfter("private fun previewMangaProgressMinimap(ratio: Float)")
            .substringBefore("private fun commitMangaProgressMinimap")
        val commitBody = mangaActivity.substringAfter("private fun commitMangaProgressMinimap(ratio: Float)")
            .substringBefore("private fun scrollToMangaProgress")
        val scrollBody = mangaActivity.substringAfter("private fun scrollToMangaProgress(ratio: Float, commit: Boolean)")
            .substringBefore("private data class MangaChapterScrollTarget")
        val bodyScrollBody = mangaActivity.substringAfter("private fun scrollMangaBodyToProgressRatio(")
            .substringBefore("private fun scrollMangaBodyToChapterBoundaryIfNeeded")
        val boundaryBody = mangaActivity.substringAfter("private fun scrollMangaBodyToChapterBoundaryIfNeeded(ratio: Float)")
            .substringBefore("private fun scrollToMangaChapterEnd")
        val chapterEndBody = mangaActivity.substringAfter("private fun scrollToMangaChapterEnd(): Boolean")
            .substringBefore("private fun currentMangaScrollProgressRatio")
        val progressRatioBody = mangaActivity.substringAfter("private fun currentMangaScrollProgressRatio(): Float?")
            .substringBefore("private fun currentMangaChapterScrollProgressRatio")
        val clampBody = mangaActivity.substringAfter("private fun clampMangaProgressMinimapDragWithinCurrentChapter(")
            .substringBefore("private fun syncMangaProgressAfterScroll")
        val touchBody = mangaActivity.substringAfter("setOnTouchListener { _, event ->")
            .substringBefore("false")
        val previousChapterClickBody = bindBody.substringAfter("binding.btnMangaMinimapPrevious.setOnClickListener")
            .substringBefore("binding.btnMangaMinimapNext.setOnClickListener")
        val nextChapterClickBody = bindBody.substringAfter("binding.btnMangaMinimapNext.setOnClickListener")
            .substringBefore("private fun")

        assertFalse(mangaActivity.contains("private data class MangaProgressMinimapDragScrollRange"))
        assertFalse(mangaActivity.contains("mangaProgressMinimapDragScrollRange"))
        assertTrue(mangaActivity.contains("private var committedMangaProgressMinimapRatio: Float? = null"))
        assertTrue(mangaActivity.contains("private var committedMangaProgressMinimapChapterIndex: Int? = null"))
        assertTrue(mangaActivity.contains("private fun rememberCommittedMangaProgressMinimapRatio(ratio: Float)"))
        assertTrue(mangaActivity.contains("private fun clearCommittedMangaProgressMinimapRatio()"))
        assertTrue(previewBody.contains("scrollToMangaProgress(ratio, commit = false)"))
        assertFalse(previewBody.contains("ensureMangaProgressMinimapDragScrollRange()"))
        assertTrue(commitBody.contains("rememberCommittedMangaProgressMinimapRatio(ratio)"))
        assertTrue(scrollBody.contains("val target = scrollMangaBodyToProgressRatio(ratio)"))
        assertTrue(scrollBody.contains("syncMangaProgressAfterScroll(commit, target?.pageIndex)"))
        assertTrue(bodyScrollBody.contains("ratio: Float"))
        assertTrue(bodyScrollBody.contains("scrollMangaBodyToChapterBoundaryIfNeeded(ratio)?.let { return it }"))
        assertTrue(bodyScrollBody.contains("val target = targetMangaChapterScrollOffsetForProgress(ratio) ?: return null"))
        assertTrue(bodyScrollBody.contains("scrollToCurrentMangaChapterOffset(target.pageIndex, target.offsetPx)"))
        assertTrue(bodyScrollBody.contains("return target"))
        assertTrue(mangaActivity.contains("private fun scrollMangaBodyToChapterBoundaryIfNeeded(ratio: Float): MangaChapterScrollTarget?"))
        assertTrue(boundaryBody.contains("progress >= 1f -> {"))
        assertTrue(boundaryBody.contains("if (scrollToMangaChapterEnd())"))
        assertTrue(mangaActivity.contains("private fun scrollToMangaChapterEnd(): Boolean"))
        assertTrue(chapterEndBody.contains("val endBoundaryPosition = adapterPositionAfterCurrentMangaChapter(ReadManga.durChapterIndex)"))
        assertTrue(chapterEndBody.contains("val activePosition = activeAdapterPositionForFullItem(endBoundaryPosition)"))
        assertTrue(chapterEndBody.contains("scrollMangaProgressToPositionWithOffset(activePosition, currentMangaScrollExtent())"))
        assertTrue(mangaActivity.contains("mLayoutManager.scrollToPositionWithOffset(position, offsetPx)"))
        assertTrue(mangaActivity.contains("private data class MangaChapterScrollTarget("))
        assertTrue(mangaActivity.contains("private fun targetMangaChapterScrollOffsetForProgress(ratio: Float): MangaChapterScrollTarget?"))
        assertFalse(mangaActivity.contains("private fun targetMangaPageForProgress(ratio: Float): Int?"))
        assertTrue(progressRatioBody.contains("committedMangaProgressMinimapRatio()?.let { return it }"))
        assertTrue(progressRatioBody.contains("currentMangaChapterScrollProgressRatio()?.let { return it }"))
        assertTrue(progressRatioBody.contains("return pageProgressRatio(progressPageCount(pageCount), progressPageIndex(ReadManga.durChapterPos))"))
        assertFalse(mangaActivity.contains("private fun currentMangaProgressMinimapScrollRange()"))
        assertFalse(mangaActivity.contains("private fun ensureMangaProgressMinimapDragScrollRange()"))
        assertTrue(mangaActivity.contains("private fun adapterPositionAfterCurrentMangaChapter(chapterIndex: Int): Int?"))
        assertTrue(mangaActivity.contains("private fun currentMangaScrollExtent(): Int"))
        assertFalse(commitBody.contains("try {"))
        assertFalse(commitBody.contains("finally {"))
        assertTrue(preScrollBody.contains("binding.mangaProgressMinimap.isDraggingProgress()"))
        assertTrue(preScrollBody.contains("committedMangaProgressMinimapRatio() != null"))
        assertTrue(mangaActivity.contains("trackScrolledPage(item as? BaseMangaPage, distance)"))
        assertTrue(preScrollBody.contains("clampMangaProgressMinimapDragWithinCurrentChapter(item)\n            return"))
        assertTrue(mangaActivity.contains("private fun clampMangaProgressMinimapDragWithinCurrentChapter("))
        assertTrue(clampBody.contains("scrollToMangaChapterEnd()"))
        assertTrue(clampBody.contains("scrollToCurrentMangaChapterOffset(0, 0)"))
        assertTrue(clampBody.contains("committedMangaProgressMinimapRatio() != null"))
        assertTrue(touchBody.contains("MotionEvent.ACTION_DOWN"))
        assertTrue(touchBody.contains("clearCommittedMangaProgressMinimapRatio()"))
        assertTrue(previousChapterClickBody.contains("clearCommittedMangaProgressMinimapRatio()"))
        assertTrue(nextChapterClickBody.contains("clearCommittedMangaProgressMinimapRatio()"))
        assertFalse(bindBody.contains("binding.mangaProgressMinimap.onProgressDragFinished"))
        assertFalse(mangaActivity.contains("private fun finishMangaProgressMinimapDrag()"))
    }

    @Test
    fun mangaProgressMinimapRecoversCurrentPageWithoutRestartingAnActiveDecode() {
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val minimapView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt").readText()
        val bindBody = mangaActivity.substringAfter("private fun bindMangaProgressMinimap()")
            .substringBefore("private fun setupMangaMinimapAppearance()")

        assertTrue(minimapView.contains("var onThumbnailReady: ((pageIndex: Int, imageUrl: String) -> Unit)? = null"))
        assertTrue(minimapView.contains("onThumbnailReady?.invoke(index, url)"))
        assertTrue(bindBody.contains("binding.mangaProgressMinimap.onThumbnailReady = ::reloadMangaProgressPageIfCurrent"))
        assertTrue(mangaActivity.contains("private fun reloadMangaProgressPageIfCurrent(pageIndex: Int, imageUrl: String)"))
        assertTrue(mangaActivity.contains("val targetChapterIndex = ReadManga.durChapterIndex"))
        assertTrue(
            mangaActivity.contains(
                "binding.recyclerView.post {\n" +
                        "            if (ReadManga.durChapterIndex != targetChapterIndex || ReadManga.durChapterPos != pageIndex) {\n" +
                        "                return@post\n" +
                        "            }\n" +
                        "            if (currentMangaImageUrlAt(pageIndex) != imageUrl) {\n" +
                        "                return@post\n" +
                        "            }\n" +
                        "            reloadMangaProgressPage(pageIndex)"
            )
        )
        assertTrue(mangaActivity.contains("val holder = binding.recyclerView.findViewHolderForAdapterPosition(itemPos) as? MangaAdapter.PageViewHolder"))
        val recovery = mangaActivity.substringAfter("private fun reloadMangaProgressPage(pageIndex: Int)")
            .substringBefore("private fun scrollMangaBodyToProgressRatio")
        assertTrue(recovery.contains("holder?.recoverFromCache(page)"))
        assertFalse(recovery.contains("notifyItemChanged("))
    }

    @Test
    fun mangaProgressMinimapThumbnailsDoNotQueueWholeChapterBeforeBodyImage() {
        val minimapView = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt").readText()
        val mangaViewHolder = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/recyclerview/MangaVH.kt").readText()
        val mangaAdapter = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/recyclerview/MangaAdapter.kt").readText()

        assertTrue(minimapView.contains("private val thumbnailLoadingIndexes = mutableSetOf<Int>()"))
        assertTrue(minimapView.contains("private const val MAX_THUMBNAIL_REQUESTS"))
        assertTrue(minimapView.contains("val remainingSlots = MAX_THUMBNAIL_REQUESTS - thumbnailLoadingIndexes.size"))
        assertTrue(minimapView.contains("sortedWith(compareBy<Int> { kotlin.math.abs(it - progress) }"))
        assertTrue(minimapView.contains(".take(remainingSlots)"))
        assertTrue(minimapView.contains("thumbnailLoadingIndexes.remove(index)"))
        assertTrue(minimapView.contains("maybeLoadThumbnails()"))
        assertTrue(minimapView.contains("prioritizeCurrentThumbnail()"))
        assertTrue(minimapView.contains("cancelThumbnailTarget(index)"))
        assertTrue(minimapView.contains("!isShown"))
        assertTrue(minimapView.contains(".priority(Priority.LOW)"))
        assertFalse(minimapView.contains("imageUrls.forEachIndexed { index, url ->"))
        assertTrue(mangaViewHolder.contains(".priority(Priority.IMMEDIATE)"))
        assertTrue(mangaAdapter.contains(".priority(Priority.LOW)"))
    }

    @Test
    fun mangaProgressMinimapStopsThumbnailRequestsBeforeActivityStop() {
        val mangaActivity = repoFile(
            "app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt"
        ).readText()
        val minimapView = repoFile(
            "app/src/main/java/io/wanjuan/app/ui/book/manga/MangaProgressMinimapView.kt"
        ).readText()
        val onResumeBody = mangaActivity.substringAfter("override fun onResume()")
            .substringBefore("override fun onPause()")
        val onPauseBody = mangaActivity.substringAfter("override fun onPause()")
            .substringBefore("override fun loadFail")
        val maybeLoadBody = minimapView.substringAfter("private fun maybeLoadThumbnails()")
            .substringBefore("private fun loadCurrentThumbnailIfNeeded()")
        val onLoadClearedBody = minimapView.substringAfter(
            "override fun onLoadCleared(placeholder: Drawable?)"
        ).substringBefore("thumbnailTargets[index] = target")

        assertTrue(onResumeBody.contains("binding.mangaProgressMinimap.resumeThumbnailLoading()"))
        assertTrue(onPauseBody.contains("binding.mangaProgressMinimap.pauseThumbnailLoading()"))
        assertTrue(
            onPauseBody.indexOf("binding.mangaProgressMinimap.pauseThumbnailLoading()") <
                onPauseBody.indexOf("super.onPause()")
        )
        assertTrue(minimapView.contains("private var thumbnailLoadingEnabled = true"))
        assertTrue(minimapView.contains("thumbnailLoadingEnabled = false\n        clearThumbnailTargets()"))
        assertTrue(maybeLoadBody.contains("!thumbnailLoadingEnabled"))
        assertTrue(maybeLoadBody.contains("windowVisibility != VISIBLE"))
        assertTrue(onLoadClearedBody.contains("post {\n                        maybeLoadThumbnails()"))
    }

    @Test
    fun expandedReaderPanelHidesMinimapUntilCollapsed() {
        val readActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadBookActivity.kt").readText()
        assertTrue(readActivity.contains("val shouldShow = show && !binding.readMenu.isExpandedPanelVisible"))
        assertTrue(readActivity.contains("binding.chapterProgressMinimapPanel.gone(!shouldShow || pageCount <= 1)"))
        assertTrue(readActivity.contains("desiredHeight.coerceAtMost(maxMinimapHeight)"))
    }

    @Test
    fun readerControlGlassWaitsForLaidOutViewsBeforeConfiguringLiquidGlass() {
        val glassStyle = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReaderGlassStyle.kt").readText()

        assertTrue(glassStyle.contains("): Boolean {"))
        assertTrue(glassStyle.contains("if (!target.isLaidOut || !liquidGlassView.isLaidOut) {\n            return false\n        }"))
        assertTrue(glassStyle.contains("return true"))
    }

    @Test
    fun readerGlassChromeKeepsBackdropVisibleForRealBlur() {
        val mangaMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/MangaMenu.kt").readText()
        val readerGlass = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReaderGlassStyle.kt").readText()

        assertDarkReaderGlassRecipe(readerGlass)
        assertTrue(mangaMenu.contains("ReaderGlassLayer(this, binding.titleBarGlassView, R.id.webtoon_frame)"))
        assertTrue(mangaMenu.contains("topGlass.configureToolbar("))
        assertFalse(mangaMenu.contains("setRefractionHeight("))
    }

    @Test
    fun readerMinimapsUseSharedChromeWithoutGlassViews() {
        val nativeMenuGlassViews = listOf(
            readMenuLayout() to "title_bar_glass_view",
            editorLayout() to "layout_margin_adjust_glass_view"
        )

        nativeMenuGlassViews.forEach { (layout, id) ->
            assertEquals(
                "com.qmdeve.liquidglass.widget.LiquidGlassView",
                layout.elementById(id).tagName
            )
        }
        assertEquals("io.wanjuan.app.ui.book.read.ChapterProgressMinimapView",
            readActivityLayout().elementById("chapter_progress_minimap").tagName)
        assertFalse(repoFile("app/src/main/res/layout/activity_book_read.xml").readText()
            .contains("chapter_progress_minimap_glass_view"))
        assertFalse(repoFile("app/src/main/res/layout/activity_manga.xml").readText()
            .contains("manga_progress_minimap_glass_view"))
        assertEquals(mangaActivityLayout().elementById("manga_progress_minimap_controls").androidAttr("layout_width"),
            mangaActivityLayout().elementById("manga_progress_minimap").androidAttr("layout_width"))
        assertEquals(readActivityLayout().elementById("chapter_progress_minimap_controls").androidAttr("layout_width"),
            readActivityLayout().elementById("chapter_progress_minimap").androidAttr("layout_width"))
    }

    @Test
    fun glassRetriesStopWhenTheLayerIsHiddenOrDetached() {
        val layer = readerSource("ReaderGlassStyle").substringAfter("internal class ReaderGlassLayer")
        assertTrue(layer.contains("!glass.isAttachedToWindow"))
        assertTrue(layer.contains("glass.isShown"))
        assertTrue(layer.contains("glass.postOnAnimation(setup)"))
        assertTrue(layer.contains("glass.removeCallbacks(setup)"))
        assertTrue(layer.contains("boundTarget !== target"))
    }

    @Test
    fun oldPageAndMoreMenuIdsAreNotSecondaryTabs() {
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()

        assertFalse(readMenu.contains("BottomTab.Page,"))
        assertFalse(readMenu.contains("BottomTab.More"))
        assertFalse(readMenu.contains("R.id.menu_read_page ->"))
        assertFalse(readMenu.contains("R.id.menu_read_more"))
    }

    @Test
    fun savingAndChangingReaderAppearanceAreSeparateOperations() {
        val workbench = readerSource("ReadMenuWorkbench")
        val save = workbench.substringAfter("private fun buildSave(").substringBefore("private fun manageTheme(")
        assertTrue(save.contains("ReadMenuThemeSuite.captureCurrent(name)"))
        assertTrue(save.contains("ReadMenuThemeSuiteStore.save(context, suite)"))
        assertTrue(save.contains("includeTypography = saveTypography"))
        assertTrue(save.contains("includeBackground = saveBackground"))
        assertTrue(save.contains("includeTurning = saveTurning"))
        assertFalse(readerSource("ReadMenu").contains("ReadMenuThemeSuiteStore"))
        assertFalse(readerSource("ReaderLayoutEditor").contains("ReadMenuThemeSuiteStore"))
        assertFalse(workbench.substringBefore("private fun buildSave(").contains("ReadMenuThemeSuiteStore.save("))
    }

    @Test
    fun themeLibrarySupportsApplyRenameDuplicateExportAndDelete() {
        val library = readerSource("ReadMenuWorkbench").substringAfter("private fun buildThemeLibrary(")
            .substringBefore("private fun buildSettings(")
        assertTrue(library.contains("suite.applyToReader()"))
        assertTrue(library.contains("ReadMenuThemeSuiteStore.rename"))
        assertTrue(library.contains("suite.copy("))
        assertTrue(library.contains("Intent.ACTION_SEND"))
        assertTrue(library.contains("ReadMenuThemeSuiteStore.delete"))
    }

    @Test
    fun savedThemeSuiteCapturesFullReaderLayoutFontAndTipSettings() {
        val suiteStore = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenuThemeSuite.kt").readText()

        listOf(
            "textBold",
            "textFont",
            "systemTypeface",
            "paddingTop",
            "paddingBottom",
            "paddingLeft",
            "paddingRight",
            "titleTopSpacing",
            "titleBottomSpacing",
            "titleSize",
            "titleMode",
            "headerMode",
            "headerPaddingTop",
            "headerPaddingBottom",
            "headerPaddingLeft",
            "headerPaddingRight",
            "showHeaderLine",
            "footerMode",
            "footerPaddingTop",
            "footerPaddingBottom",
            "footerPaddingLeft",
            "footerPaddingRight",
            "showFooterLine"
        ).forEach { field ->
            assertTrue("suite should contain $field", suiteStore.contains("val $field"))
        }

        assertTrue(suiteStore.contains("ReadBookConfig.textFont = textFont.orEmpty()"))
        assertTrue(suiteStore.contains("ReadBookConfig.systemTypeface = systemTypeface"))
        assertTrue(suiteStore.contains("ReadTipConfig.headerMode = headerMode"))
        assertTrue(suiteStore.contains("ReadTipConfig.footerMode = footerMode"))
    }

    @Test
    fun builtInFontSamplesAreHiddenAndLargeFontsAreNotPackagedAssets() {
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val builtInFonts = repoFile("app/src/main/java/io/wanjuan/app/help/config/BuiltInReadFonts.kt").readText()
        val defaultStrings = repoFile("app/src/main/res/values/strings.xml").readText()
        val zhStrings = repoFile("app/src/main/res/values-zh/strings.xml").readText()
        val movedFontNames = listOf(
            "source_han_sans_cn_regular.otf",
            "source_han_sans_sc_vf.otf",
            "harmonyos_sans_sc_regular.ttf",
            "harmonyos_sans_sc_thin.ttf",
            "harmonyos_sans_sc_light.ttf",
            "harmonyos_sans_sc_medium.ttf",
            "harmonyos_sans_sc_bold.ttf",
            "harmonyos_sans_sc_black.ttf",
            "wenyuan_sans_sc_vf.otf",
            "mi_sans_vf.ttf",
            "alimama_fang_yuan_ti_vf.ttf",
            "lxgw_wenkai_screen.ttf",
            "lxgw_neo_xihei.ttf",
            "lxgw_fasmart_gothic.ttf",
            "lxgw_zhenkai_gb_regular.ttf"
        )

        listOf(
            "read_style_font_harmonyos_sans",
            "read_style_font_sans",
            "read_style_font_wenyuan_sans_vf",
            "read_style_font_mi_sans_vf",
            "read_style_font_alimama_fang_yuan_ti_vf",
            "read_style_font_lxgw_wenkai_screen",
            "read_style_font_lxgw_neo_xihei",
            "read_style_font_lxgw_fasmart_gothic",
            "read_style_font_lxgw_zhenkai"
        ).forEach { fontString ->
            assertFalse(readMenu.contains(fontString))
        }
        assertFalse(readMenu.contains("setBuiltInFont("))
        assertFalse(readMenu.contains("isBuiltInFontSelected("))
        assertFalse(readMenu.contains("builtInTypeface("))
        assertFalse(readMenu.contains("BuiltInReadFonts."))
        movedFontNames.forEach { fontName ->
            assertFalse(repoFile("app/src/main/assets/font/$fontName").exists())
            assertTrue(repoFile("app/src/main/nonPackagedAssets/font/$fontName").exists())
        }
        assertTrue(repoFile("app/src/main/assets/font/number.ttf").exists())
        assertFalse(readMenu.contains("read_style_font_source"))
        assertFalse(readMenu.contains("SOURCE_HAN_SERIF"))
        assertFalse(builtInFonts.contains("SOURCE_HAN_SERIF"))
        assertFalse(defaultStrings.contains("read_style_font_source"))
        assertFalse(zhStrings.contains("read_style_font_source"))
        assertFalse(repoFile("app/src/main/assets/font/source_han_serif_cn_regular.otf").exists())
        assertFalse(repoFile("app/src/main/assets/font/source_han_serif_sc_vf.otf").exists())
    }

    @Test
    fun chapterLayoutKeyIncludesTypefaceInputs() {
        val readBook = repoFile("app/src/main/java/io/wanjuan/app/model/ReadBook.kt").readText()

        assertTrue(readBook.contains("append(ReadBookConfig.textFont)"))
        assertTrue(readBook.contains("append(ReadBookConfig.systemTypeface)"))
        assertTrue(readBook.contains("append(ReadBookConfig.textWeight)"))
        assertTrue(readBook.contains("append(paint.letterSpacing)"))
        assertTrue(readBook.contains("append(titlePaint.letterSpacing)"))
    }

    @Test
    fun readTipDefaultsPutChapterTitleAndPercentInFooter() {
        val readBookConfig = repoFile("app/src/main/java/io/wanjuan/app/help/config/ReadBookConfig.kt").readText()
        val bundledConfig = repoFile("app/src/main/assets/defaultData/readConfig.json").readText()

        assertTrue(readBookConfig.contains("var tipHeaderLeft: Int = ReadTipConfig.time"))
        assertTrue(readBookConfig.contains("var tipHeaderRight: Int = ReadTipConfig.battery"))
        assertTrue(readBookConfig.contains("var tipFooterLeft: Int = ReadTipConfig.chapterTitle"))
        assertTrue(readBookConfig.contains("var tipFooterRight: Int = ReadTipConfig.totalProgress"))
        assertTrue(readBookConfig.contains("private fun normalizeDefaultTipSlots(config: Config)"))
        assertTrue(readBookConfig.contains("config.tipFooterLeft == ReadTipConfig.bookName"))
        assertTrue(readBookConfig.contains("config.tipFooterRight == ReadTipConfig.pageAndTotal"))
        assertTrue(readBookConfig.contains("config.tipFooterRight = ReadTipConfig.totalProgress"))
        assertTrue(bundledConfig.contains("\"tipHeaderLeft\": 2"))
        assertTrue(bundledConfig.contains("\"tipHeaderRight\": 3"))
        assertTrue(bundledConfig.contains("\"tipFooterLeft\": 1"))
        assertTrue(bundledConfig.contains("\"tipFooterRight\": 5"))
        assertFalse(bundledConfig.contains("\"tipFooterRight\": 6"))
    }

    @Test
    fun headerAndFooterShareTheReaderControlsAndKeepIndependentValues() {
        val editor = readerSource("ReaderLayoutEditor")
        val layout = editorLayout()
        assertTrue(editor.contains("Ui.segments(modeOptions"))
        assertTrue(editor.contains("Ui.tintSwitch(showDivider)"))
        assertTrue(editor.contains("Ui.styleSlider(slider)"))
        assertTrue(layout.hasElementById("tip_slots"))
        assertTrue(layout.hasElementById("show_divider"))
        for (area in listOf("Header", "Footer")) {
            for (position in listOf("Left", "Middle", "Right")) {
                assertTrue(editor.contains("ReadTipConfig::tip$area$position"))
            }
            assertTrue(editor.contains("ReadBookConfig::show${area}Line"))
        }
        assertTrue(editor.contains("postEvent(EventBus.UP_CONFIG, arrayListOf(2, 6))"))
    }

    @Test
    fun theLayoutEditorHasOnePreviewAndPreciseValueInputs() {
        val editor = editorLayout()
        val preview = editor.elementById("layout_margin_adjust_preview")
        assertTrue(preview.hasAncestor(editor.elementById("layout_margin_adjust_preview_host")))
        for (input in listOf("top_spacing", "bottom_spacing", "left_spacing", "right_spacing", "title_size")) {
            assertEquals("@layout/view_reader_margin_slider", editor.elementById(input).getAttribute("layout"))
        }
        val control = parseXml(repoFile("app/src/main/res/layout/view_reader_margin_slider.xml"))
        assertEquals("SeekBar", control.elementById("slider").tagName)
        assertEquals("true", control.elementById("value").androidAttr("clickable"))
        assertTrue(readerSource("ReaderLayoutEditor").contains("NumberPickerDialog("))
    }

    @Test
    fun toolbarAndLayoutEditorUseTheSameGlassRecipe() {
        for (name in listOf("ReadMenu", "MangaMenu")) {
            val source = readerSource(name)
            assertTrue(source.contains("ReaderGlassLayer("))
            assertTrue(source.contains("topGlass.configureToolbar("))
        }
        for (name in listOf("ReaderGlassStyle", "ReaderLayoutEditor")) {
            val source = readerSource(name)
            assertTrue(source.contains("ReaderGlassStyle.shell("))
            assertTrue(source.contains("ReaderGlassStyle.fallbackShell("))
        }
    }

    @Test
    fun layoutAdjustOverlayCapturesBlurredBackdropBeforeShowingPanel() {
        val layout = editorLayout()
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReaderLayoutEditor.kt").readText()
        val panel = layout.elementById("layout_margin_adjust_panel")
        val blurBackdrop = layout.elementById("layout_margin_adjust_blur_backdrop")
        val glassView = layout.elementById("layout_margin_adjust_glass_view")

        assertTrue(blurBackdrop.hasAncestor(panel))
        assertEquals("ImageView", blurBackdrop.tagName)
        assertEquals("match_parent", blurBackdrop.androidAttr("layout_height"))
        assertTrue(blurBackdrop.isBefore(glassView))
        assertTrue(readMenu.contains("captureLayoutAdjustBackdrop()"))
        assertTrue(readMenu.contains("updateLayoutAdjustBlurBackdrop()"))
        assertTrue(readMenu.contains("releaseBackdrop()"))
        assertTrue(readMenu.contains("layoutMarginAdjustBlurBackdrop.setImageBitmap"))
    }

    @Test
    fun textColorPickerWorksWithoutInflatingTheLayoutEditor() {
        val host = readerSource("ReadMenu")
        val picker = host.substringAfter("private fun pickTextColor(").substringBefore("private fun openWorkbenchAdvanced")
        assertTrue(picker.contains("ColorPickerDialog.newBuilder()"))
        assertTrue(picker.contains("setDialogId(TEXT_COLOR)"))
        assertFalse(picker.contains("layoutEditor"))
        assertTrue(host.contains("ReadMenuWorkbench.Advanced.TEXT_COLOR -> pickTextColor()"))
    }

    @Test
    fun advancedTitleDialogUsesRoomierSectionsAndActionSpacing() {
        val dialog = repoFile(
            "app/src/main/java/io/wanjuan/app/ui/book/read/config/AdvancedTitleConfigDialog.kt"
        ).readText()

        assertTrue(dialog.contains("(resources.displayMetrics.widthPixels * 0.94f).toInt()"))
        assertTrue(dialog.contains("(resources.displayMetrics.heightPixels * 0.84f).toInt()"))
        assertTrue(dialog.contains("setPadding(20.dpToPx(), 16.dpToPx(), 20.dpToPx(), 10.dpToPx())"))
        assertTrue(dialog.contains("fun sectionGap(heightDp: Int = 8)"))
        assertTrue(dialog.contains("val actionRow = LinearLayout(context).apply"))
        assertTrue(dialog.contains("setMargins(0, 0, 8.dpToPx(), 0)"))
        assertTrue(dialog.contains("setMargins(8.dpToPx(), 0, 0, 0)"))
    }

    @Test
    fun fontAndLayoutPanelsDoNotExposeTertiaryLayoutTabs() {
        val layoutXml = repoFile("app/src/main/res/layout/view_read_menu.xml").readText()
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()

        assertFalse(layoutXml.contains("ll_layout_tabs"))
        assertFalse(layoutXml.contains("layout_tab_font"))
        assertFalse(layoutXml.contains("layout_tab_spacing"))
        assertFalse(layoutXml.contains("layout_tab_style"))
        assertFalse(readMenu.contains("layoutTabFont.setOnClickListener"))
        assertFalse(readMenu.contains("layoutTabSpacing.setOnClickListener"))
        assertFalse(readMenu.contains("layoutTabStyle.setOnClickListener"))
        assertFalse(readMenu.contains("LayoutTab"))
        assertFalse(readMenu.contains("BottomTab.Font"))
    }

    @Test
    fun legacyReadStyleSheetIsNotReachableFromReaderMenu() {
        val readMenu = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadMenu.kt").readText()
        val readActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/ReadBookActivity.kt").readText()

        assertFalse(readMenu.contains("showReadStyle"))
        assertFalse(readMenu.contains("openReadStylePanel"))
        assertFalse(readActivity.contains("ReadStyleDialog"))
        assertFalse(repoFile("app/src/main/res/layout/dialog_read_book_style.xml").exists())
    }

    @Test
    fun mangaMinimapPanelConstrainsTrackHeightBeforeChapterButtons() {
        val mangaActivity = repoFile("app/src/main/java/io/wanjuan/app/ui/book/manga/ReadMangaActivity.kt").readText()
        val constrainBody = mangaActivity
            .substringAfter("private fun constrainMangaProgressMinimapPanel(): Boolean")
            .substringBefore("private fun centeredMinimapPanelTopMargin")

        assertTrue(
            "Manga minimap host height must be constrained so previous/current/next buttons stay inside the panel budget",
            constrainBody.contains("binding.mangaProgressMinimapHost.updateLayoutParams<ViewGroup.LayoutParams>")
        )
        assertTrue(
            "Manga minimap view height must match the calculated panel budget",
            constrainBody.contains("binding.mangaProgressMinimap.updateLayoutParams<ViewGroup.LayoutParams>")
        )
        assertTrue(
            "Manga minimap height synchronization should use the calculated minimapHeight",
            constrainBody.contains("height = minimapHeight")
        )
    }

    private fun readerSource(name: String): String =
        repoFile("app/src/main/java/io/wanjuan/app/ui/book/read/$name.kt").readText()

    private fun editorLayout(): Element =
        parseXml(repoFile("app/src/main/res/layout/view_reader_layout_editor.xml"))

    private fun readMenuLayout(): Element {
        val file = findRepoFile("app/src/main/res/layout/view_read_menu.xml")
            ?: findRepoFile("src/main/res/layout/view_read_menu.xml")
            ?: error("view_read_menu.xml not found")

        return parseXml(file)
    }

    private fun readActivityLayout(): Element {
        val file = findRepoFile("app/src/main/res/layout/activity_book_read.xml")
            ?: findRepoFile("src/main/res/layout/activity_book_read.xml")
            ?: error("activity_book_read.xml not found")

        return parseXml(file)
    }

    private fun mangaActivityLayout(): Element {
        val file = findRepoFile("app/src/main/res/layout/activity_manga.xml")
            ?: findRepoFile("src/main/res/layout/activity_manga.xml")
            ?: error("activity_manga.xml not found")

        return parseXml(file)
    }

    private fun parseXml(file: File): Element {
        return DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(file).documentElement
    }

    private fun findRepoFile(relativePath: String): File? {
        return generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, relativePath) }
            .firstOrNull { it.isFile }
    }

    private fun repoFile(relativePath: String): File {
        return generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, relativePath) }
            .firstOrNull { it.exists() }
            ?: File(relativePath)
    }

    private fun Element.hasElementById(id: String) =
        runCatching { elementById(id) }.isSuccess

    private fun Element.elementById(id: String): Element {
        if (androidAttr("id") == "@+id/$id" || androidAttr("id") == "@id/$id") {
            return this
        }
        val children = childNodes
        for (index in 0 until children.length) {
            val child = children.item(index)
            if (child is Element) {
                runCatching { return child.elementById(id) }
            }
        }
        error("Element with id $id not found")
    }

    private fun Element.elementByTag(tag: String): Element {
        if (androidAttr("tag") == tag) {
            return this
        }
        val children = childNodes
        for (index in 0 until children.length) {
            val child = children.item(index)
            if (child is Element) {
                runCatching { return child.elementByTag(tag) }
            }
        }
        error("Element with tag $tag not found")
    }

    private fun Element.childElements(name: String): List<Element> {
        val children = childNodes
        return buildList {
            for (index in 0 until children.length) {
                val child = children.item(index)
                if (child is Element && child.tagName == name) {
                    add(child)
                }
            }
        }
    }

    private fun Element.elementsByAndroidText(text: String): List<Element> {
        val children = childNodes
        return buildList {
            if (androidAttr("text") == text) {
                add(this@elementsByAndroidText)
            }
            for (index in 0 until children.length) {
                val child = children.item(index)
                if (child is Element) {
                    addAll(child.elementsByAndroidText(text))
                }
            }
        }
    }

    private fun Element.elementsByName(name: String): List<Element> {
        val children = childNodes
        return buildList {
            if (tagName == name) {
                add(this@elementsByName)
            }
            for (index in 0 until children.length) {
                val child = children.item(index)
                if (child is Element) {
                    addAll(child.elementsByName(name))
                }
            }
        }
    }

    private fun Element.hasAncestor(ancestor: Element): Boolean {
        return generateSequence(parentNode) { it.parentNode }
            .filterIsInstance<Element>()
            .any { it === ancestor }
    }

    private fun Element.isBefore(other: Element): Boolean {
        val parent = parentNode
        require(parent === other.parentNode) { "Elements do not share a parent" }
        val children = parent.childNodes
        for (index in 0 until children.length) {
            when (children.item(index)) {
                this -> return true
                other -> return false
            }
        }
        error("Elements not found under parent")
    }

    private fun Element.androidAttr(name: String): String =
        getAttributeNS(ANDROID_NAMESPACE, name)

    private fun Element.appAttr(name: String): String =
        getAttributeNS(APP_NAMESPACE, name)

    private fun assertDarkReaderGlassRecipe(source: String) {
        listOf(
            "0.24f + glassLevel * 0.18f",
            "0.20f + glassLevel * 0.16f",
            "0.17f + glassLevel * 0.13f",
            "0.28f + glassLevel * 0.16f",
            "0.14f + glassLevel * 0.10f",
            "0.28f + glassLevel * 0.18f",
            "3f + glassLevel * 5f",
            "Color.BLACK, 0.84f",
            "Color.BLACK, 0.44f",
            "setStroke(1.dpToPx()"
        ).forEach { expected ->
            assertTrue("Missing dark reader glass recipe value: $expected", source.contains(expected))
        }
        listOf(
            "0.34f + glassLevel * 0.12f",
            "0.16f + glassLevel * 0.09f",
            "0.28f + glassLevel * 0.10f",
            "0.11f + glassLevel * 0.07f",
            "0.20f + glassLevel * 0.08f",
            "0.07f + glassLevel * 0.05f",
            "0.36f + glassLevel * 0.10f",
            "(0.12f + glassLevel * 0.14f).coerceAtMost(0.26f)",
            "(0.06f + glassLevel * 0.10f).coerceAtMost(0.16f)",
            "0.42f + glassLevel * 0.14f",
            "0.22f + glassLevel * 0.12f",
            "0.35f + glassLevel * 0.13f",
            "0.26f + glassLevel * 0.11f",
            "0.10f + glassLevel * 0.07f",
            "0.46f + glassLevel * 0.14f",
            "(0.16f + glassLevel * 0.18f).coerceAtMost(0.34f)",
            "(0.08f + glassLevel * 0.14f).coerceAtMost(0.22f)",
            "0.52f + glassLevel * 0.18f",
            "0.44f + glassLevel * 0.16f",
            "0.20f + glassLevel * 0.12f",
            "0.34f + glassLevel * 0.14f",
            "0.58f + glassLevel * 0.16f",
            "0.26f + glassLevel * 0.18f",
            "(0.22f + glassLevel * 0.22f).coerceAtMost(0.44f)",
            "(0.12f + glassLevel * 0.18f).coerceAtMost(0.30f)"
        ).forEach { oldValue ->
            assertFalse("Old non-bookshelf glass recipe value is still present: $oldValue", source.contains(oldValue))
        }
    }

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
        const val APP_NAMESPACE = "http://schemas.android.com/apk/res-auto"
    }
}
