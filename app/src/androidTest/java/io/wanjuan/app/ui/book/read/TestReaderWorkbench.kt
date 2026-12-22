package io.wanjuan.app.ui.book.read

import android.widget.EditText
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import io.wanjuan.app.model.ReadBook
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager.widget.ViewPager
import io.wanjuan.app.ui.widget.recycler.scroller.FastScrollRecyclerView
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

@RunWith(AndroidJUnit4::class)
class TestReaderWorkbench {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun repaginationKeepsSearchFieldAndCaretMounted() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            menu.show(ReadMenuWorkbench.Page.SEARCH, false)
            val field = menu.descendants.filterIsInstance<EditText>().single()
            field.setText("chapter")
            field.setSelection(3)
            menu.refreshBookInfo()
            assertSame(field, menu.descendants.filterIsInstance<EditText>().single())
            assertEquals(3, field.selectionStart)
            assertEquals("chapter", field.text.toString())
        }
    }

    @Test
    fun progressTicksReuseControlsAndUpdateTheCurrentChapterCount() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val oldCount = ReadBook.chapterSize
            try {
                ReadBook.chapterSize = 24
                val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
                fun slider() = menu.descendants.filterIsInstance<SeekBar>().single { it.contentDescription == "阅读进度" }
                val initialSlider = slider()
                val chapter = menu.descendants.filterIsInstance<TextView>().single { it.text.endsWith("共 24 章") }
                ReadBook.chapterSize = 30
                menu.refreshBookInfo()
                repeat(20) { menu.refreshProgress() }
                assertSame(initialSlider, slider())
                assertTrue(chapter.text.endsWith("共 30 章"))
                menu.show(ReadMenuWorkbench.Page.PROGRESS, false)
                val progressSlider = slider()
                val scope = menu.descendants.filterIsInstance<TextView>().first { it.text.contains("%") }
                val before = scope.text.toString()
                scope.performClick()
                assertNotEquals(before, scope.text.toString())
                assertSame(progressSlider, slider())
            } finally {
                ReadBook.chapterSize = oldCount
            }
        }
    }

    @Test
    fun chapterAndBookmarkListsProvideFastScrollAndLeaveTheToolbarMounted() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val dock = menu.getChildAt(menu.childCount - 1)
            menu.show(ReadMenuWorkbench.Page.TOC, false)
            for (tab in listOf("书签", "目录")) {
                menu.descendants.filterIsInstance<TextView>().first { it.text == tab }.performClick()
                val list = menu.descendants.filterIsInstance<FastScrollRecyclerView>().single()
                assertNotEquals(View.NO_ID, list.id)
                assertNotNull(list.adapter)
                assertSame(dock, menu.getChildAt(menu.childCount - 1))
            }
            for (description in listOf("展开目录", "还原目录高度")) {
                menu.descendants.first { it.contentDescription == description }.performClick()
                assertSame(dock, menu.getChildAt(menu.childCount - 1))
                assertEquals(ReadMenuWorkbench.Page.TOC, menu.page)
            }
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.MAIN, menu.page)
        }
    }

    @Test
    fun settingsRoutesOpenTheCorrectPanelWithoutLosingTheDock() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val dock = menu.getChildAt(menu.childCount - 1)
            menu.beginSession()
            for ((tab, key) in listOf("readerFont", "readerSpacing", "readerBackground").withIndex()) {
                menu.openSetting(key)
                assertEquals(tab, menu.descendants.filterIsInstance<ViewPager>().single().currentItem)
                assertSame(dock, menu.getChildAt(menu.childCount - 1))
            }
            menu.openSetting("readerAnimation")
            assertEquals(ReadMenuWorkbench.Page.TURN, menu.page)
            assertFalse(menu.editBookTurn)
            menu.show(ReadMenuWorkbench.Page.SETTINGS, false)
            menu.openTurning(bookOnly = true)
            assertTrue(menu.editBookTurn)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.SETTINGS, menu.page)
            assertSame(dock, menu.getChildAt(menu.childCount - 1))
        }
    }

    @Test
    fun fontImportColorAndVoiceActionsDispatchFromTheActivePanel() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val calls = mutableListOf<ReadMenuWorkbench.Advanced>()
            val menu = ReadMenuWorkbench(context, callback, { fail("Keep the menu open") }, { calls.add(it) }, {})
            fun click(label: String) {
                val field = menu.descendants.filterIsInstance<TextView>().single { it.text == label }
                val target = if (field.isClickable) field else field.parent as View
                assertTrue(label, target.performClick())
            }
            menu.openSetting("readerFont")
            click("导入字体")
            menu.show(ReadMenuWorkbench.Page.FONTS, false)
            click("＋ 导入")
            menu.show(ReadMenuWorkbench.Page.BACKGROUND_DETAILS, false)
            click("自选图片")
            click("纸张颜色")
            click("文字颜色")
            click("高级样式")
            menu.show(ReadMenuWorkbench.Page.ALOUD, false)
            click("朗读声音")
            menu.descendants.first { it.contentDescription == "更多" }.performClick()
            assertEquals(ReadMenuWorkbench.Page.ALOUD_DETAILS, menu.page)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.ALOUD, menu.page)
            assertEquals(listOf(ReadMenuWorkbench.Advanced.FONT_IMPORT, ReadMenuWorkbench.Advanced.FONT_IMPORT,
                ReadMenuWorkbench.Advanced.IMAGE_IMPORT, ReadMenuWorkbench.Advanced.PAPER_COLOR,
                ReadMenuWorkbench.Advanced.TEXT_COLOR, ReadMenuWorkbench.Advanced.BACKGROUND,
                ReadMenuWorkbench.Advanced.VOICE), calls)
        }
    }

    @Test
    fun themeLibraryOpensTheSaveFormWithoutChangingTheActiveAppearance() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val original = ReadBookConfig.captureAppearance()
            menu.show(ReadMenuWorkbench.Page.THEME, false)
            fun enter(title: String) {
                val label = menu.descendants.filterIsInstance<TextView>().first { it.text == title }
                (label.parent as View).performClick()
            }
            enter(context.getString(R.string.read_menu_theme_mine))
            assertEquals(ReadMenuWorkbench.Page.THEME_LIBRARY, menu.page)
            enter("保存当前主题")
            assertEquals(ReadMenuWorkbench.Page.SAVE, menu.page)
            assertEquals(3, menu.descendants.filterIsInstance<androidx.appcompat.widget.SwitchCompat>().count())
            assertTrue(menu.descendants.filterIsInstance<android.widget.EditText>().single().text.isNotBlank())
            assertEquals(original, ReadBookConfig.captureAppearance())
        }
    }

    @Test
    fun compactNavigationStaysMountedDuringAppearancePagingAndNestedTools() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val dock = menu.getChildAt(menu.childCount - 1) as ViewGroup
            val slots = List(dock.childCount) { (dock.getChildAt(it) as ViewGroup).getChildAt(0) }
            assertEquals(listOf("目录", "亮度", "朗读", "外观", "设置"), slots.map { it.contentDescription })
            fun descendants(v: View): List<View> = if (v is ViewGroup) {
                listOf(v) + (0 until v.childCount).flatMap { descendants(v.getChildAt(it)) }
            } else listOf(v)
            slots[3].performClick()
            val pager = descendants(menu).filterIsInstance<ViewPager>().single()
            for ((index, name) in listOf("文字", "页面", "背景").withIndex()) {
                descendants(menu).filterIsInstance<TextView>().first { it.text == name }.performClick()
                assertSame(pager, descendants(menu).filterIsInstance<ViewPager>().single())
                assertEquals(index, pager.currentItem)
                assertTrue(slots[3].isSelected)
            }
            menu.show(ReadMenuWorkbench.Page.BACKGROUND, false)
            menu.goBack()
            assertEquals(2, descendants(menu).filterIsInstance<ViewPager>().single().currentItem)
            slots[1].performClick()
            assertEquals(ReadMenuWorkbench.Page.BRIGHTNESS, menu.page)
            slots[0].performClick()
            assertEquals(ReadMenuWorkbench.Page.TOC, menu.page)
            slots[0].performClick()
            assertEquals(ReadMenuWorkbench.Page.MAIN, menu.page)
            assertSame(dock, menu.getChildAt(menu.childCount - 1))
        }
    }

    @Test
    fun settingsGroupVisibleActionsDirectlyAndKeepTheDock() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val selected = mutableListOf<Int>()
            val actions = PopupMenu(context, View(context)).apply {
                inflate(R.menu.book_read)
                menu.setGroupVisible(R.id.menu_group_on_line, false)
                menu.setGroupVisible(R.id.menu_group_epub, false)
                menu.setGroupVisible(R.id.menu_group_text, true)
                menu.findItem(R.id.menu_reverse_content).isVisible = false
                setOnMenuItemClickListener { selected.add(it.itemId) }
            }
            val callback = Proxy.newProxyInstance(
                ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)
            ) { _, method, _ -> if (method.name == "prepareReaderActions") actions.menu else null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val dock = menu.getChildAt(menu.childCount - 1) as ViewGroup
            val settings = (dock.getChildAt(4) as ViewGroup).getChildAt(0)
            settings.performClick()
            fun labels() = menu.descendants.filterIsInstance<TextView>().map { it.text.toString() }.toList()
            val local = labels()
            assertFalse("更多操作" in local)
            assertFalse("显示与内容" in local)
            assertEquals(ReadMenuWorkbench.Page.SETTINGS, menu.page)
            assertSame(dock, menu.getChildAt(menu.childCount - 1))
            assertTrue(settings.isSelected)
            fun label(id: Int) = actions.menu.findItem(id).title.toString()
            assertFalse(label(R.id.menu_download) in local)
            assertFalse(context.getString(R.string.reader_settings_source) in local)
            assertFalse(context.getString(R.string.reader_settings_sync) in local)
            fun checkGroup(title: Int, vararg rows: String) {
                val start = local.indexOf(context.getString(title))
                assertTrue(start >= 0)
                rows.forEach { assertTrue(it, local.indexOf(it) > start) }
            }
            checkGroup(R.string.reader_settings_book, label(R.id.menu_toc_regex), label(R.id.menu_set_charset))
            checkGroup(R.string.reader_settings_screen, context.getString(R.string.screen_direction),
                context.getString(R.string.pt_hide_status_bar), context.getString(R.string.settings_area),
                context.getString(R.string.settings_reader_display))
            checkGroup(R.string.reader_settings_content, label(R.id.menu_enable_replace))
            checkGroup(R.string.reader_settings_support, context.getString(R.string.settings_reader), label(R.id.menu_help))
            assertFalse("长按选中文字" in local)
            assertFalse("高级设置" in local)
            menu.descendants.first { it.contentDescription == label(R.id.menu_edit_content) }.performClick()
            menu.descendants.first { it.contentDescription == label(R.id.menu_enable_replace) }.performClick()
            assertEquals(listOf(R.id.menu_edit_content, R.id.menu_enable_replace), selected)
            actions.menu.apply {
                setGroupVisible(R.id.menu_group_text, false)
                setGroupVisible(R.id.menu_group_local, false)
                setGroupVisible(R.id.menu_group_on_line, true)
                findItem(R.id.menu_get_progress).isVisible = true
                findItem(R.id.menu_cover_progress).isVisible = true
            }
            menu.refresh()
            val online = labels()
            assertFalse(label(R.id.menu_toc_regex) in online)
            assertFalse(label(R.id.menu_set_charset) in online)
            assertTrue(context.getString(R.string.reader_settings_source) in online)
            assertTrue(context.getString(R.string.reader_settings_sync) in online)
            for (i in 0 until actions.menu.size()) {
                val item = actions.menu.getItem(i)
                if (!item.isVisible || item.itemId in listOf(R.id.menu_read_ai, R.id.menu_read_search)) continue
                assertEquals(item.title.toString(), 1, online.count { it == item.title.toString() })
            }
            val restore = menu.descendants.filterIsInstance<TextView>().single { it.text == context.getString(R.string.settings_reader_scope) }
            (restore.parent as View).performClick()
            assertEquals(ReadMenuWorkbench.Page.SCOPE, menu.page)
            assertTrue(settings.isSelected)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.SETTINGS, menu.page)
            assertTrue(settings.isSelected)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.MAIN, menu.page)
        }
    }

    @Test
    fun displayControlsStayInTheDockAndAppPreferencesUseTheSharedDestination() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val expandedStates = mutableListOf<Boolean>()
            var preferencesOpened = false
            val callback = Proxy.newProxyInstance(ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)) { _, method, args ->
                if (method.name == "onReadMenuExpandedPanelVisibilityChanged") expandedStates.add(args!![0] as Boolean)
                if (method.name == "openReadingPreferences") preferencesOpened = true
                null
            } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, { fail("Advanced settings must stay in the dock") }, {})
            menu.show(ReadMenuWorkbench.Page.SETTINGS, false)
            fun findLabel(view: View, label: String): TextView? {
                if (view is TextView && view.text.toString() == label) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) {
                    findLabel(view.getChildAt(i), label)?.let { return it }
                }
                return null
            }
            val navigation = menu.getChildAt(menu.childCount - 1) as ViewGroup
            val preferences = requireNotNull(findLabel(menu, context.getString(R.string.settings_reader)))
            (preferences.parent as View).performClick()
            assertTrue(preferencesOpened)
            assertEquals(ReadMenuWorkbench.Page.SETTINGS, menu.page)
            val label = requireNotNull(findLabel(menu, context.getString(R.string.settings_reader_display)))
            (label.parent as View).performClick()
            assertEquals(ReadMenuWorkbench.Page.ADVANCED_SETTINGS, menu.page)
            assertEquals(View.VISIBLE, menu.findViewById<View>(R.id.reader_advanced_settings_host).visibility)
            assertSame(navigation, menu.getChildAt(menu.childCount - 1))
            assertTrue((navigation.getChildAt(4) as ViewGroup).getChildAt(0).isSelected)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.SETTINGS, menu.page)
            assertEquals(View.GONE, menu.findViewById<View>(R.id.reader_advanced_settings_host).visibility)
            menu.goBack()
            assertEquals(ReadMenuWorkbench.Page.MAIN, menu.page)
            assertEquals(listOf(true, true, true, false), expandedStates)
        }
    }

    @Test
    fun dockKeepsItsViewsAndTogglesPanelsWithoutChangingTypography() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, androidx.appcompat.R.style.Theme_AppCompat)
            val callback = Proxy.newProxyInstance(ReadMenu.CallBack::class.java.classLoader, arrayOf(ReadMenu.CallBack::class.java)) { _, _, _ -> null } as ReadMenu.CallBack
            val menu = ReadMenuWorkbench(context, callback, {}, {}, {})
            val originalFont = ReadBookConfig.textFont
            val originalSize = ReadBookConfig.textSize
            val originalWeight = ReadBookConfig.textWeight
            val dock = menu.getChildAt(menu.childCount - 1) as ViewGroup
            val appearance = (dock.getChildAt(3) as ViewGroup).getChildAt(0) as LinearLayout
            appearance.performClick()
            assertEquals(ReadMenuWorkbench.Page.LAYOUT, menu.page)
            assertTrue(appearance.isSelected)
            assertSame(dock, menu.getChildAt(menu.childCount - 1))
            assertNotNull(appearance.background)
            assertEquals(2, appearance.childCount)
            assertEquals("外观", (appearance.getChildAt(1) as TextView).text.toString())
            val density = context.resources.displayMetrics.density
            menu.measure(View.MeasureSpec.makeMeasureSpec((390 * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((800 * density).toInt(), View.MeasureSpec.AT_MOST))
            assertTrue("Expanded dock must remain compact", menu.measuredHeight <= 400 * density)
            menu.show(ReadMenuWorkbench.Page.TURN, false)
            assertSame(dock, menu.getChildAt(menu.childCount - 1))
            appearance.performClick()
            assertEquals(ReadMenuWorkbench.Page.MAIN, menu.page)
            appearance.performClick()
            assertEquals(ReadMenuWorkbench.Page.TURN, menu.page)
            assertEquals(originalFont, ReadBookConfig.textFont)
            assertEquals(originalSize, ReadBookConfig.textSize)
            assertEquals(originalWeight, ReadBookConfig.textWeight)
        }
    }
}
