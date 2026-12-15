package io.wanjuan.app.ui.book

import io.wanjuan.app.ui.book.cache.CacheManageActivity
import android.os.SystemClock
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.Espresso.onView
import io.wanjuan.app.ui.book.changesource.confirmSourceChange
import io.wanjuan.app.data.entities.SearchBook
import io.wanjuan.app.data.entities.RssArticle
import io.wanjuan.app.ui.rss.favorites.RssFavoritesDialog
import io.wanjuan.app.ui.rss.article.ReadRecordDialog
import android.view.View
import io.wanjuan.app.R
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleDialog
import io.wanjuan.app.constant.BookType
import android.content.DialogInterface
import android.view.ViewGroup
import android.widget.CheckBox
import androidx.appcompat.app.AlertDialog
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestBookActionDialogs {
    private val local = Book(name = "Local", type = BookType.local or BookType.text)
    private val online = Book(name = "Online", origin = "remote")

    private fun AlertDialog.sourceCheckbox() =
        (window!!.decorView as ViewGroup).descendants.filterIsInstance<CheckBox>().singleOrNull()

    @Test fun originalFileConsentIsLocalOnlyAndNeverReused() {
        val results = mutableListOf<Boolean>()
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val mixed = activity.confirmShelfRemoval(listOf(local, online)) { results.add(it) }!!
                val checkbox = mixed.sourceCheckbox()!!
                assertFalse(checkbox.isChecked)
                checkbox.isChecked = true
                mixed.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            }
            scenario.onActivity { activity ->
                assertEquals(listOf(true), results)
                val next = activity.confirmShelfRemoval(listOf(local)) { results.add(it) }!!
                assertFalse(next.sourceCheckbox()!!.isChecked)
                next.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            }
            scenario.onActivity { activity ->
                assertEquals(listOf(true, false), results)
                val remote = activity.confirmShelfRemoval(listOf(online)) { results.add(it) }!!
                assertNull(remote.sourceCheckbox())
                remote.cancel()
                assertNull(activity.confirmShelfRemoval(emptyList()) { results.add(it) })
                activity.confirmBookCacheClear(listOf(local, online)) { results.add(true) }!!.cancel()
            }
            scenario.onActivity { assertEquals(listOf(true, false), results) }
        }
    }

    @Test fun chapterRulePickerHasSeparateManagementAndCancelActions() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val dialog = TxtTocRuleDialog()
                dialog.showNow(activity.supportFragmentManager, "book-rule-picker")
                val root = dialog.requireView()
                assertTrue(root.findViewById<View>(R.id.tv_manage_rules).hasOnClickListeners())
                assertTrue(root.findViewById<View>(R.id.tv_ok).hasOnClickListeners())
                root.findViewById<View>(R.id.tv_cancel).performClick()
            }
        }
    }

    @Test fun historyScopeSurvivesActivityRecreationAndMissingSourceCannotClear() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                ReadRecordDialog("fixture-source", "Demo").showNow(activity.supportFragmentManager, "history")
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val manager = activity.supportFragmentManager
                val restored = manager.findFragmentByTag("history") as ReadRecordDialog
                assertEquals("fixture-source", restored.requireArguments().getString("origin"))
                restored.dismissNow()
                val missing = ReadRecordDialog()
                missing.showNow(manager, "no-origin")
                val toolbar = missing.requireView().findViewById<androidx.appcompat.widget.Toolbar>(R.id.tool_bar)
                assertFalse(toolbar.menu.findItem(R.id.menu_clear).isEnabled)
                assertFalse(toolbar.menu.findItem(R.id.menu_history_scope).isEnabled)
            }
        }
    }

    @Test fun newFavoriteAndExistingFavoriteHaveDifferentRemovalActions() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                for (saved in listOf(false, true)) {
                    val editor = RssFavoritesDialog(RssArticle(title = "Example"), saved)
                    editor.showNow(activity.supportFragmentManager, "favorite")
                    assertEquals(if (saved) View.VISIBLE else View.GONE,
                        editor.requireView().findViewById<View>(R.id.tv_footer_left).visibility)
                    editor.dismissNow()
                }
            }
        }
    }

    @Test fun sourceChangeOnlyDispatchesAfterExplicitConfirmation() {
        // The source count is queried asynchronously. The picker below the alert is also a dialog.
        fun clickAlertButton(id: Int) {
            val timeout = SystemClock.uptimeMillis() + 4000
            while (true) {
                try {
                    onView(withId(id)).inRoot(isDialog()).perform(click())
                    return
                } catch (error: NoMatchingViewException) {
                    if (SystemClock.uptimeMillis() >= timeout) throw error
                    SystemClock.sleep(60)
                }
            }
        }
        var calls = 0
        val source = SearchBook(origin = "test-source", originName = "Demo")
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val dialog = TxtTocRuleDialog()
                dialog.showNow(activity.supportFragmentManager, "confirm")
                dialog.confirmSourceChange(source, true) { calls++ }
            }
            clickAlertButton(android.R.id.button2)
            scenario.onActivity { activity ->
                assertEquals(0, calls)
                val dialog = activity.supportFragmentManager.findFragmentByTag("confirm") as TxtTocRuleDialog
                dialog.confirmSourceChange(source, false) { calls++ }
            }
            clickAlertButton(android.R.id.button1)
            scenario.onActivity { assertEquals(1, calls) }
        }
    }

    @Test fun offlineManagerKeepsBatchEntryAfterMenuInvalidation() {
        ActivityScenario.launch(CacheManageActivity::class.java).use { scenario ->
            scenario.onActivity { it.invalidateOptionsMenu() }
            scenario.onActivity {
                val action = it.findViewById<View>(R.id.btn_batch_export)
                assertTrue(action.isShown)
                assertTrue(action.hasOnClickListeners())
            }
        }
    }
}
