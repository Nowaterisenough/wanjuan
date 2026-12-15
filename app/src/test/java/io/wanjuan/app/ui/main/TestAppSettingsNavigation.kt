package io.wanjuan.app.ui.main

import io.wanjuan.app.ui.config.AppSettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TestAppSettingsNavigation {
    private fun options(name: String): List<Element> {
        val path = "src/main/res/xml/pref_$name.xml"
        val file = File(path).takeIf { it.isFile } ?: File("app/$path")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("*")
        return (0 until nodes.length).map { nodes.item(it) as Element }.filter {
            it.hasAttribute("android:key") && !it.tagName.endsWith("Category")
        }
    }

    @Test
    fun shortcutsAndSearchDestinationsHaveUniqueEntries() {
        val options = options("main")
        val keys = options.map { it.getAttribute("android:key") }
        assertEquals(keys.distinct(), keys)
        val shortcuts = options.filter { it.getAttribute("app:layout") == "@layout/item_settings_shortcut" }
        assertEquals(listOf("bookSourceManage", "rssSourceManage", "bookmark", "readRecord"),
            shortcuts.map { it.getAttribute("android:key") })
        val pages = AppSettingsPage.entries
        assertEquals(pages.size, pages.distinctBy { it.configTag }.size)
        assertEquals(14, keys.size)
        assertEquals(pages.filter { it.parentKey == null }.map { it.key }.toSet(), keys.drop(4).toSet())
        for (page in pages.filter { it.parentKey != null }) assertTrue(page.parentKey in keys)
    }

    @Test
    fun splitSectionsRetainExistingPreferencesAndDefaults() {
        val sections = mapOf(
            "discovery_subscription" to "showDiscovery showRss mergeDiscoveryRss",
            "library" to "defaultHomePage defaultToRead showAddToShelfAlert auto_refresh onlyUpdateRead preDownloadNum defaultBookTreeUri",
            "read" to "volumeKeyPage volumeKeyPageOnPlay keyPageOnLongPress customPageKey mouseWheelPage disableReturnKey pageTouchSlop pageTouchClick noAnimScrollPage selectText expandTextMenu contentSelectMenuConfig clickImgWay progressBarBehavior showBrightnessView showReadTitleAddition readBarStyleFollowPage readMenuAlpha replaceEnableDefault autoChangeSource",
            "media" to "mediaButtonOnExit readAloudByMediaButton ignoreAudioFocus showMangaUi imageRetainNum videoSetting appTtsEngine sysTtsConfig ttsTimer readAloudByPage streamReadAloudAudio readAloudWakeLock mediaButtonPerNext pauseReadAloudWhilePhoneCalls",
            "network" to "userAgent customHosts Cronet threadCount webService webPort webServiceWakeLock copyWebAddress openWebAddress",
            "source_tools" to "checkSource sourceEditMaxLine uploadRule",
            "rules" to "txtTocRuleManage replaceManage dictRuleManage",
            "storage" to "cacheManage fileManage autoClearExpired cleanTemp cleanCache clearWebViewData shrinkDatabase",
            "theme" to "themeMode theme_manage navigation_bar_manage launcherIcon mainTransparentStatusBar coverConfig discoverySubscriptionSettings",
            "other" to "language localPassword process_text antiAlias highBrush bitmapCacheSize recordLog recordHeapDump about exit"
        )
        for ((name, expected) in sections) {
            val keys = options("config_$name").map { it.getAttribute("android:key") }
            assertEquals(name, expected.split(" ").sorted(), keys.sorted())
        }
        val all = sections.keys.flatMap { options("config_$it") } + options("main")
        val defaults = all.associate { it.getAttribute("android:key") to it.getAttribute("android:defaultValue") }
        assertEquals(all.size, defaults.size)
        assertEquals("true", defaults["showDiscovery"])
        assertEquals("false", defaults["showRss"])
        assertEquals("auto", defaults["language"])
        assertEquals("bookshelf", defaults["defaultHomePage"])
        assertEquals("false", defaults["webService"])
        assertEquals("0", defaults["themeMode"])
        assertEquals("true", defaults["replaceEnableDefault"])
    }

    @Test
    fun readingPreferencesHaveOnlyOneEditor() {
        fun keys(file: String) = options(file).map { it.getAttribute("android:key") }.toSet()
        val common = keys("config_read")
        val display = keys("reader_display")
        val direct = setOf("screenOrientation", "keep_light", "hideStatusBar", "textFullJustify", "clickRegionalConfig")
        assertEquals(setOf("doubleHorizontalPage", "useZhLayout", "textBottomJustify", "adaptSpecialStyle",
            "hideNavigationBar", "readBodyToLh", "paddingDisplayCutouts", "optimizeRender"), display)
        assertTrue((common intersect (direct + display)).isEmpty())
        assertTrue((common intersect keys("config_library")).isEmpty())
        assertEquals(32, ((common - "replaceEnableDefault") + display + direct).size)
    }
}
