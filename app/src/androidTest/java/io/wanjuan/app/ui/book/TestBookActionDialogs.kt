package io.wanjuan.app.ui.book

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
}
