package io.wanjuan.app.ui.book.read

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.DictRule
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.manga.config.MangaColorFilterDialog
import io.wanjuan.app.ui.book.manga.config.MangaEpaperDialog
import io.wanjuan.app.ui.book.manga.config.MangaFooterSettingDialog
import io.wanjuan.app.ui.book.read.config.ClickActionConfigDialog
import io.wanjuan.app.ui.book.read.config.ContentSelectMenuConfigDialog
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.dict.DictDialog
import io.wanjuan.app.ui.widget.DetailSeekBar
import io.wanjuan.app.utils.defaultSharedPreferences
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestReadingSurfaces {
    private val device = InstrumentationRegistry.getInstrumentation()
    private val prefs = device.targetContext.defaultSharedPreferences
    private val keys = listOf(
        PreferKey.contentSelectActions, PreferKey.contentSelectDefaultOpen, PreferKey.contentSelectSpeakMod,
        PreferKey.expandTextMenu, PreferKey.mangaFooterConfig, PreferKey.mangaColorFilter, PreferKey.mangaEInkThreshold,
        PreferKey.clickActionTL, PreferKey.clickActionTC, PreferKey.clickActionTR,
        PreferKey.clickActionML, PreferKey.clickActionMC, PreferKey.clickActionMR,
        PreferKey.clickActionBL, PreferKey.clickActionBC, PreferKey.clickActionBR
    )
    private lateinit var original: Map<String, *>

    @Before fun setUp() {
        original = prefs.all.filterKeys { it in keys }
        prefs.edit().apply { keys.forEach { remove(it) } }.commit()
    }

    @After fun restore() {
        prefs.edit().apply {
            keys.forEach { remove(it) }
            original.forEach { (key, value) ->
                when (value) {
                    is Int -> putInt(key, value)
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }.commit()
    }

    private fun host() = ActivityScenario.launch(TxtTocRuleActivity::class.java)
    private fun View.button(res: Int): TextView = (this as ViewGroup).descendants
        .filterIsInstance<TextView>().first { it.text == context.getString(res) && it.visibility == View.VISIBLE }

    private fun shot(name: String) {
        device.waitForIdleSync()
        // The window transition runs after Espresso reports the content as idle.
        Thread.sleep(350)
        val image = device.uiAutomation.takeScreenshot()
        try {
            File(device.targetContext.externalCacheDir, "third-$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { image.recycle() }
    }

    @Test fun touchZonesKeepMenuAndTrialDoesNotCommit() {
        host().use { scenario ->
            val guide = ClickActionConfigDialog()
            scenario.onActivity {
                guide.showNow(it.supportFragmentManager, "zones")
                val zone = guide.requireView()
                zone.button(R.string.tap_menu).performClick()
                assertFalse(zone.button(R.string.next_page).isEnabled)
                zone.button(R.string.cancel).performClick()
                zone.button(R.string.tap_trial).performClick()
                zone.button(R.string.prev_page).performClick()
                assertFalse(prefs.contains(PreferKey.clickActionTL))
                zone.button(R.string.tap_trial_end).performClick()
                zone.button(R.string.prev_page).performClick()
                assertTrue(zone.button(R.string.prev_page).isSelected)
                zone.button(R.string.tap_menu).performClick()
                assertEquals(0, prefs.getInt(PreferKey.clickActionTL, -1))
                zone.button(R.string.tap_undo).performClick()
                assertEquals(2, prefs.getInt(PreferKey.clickActionTL, -1))
                zone.button(R.string.tap_left).performClick()
                assertEquals(1, prefs.getInt(PreferKey.clickActionTL, -1))
                zone.button(R.string.tap_right).performClick()
                assertEquals(2, prefs.getInt(PreferKey.clickActionTL, -1))
                zone.button(R.string.tap_custom).performClick()
                assertEquals(2, prefs.getInt(PreferKey.clickActionTC, -1))
            }
            shot("guide")
            scenario.onActivity { guide.dismissNow() }
        }
    }

    @Test fun selectionDraftKeepsDefaultReachableAndCancelPreservesExistingSettings() {
        host().use { scenario ->
            scenario.onActivity {
                val dialog = ContentSelectMenuConfigDialog()
                dialog.showNow(it.supportFragmentManager, "select")
                val root = dialog.requireView() as ViewGroup
                val quick = root.descendants.filterIsInstance<androidx.appcompat.widget.AppCompatCheckBox>().toList()
                assertEquals(6, quick.size)
                quick.forEach { item -> item.performClick() }
                assertFalse(root.findViewById<View>(R.id.tv_ok).isEnabled)
                val auto = root.descendants.filterIsInstance<android.widget.RadioButton>().toList()
                auto[1].performClick()
                assertTrue(quick[4].isChecked)
                quick[4].performClick()
                assertTrue(auto[0].isChecked)
                auto[2].performClick()
                assertTrue(quick[5].isChecked)
                root.findViewById<View>(R.id.tv_cancel).performClick()
                assertFalse(prefs.contains(PreferKey.contentSelectActions))
            }
            val dialog = ContentSelectMenuConfigDialog()
            scenario.onActivity {
                dialog.showNow(it.supportFragmentManager, "select-save")
                val auto = (dialog.requireView() as ViewGroup).descendants.filterIsInstance<android.widget.RadioButton>().toList()
                auto[1].performClick()
                auto[4].performClick()
                dialog.requireView().findViewById<View>(R.id.tv_ok).performClick()
                assertEquals("dict", prefs.getString(PreferKey.contentSelectDefaultOpen, null))
                assertEquals(1, AppConfig.contentSelectSpeakMod)
            }
        }
    }

    @Test fun popupExpandsWithoutSendingTextAndRespectsDefaultOpen() {
        host().use { scenario ->
            var called = 0
            var finished = 0
            lateinit var menu: TextActionMenu
            scenario.onActivity { activity ->
                menu = TextActionMenu(activity, object : TextActionMenu.CallBack {
                    override val selectedText = "sample"
                    override fun onMenuItemSelected(itemId: Int): Boolean {
                        called = itemId
                        return true
                    }
                    override fun onMenuActionFinally() {
                        finished++
                        menu.dismiss()
                    }
                })
                val root = activity.window.decorView
                val y = root.height / 2
                menu.show(root, root.height, 4, y, y + 14, 80, y + 30)
            }
            scenario.onActivity {
                val root = menu.contentView as ViewGroup
                root.descendants.first { it.contentDescription == it.context.getString(R.string.more_menu) }.performClick()
                assertEquals(0, called)
                assertEquals(0, finished)
                assertTrue(root.button(R.string.share).isEnabled)
                assertTrue(root.button(R.string.browser).isEnabled)
                assertTrue(menu.width <= it.resources.displayMetrics.widthPixels)
                root.button(R.string.search_content).performClick()
                assertEquals(R.id.menu_search_content, called)
                assertEquals(1, finished)
                prefs.edit().putBoolean(PreferKey.expandTextMenu, true).apply()
                val anchor = it.window.decorView
                menu.show(anchor, anchor.height, 1, 100, 160, 25, 190)
                assertTrue(menu.contentView.button(R.string.sel_less).isEnabled)
                menu.dismiss()
                prefs.edit().putString(PreferKey.contentSelectDefaultOpen, "dict").apply()
                menu.show(anchor, anchor.height, 1, 100, 160, 25, 190)
                assertEquals(R.id.menu_dict, called)
                assertEquals(2, finished)
                assertFalse(menu.isShowing)
            }
        }
    }

    @Test fun comicPreviewUsesPositiveSwitchesAndCancelRollsBack() {
        host().use { scenario ->
            val dialog = MangaFooterSettingDialog()
            scenario.onActivity { dialog.showNow(it.supportFragmentManager, "footer") }
            scenario.onActivity {
                val root = dialog.requireView()
                val preview = root.findViewById<TextView>(R.id.preview)
                val toggle = root.findViewById<CompoundButton>(R.id.cb_page_number)
                assertTrue(toggle.isChecked)
                assertTrue(preview.text.contains("6/12"))
                toggle.performClick()
                assertFalse(preview.text.contains("6/12"))
                assertEquals(View.GONE, root.findViewById<View>(R.id.cb_page_number_label).visibility)
                toggle.performClick()
                root.findViewById<View>(R.id.rb_center).performClick()
                root.findViewById<View>(R.id.cb_progress_ratio_label).performClick()
            }
            shot("footer")
            scenario.onActivity { dialog.requireView().findViewById<View>(R.id.tv_cancel).performClick() }
            val filter = MangaColorFilterDialog()
            scenario.onActivity { activity ->
                assertFalse(prefs.contains(PreferKey.mangaFooterConfig))
                val brightness = activity.window.attributes.screenBrightness
                filter.showNow(activity.supportFragmentManager, "filter")
                val control = filter.requireView().findViewById<DetailSeekBar>(R.id.dsb_r)
                control.findViewById<View>(R.id.iv_seek_plus).performClick()
                assertEquals(1, control.progress)
                assertEquals(brightness, activity.window.attributes.screenBrightness, 0.001f)
            }
            shot("filter")
            scenario.onActivity { filter.requireView().findViewById<View>(R.id.tv_cancel).performClick() }
            val paper = MangaEpaperDialog(true)
            scenario.onActivity {
                assertFalse(prefs.contains(PreferKey.mangaColorFilter))
                paper.showNow(it.supportFragmentManager, "paper")
                val bar = paper.requireView().findViewById<DetailSeekBar>(R.id.dsb_epaper)
                bar.findViewById<View>(R.id.iv_seek_reduce).performClick()
                assertEquals(149, bar.progress)
                paper.requireView().findViewById<View>(R.id.tv_reset).performClick()
                assertEquals(150, bar.progress)
            }
            shot("ink")
            scenario.onActivity { paper.requireView().findViewById<View>(R.id.tv_cancel).performClick() }
            assertFalse(prefs.contains(PreferKey.mangaEInkThreshold))
        }
    }

    @Test fun dictionarySwitchDoesNotRenderALateResult() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        ServerSocket(0).use { server ->
            val first = DictRule("测试字典 A", "http://127.0.0.1:${server.localPort}/slow", sortNumber = Int.MIN_VALUE)
            val second = DictRule("测试字典 B", "http://127.0.0.1:${server.localPort}/fast", sortNumber = Int.MIN_VALUE + 1)
            val dao = appDb.dictRuleDao
            assertNull(dao.getByName(first.name))
            assertNull(dao.getByName(second.name))
            assertTrue(dao.enabled.none { it.sortNumber <= second.sortNumber })
            val worker = thread(isDaemon = true) {
                repeat(2) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: return@thread
                    thread(isDaemon = true) {
                        runCatching {
                            socket.use {
                                val reader = it.getInputStream().bufferedReader()
                                val slow = reader.readLine().contains("/slow")
                                while (!reader.readLine().isNullOrBlank()) Unit
                                if (slow) {
                                    firstStarted.countDown()
                                    releaseFirst.await(6, TimeUnit.SECONDS)
                                }
                                val text = if (slow) "late" else "<md>**灯塔**\n\n为船只指引航向的建筑。</md>"
                                val bytes = text.toByteArray()
                                val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                it.getOutputStream().apply { write(headers.toByteArray()); write(bytes); flush() }
                            }
                        }
                    }
                }
            }
            try {
                dao.insert(first, second)
                host().use { scenario ->
                    val dialog = DictDialog("灯塔")
                    scenario.onActivity { dialog.showNow(it.supportFragmentManager, "dict") }
                    assertTrue(firstStarted.await(8, TimeUnit.SECONDS))
                    scenario.onActivity {
                        val tabs = dialog.requireView().findViewById<com.google.android.material.tabs.TabLayout>(R.id.tab_layout)
                        tabs.getTabAt(1)!!.select()
                    }
                    val delivered = CountDownLatch(1)
                    repeat(100) {
                        if (delivered.count != 0L) {
                            scenario.onActivity {
                                if (dialog.requireView().findViewById<TextView>(R.id.tv_dict).text.contains("航向")) delivered.countDown()
                            }
                            Thread.sleep(35)
                        }
                    }
                    releaseFirst.countDown()
                    assertEquals(0L, delivered.count)
                    worker.join(500)
                    shot("dict")
                    scenario.onActivity {
                        val result = dialog.requireView().findViewById<TextView>(R.id.tv_dict)
                        assertTrue(result.text.contains("航向"))
                        assertFalse(result.text.contains("late"))
                        dialog.dismissNow()
                    }
                }
            } finally {
                releaseFirst.countDown()
                dao.delete(first, second)
            }
        }
    }
}
