package io.wanjuan.app.ui.book.read

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.text.TextPaint
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.model.localBook.EpubDomBuilder
import io.wanjuan.app.model.localBook.EpubLayoutEngine
import io.wanjuan.app.model.localBook.EpubTextRun
import io.wanjuan.app.model.localBook.LocalBook
import io.wanjuan.app.model.localBook.extractCssColor
import io.wanjuan.app.model.localBook.toEpubCssColor
import io.wanjuan.app.ui.book.read.config.AdvancedTitleConfigDialog
import io.wanjuan.app.ui.book.read.page.ContentTextView
import io.wanjuan.app.ui.book.read.page.entities.TextPage
import java.io.File
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestReaderParagraphIndent {
    @Test
    fun changingIndentationReflowsTheOpenChapterWithoutReopeningTheBook() {
        withOpenBook { scenario ->
            onView(withText("版式")).perform(click())
            for (spaces in listOf(4, 0, 2)) {
                onView(withText("首行缩进")).perform(click())
                onView(isAssignableFrom(EditText::class.java)).perform(replaceText("$spaces"))
                onView(withText("确定")).perform(click())
                awaitContent {
                    val paragraphs = ReadBook.curTextChapter!!.getContent().lines().filter { line ->
                        line.contains("第一段正文") || line.contains("第二段正文")
                    }
                    paragraphs.size >= 2 && paragraphs.all { line ->
                        line.takeWhile { it == '　' }.length == spaces
                    }
                }
            }
        }
    }

    @Test
    fun layoutEditorIsLazyAndAllFourModesEditTheActiveBook() = withOpenBook { scenario ->
        scenario.onActivity { activity ->
            val menu = activity.findViewById<ReadMenu>(R.id.read_menu)
            val dock = menu.descendants.filterIsInstance<ReadMenuWorkbench>().single()
            assertNotNull(menu.findViewById<ViewStub>(R.id.reader_layout_editor_stub))
            assertNull(menu.findViewById<View>(R.id.layout_margin_adjust_panel))
            fun open(label: String): View {
                dock.show(ReadMenuWorkbench.Page.LAYOUT_DETAILS, false)
                val title = dock.descendants.filterIsInstance<TextView>().first { it.text == label }
                (title.parent as View).performClick()
                val overlay = menu.findViewById<View>(R.id.layout_margin_adjust_overlay)
                assertTrue(overlay.isVisible)
                assertTrue(menu.findViewById<View>(R.id.title_bar_shell).isVisible)
                assertTrue(dock.getChildAt(dock.childCount - 1).isVisible)
                return overlay
            }
            val modes = listOf<Pair<String, () -> Int>>(
                "正文边距" to { ReadBookConfig.paddingTop },
                "正文标题" to { ReadBookConfig.titleTopSpacing },
                "页眉" to { ReadBookConfig.headerPaddingTop },
                "页脚" to { ReadBookConfig.footerPaddingTop }
            )
            var inflated: View? = null
            for ((label, read) in modes) {
                val overlay = open(label)
                if (inflated == null) inflated = overlay else assertSame(inflated, overlay)
                val original = read()
                val delta = if (original >= 80) -1 else 1
                fun step(id: Int, direction: Int) {
                    val row = overlay.findViewById<View>(id)
                    val slider = row.findViewById<SeekBar>(R.id.slider)
                    val code = if (direction > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    assertTrue(slider.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code)))
                    assertEquals(slider.progress.toString(), row.findViewById<TextView>(R.id.value).text.toString())
                }
                step(R.id.top_spacing, delta)
                assertEquals(original + delta, read())
                assertEquals(label != "正文标题", overlay.findViewById<View>(R.id.left_spacing).isVisible)
                if (label == "页眉" || label == "页脚") {
                    val header = label == "页眉"
                    fun left() = if (header) ReadBookConfig.headerPaddingLeft else ReadBookConfig.footerPaddingLeft
                    fun right() = if (header) ReadBookConfig.headerPaddingRight else ReadBookConfig.footerPaddingRight
                    val oldLeft = left()
                    val oldRight = right()
                    step(R.id.left_spacing, 1)
                    step(R.id.right_spacing, -1)
                    val modes = overlay.findViewById<ViewGroup>(R.id.mode_options)
                    assertEquals(3, modes.childCount)
                    assertEquals(3, overlay.findViewById<ViewGroup>(R.id.tip_slots).childCount)
                    val mapping = if (header) listOf(0, 1, 2) else listOf(2, 0, 1)
                    for ((index, expected) in mapping.withIndex()) {
                        modes.getChildAt(index).performClick()
                        assertEquals(expected, if (header) ReadTipConfig.headerMode else ReadTipConfig.footerMode)
                        assertTrue(modes.getChildAt(index).isSelected)
                    }
                    val hadLine = if (header) ReadBookConfig.showHeaderLine else ReadBookConfig.showFooterLine
                    overlay.findViewById<View>(R.id.show_divider).performClick()
                    assertEquals(!hadLine, if (header) ReadBookConfig.showHeaderLine else ReadBookConfig.showFooterLine)
                    assertEquals((oldLeft + 1).coerceAtMost(100), left())
                    assertEquals((oldRight - 1).coerceAtLeast(0), right())
                    assertTrue(overlay.findViewById<View>(R.id.tip_text_color).isClickable)
                    assertTrue(overlay.findViewById<View>(R.id.tip_divider_color).isClickable)
                }
                assertTrue(menu.handleExpandedBack())
                assertFalse(overlay.isVisible)
                assertEquals(ReadMenuWorkbench.Page.LAYOUT_DETAILS, dock.page)
            }
            open("正文边距")
            dock.show(ReadMenuWorkbench.Page.SETTINGS, false)
            assertFalse(requireNotNull(inflated).isVisible)
            assertTrue(dock.getChildAt(0).isVisible)
        }
    }

    @Test
    fun advancedTitleOpensFromTheEditorAndCancelPreservesTheMode() = withOpenBook { scenario ->
        scenario.onActivity { activity ->
            val menu = activity.findViewById<ReadMenu>(R.id.read_menu)
            menu.showWorkbenchPage(ReadMenuWorkbench.Page.LAYOUT_DETAILS)
            val title = menu.descendants.filterIsInstance<TextView>().first { it.text == "正文标题" }
            (title.parent as View).performClick()
            val mode = ReadBookConfig.titleMode
            menu.findViewById<ViewGroup>(R.id.mode_options).getChildAt(2).performClick()
            val manager = activity.supportFragmentManager
            manager.executePendingTransactions()
            val dialog = manager.fragments.filterIsInstance<AdvancedTitleConfigDialog>().single()
            assertTrue(dialog.requireDialog().isShowing)
            dialog.dismissNow()
            assertEquals(mode, ReadBookConfig.titleMode)
            assertTrue(menu.findViewById<View>(R.id.layout_margin_adjust_overlay).isVisible)
        }
    }

    @Test
    fun nativeEpubSelectionHonorsLinksOffsetsAndTheSelectionSetting() = withOpenBook { scenario ->
        val html = Jsoup.parse("<p>Reading</p><p><a href='#note'>Footnote</a></p>")
        val dom = EpubDomBuilder({ _, _ -> "" }, { _, url -> url }).build(html, html.body(), "test.xhtml")
        val layout = EpubLayoutEngine(viewportWidth = 360, viewportHeight = 720, basePaint = TextPaint().apply { textSize = 24f }).layout(dom)
        val commands = layout.pages.first().commands
        val runs = commands.filterIsInstance<EpubTextRun>()
        val plain = runs.first { it.linkHref == null && it.text.isNotBlank() }
        val link = runs.first { it.linkHref != null }
        scenario.onActivity { activity ->
            val view = ContentTextView(activity, null)
            val page = TextPage(height = 720f).apply {
                epubDrawOffsetX = 29f
                epubDrawOffsetY = 35f
                epubNativeCommands.addAll(commands)
            }
            view.setContent(page)
            fun press(run: EpubTextRun): Boolean = view.longPress(
                page.epubDrawOffsetX + run.x + run.width / 2,
                page.epubDrawOffsetY + run.y + run.height / 2
            ) { fail("Native text should not go through TextLine selection") }
            view.selectAble = false
            assertFalse(press(plain))
            view.selectAble = true
            assertFalse(press(link))
            assertFalse(view.hasSelection())
            assertTrue(press(plain))
            assertTrue(view.hasNativeSelection())
            assertEquals(plain.text.trim(), view.getSelectedText())
            assertEquals(plain.text.trim(), view.createBookmark()?.bookText)
            view.cancelSelect()
            assertFalse(view.hasSelection())
            assertTrue(press(plain))
            view.setContent(TextPage())
            assertFalse(view.hasNativeSelection())
        }
    }

    @Test
    fun epubCssColorsKeepTheSameAlphaAndFallbacks() {
        assertEquals(0xffaabbcc.toInt(), " '#abc' ".toEpubCssColor())
        assertEquals(0x88aabbcc.toInt(), "#8abc".toEpubCssColor())
        assertEquals(0xff00ffff.toInt(), "1px solid Aqua".extractCssColor()?.toEpubCssColor())
        assertEquals(0x7fff0080, "rgba(255, 0, 128, 0.5)".toEpubCssColor())
        assertEquals(0xff007f00.toInt(), "rgb(0% 50% 0%)".toEpubCssColor())
        assertEquals(0, "transparent".toEpubCssColor())
        assertNull("#xyz".toEpubCssColor())
        assertNull("rgba(1,2)".toEpubCssColor())
    }

    @Test
    fun minimapMovesVisibleTextBeforeFingerUpAndCommitsOnlyOnRelease() = withOpenBook(80) { scenario ->
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val sample = Rect()
        scenario.onActivity { activity ->
            activity.findViewById<ReadMenu>(R.id.read_menu).showWorkbenchPage(ReadMenuWorkbench.Page.MAIN)
            val root = activity.window.decorView
            val width = root.width
            val height = root.height
            // Exclude the toolbar, chapter thumbnail, progress label and navigation.
            sample.set(width / 8, height / 4, width * 3 / 4, height / 2)
        }
        onView(withId(R.id.chapter_progress_minimap)).check(matches(isDisplayed()))
        val downTime = SystemClock.uptimeMillis()
        fun touch(action: Int, fraction: Float) {
            scenario.onActivity { activity ->
                val bar = activity.findViewById<ChapterProgressMinimapView>(R.id.chapter_progress_minimap)
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                    bar.width / 2f, bar.height * fraction, 0)
                try {
                    assertTrue(bar.dispatchTouchEvent(event))
                } finally {
                    event.recycle()
                }
            }
        }
        fun visibleText(): Bitmap {
            instrumentation.waitForIdleSync()
            SystemClock.sleep(100)
            val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            return try {
                Bitmap.createBitmap(screen, sample.left, sample.top, sample.width(), sample.height())
            } finally {
                screen.recycle()
            }
        }
        val originalPosition = ReadBook.durChapterPos
        val original = visibleText()
        touch(MotionEvent.ACTION_DOWN, .03f)
        touch(MotionEvent.ACTION_MOVE, .32f)
        val halfway = visibleText()
        touch(MotionEvent.ACTION_MOVE, .65f)
        val later = visibleText()
        try {
            assertFalse("The first move must repaint the text", original.sameAs(halfway))
            assertFalse("The next move must continue repainting the text", halfway.sameAs(later))
            assertEquals(originalPosition, ReadBook.durChapterPos)
        } finally {
            touch(MotionEvent.ACTION_UP, .65f)
            original.recycle()
            halfway.recycle()
            later.recycle()
        }
        awaitContent { ReadBook.durChapterPos > originalPosition }
    }

    @Test fun resetAffectsOnlyTheChosenAppearanceTab() = withOpenBook { scenario ->
        scenario.onActivity {
            val preset = ReadMenuThemePreset.defaultPresets().first()
            val defaults = ReadMenuThemeSuite.fromPreset("Default", preset)
            ReadBookConfig.textSize = 25
            ReadBookConfig.paddingLeft = 32
            ReadBookConfig.paragraphSpacing = 17
            defaults.applySection(AppearanceReset.TEXT)
            assertEquals(preset.textSize, ReadBookConfig.textSize)
            assertEquals(32, ReadBookConfig.paddingLeft)
            assertEquals(17, ReadBookConfig.paragraphSpacing)
            ReadBookConfig.textSize = 25
            defaults.applySection(AppearanceReset.LAYOUT)
            assertEquals(25, ReadBookConfig.textSize)
            assertEquals(preset.paddingLeft, ReadBookConfig.paddingLeft)
            assertEquals(preset.paragraphSpacing, ReadBookConfig.paragraphSpacing)
            ReadBookConfig.paddingLeft = 32
            defaults.applySection(AppearanceReset.PAPER)
            assertEquals(32, ReadBookConfig.paddingLeft)
            assertEquals(25, ReadBookConfig.textSize)
            ReadBook.book!!.setPageAnim(1)
            defaults.applySection(AppearanceReset.TURN)
            assertEquals(1, ReadBook.book!!.readConfig?.pageAnim)
        }
    }

    @Test fun editingSavesOnlyToTheOpenChapterAndRestoresLocalText() = withOpenBook { scenario ->
        val book = ReadBook.book!!
        val chapter = ReadBook.curTextChapter!!.chapter
        val raw = BookHelp.getContent(book, chapter)
        val editor = ContentEditDialog()
        scenario.onActivity { editor.showNow(it.supportFragmentManager, "edit") }
        awaitContent { editor.view?.findViewById<EditText>(R.id.content_view)?.isEnabled == true }
        scenario.onActivity {
            val input = editor.requireView().findViewById<EditText>(R.id.content_view)
            val toolbar = editor.requireView().findViewById<Toolbar>(R.id.tool_bar)
            assertFalse(toolbar.menu.findItem(R.id.menu_discard_body).isVisible)
            input.setText("")
            assertFalse(toolbar.menu.findItem(R.id.menu_save).isEnabled)
            input.setText("edited fixture text")
            assertTrue(toolbar.menu.findItem(R.id.menu_discard_body).isVisible)
            toolbar.menu.performIdentifierAction(R.id.menu_save, 0)
        }
        awaitContent { !editor.isAdded }
        assertEquals("edited fixture text", BookHelp.getContent(book, chapter))
        val model = ContentEditDialog.ContentEditViewModel()
        assertTrue(kotlinx.coroutines.runBlocking { model.load(true) }.isNotEmpty())
        assertEquals(raw, BookHelp.getContent(book, chapter))
    }

    private fun withOpenBook(paragraphCount: Int = 20, test: (ActivityScenario<ReadBookActivity>) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val originalBook = ReadBook.book
        val file = File(context.cacheDir, "paragraph-indent-${System.nanoTime()}.txt")
        file.writeText("第一章 测试\n" + ("第一段正文，检查段首空格。\n第二段正文，检查即时重排。\n").repeat(paragraphCount))
        val book = LocalBook.importFile(Uri.fromFile(file))
        val chapters = LocalBook.getChapterList(book)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
        appDb.bookDao.update(book)
        var snapshot: ReadBookConfig.AppearanceSnapshot? = null
        val guides = listOf("readHelpVersion", "readMenuHelpVersion").associateWith {
            LocalConfig.all[it] as? Int
        }
        try {
            // Both the tap regions dialog and the menu guide can consume the first click.
            LocalConfig.edit().apply {
                guides.keys.forEach { putInt(it, 1) }
            }.apply()
            val intent = Intent(context, ReadBookActivity::class.java).putExtra("bookUrl", book.bookUrl)
            ActivityScenario.launch<ReadBookActivity>(intent).use { scenario ->
                awaitContent { ReadBook.book?.bookUrl == book.bookUrl }
                scenario.onActivity {
                    snapshot = ReadBookConfig.captureAppearance()
                    ReadBookConfig.useBookAppearance()
                    it.findViewById<ReadMenu>(R.id.read_menu).showWorkbenchPage(ReadMenuWorkbench.Page.LAYOUT)
                }
                try {
                    test(scenario)
                } finally {
                    scenario.onActivity { snapshot?.let(ReadBookConfig::restoreAppearance) }
                }
            }
        } finally {
            LocalConfig.edit().apply {
                guides.forEach { (key, version) ->
                    if (version == null) remove(key) else putInt(key, version)
                }
            }.apply()
            ReadBook.executor.submit {}.get()
            appDb.bookDao.delete(book)
            appDb.readRecentBookDao.delete(book.bookUrl)
            LocalBook.deleteBook(book, false)
            file.delete()
            ReadBook.book = originalBook
        }
    }

    private fun awaitContent(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            if (ReadBook.curTextChapter?.isCompleted == true && condition()) return
            Thread.sleep(50)
        }
        assertTrue("The reader did not finish rendering the expected chapter", false)
    }
}
