package io.wanjuan.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.Toolbar
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.ui.book.bookmark.BookmarkDialog
import io.wanjuan.app.ui.book.search.SearchScopeDialog
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleDialog
import io.wanjuan.app.ui.widget.text.AccentBgTextView
import io.wanjuan.app.utils.getCompatColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestWindowStyle {
    @Test fun focusedNoteKeepsItsNeutralFillAndCancelPreservesTheOriginal() {
        val bookmark = Bookmark(bookText = "Excerpt", content = "Original")
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            val editor = BookmarkDialog(bookmark)
            scenario.onActivity { editor.showNow(it.supportFragmentManager, "bookmark") }
            scenario.onActivity {
                val root = editor.requireView()
                val note = root.findViewById<AppCompatEditText>(R.id.edit_content)
                assertTrue(note.requestFocus())
                note.setText("Draft")
                if (!AppConfig.isEInkMode) {
                    val bitmap = Bitmap.createBitmap(note.width, note.height, Bitmap.Config.ARGB_8888)
                    note.background.draw(Canvas(bitmap))
                    assertEquals(note.context.getCompatColor(R.color.background_menu),
                        bitmap.getPixel(note.width / 2, note.height / 2))
                    bitmap.recycle()
                }
                assertTrue(root.findViewById<View>(R.id.tv_cancel).performClick())
                assertEquals("Original", bookmark.content)
            }
        }
    }

    @Test fun ruleSelectionRetainsDisabledActionAndAccessibleAlternatives() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity {
                val dialog = TxtTocRuleDialog()
                dialog.showNow(it.supportFragmentManager, "rules")
                val root = dialog.requireView()
                val title = root.findViewById<Toolbar>(R.id.tool_bar)
                assertEquals(0f, title.elevation, 0f)
                val ok = root.findViewById<TextView>(R.id.tv_ok)
                assertFalse(ok.isEnabled)
                val disabled = ok.currentTextColor
                ok.isEnabled = true
                assertNotEquals(disabled, ok.currentTextColor)
                val reference = AccentBgTextView(ok.context)
                assertEquals(reference.currentTextColor, ok.currentTextColor)
                if (!AppConfig.isEInkMode) {
                    val bitmap = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
                    ok.background.setBounds(0, 0, bitmap.width, bitmap.height)
                    ok.background.draw(Canvas(bitmap))
                    assertEquals(ok.context.accentColor, bitmap.getPixel(50, 30))
                    bitmap.recycle()
                }
                assertTrue(root.findViewById<View>(R.id.tv_manage_rules).hasOnClickListeners())
                assertTrue(root.findViewById<View>(R.id.tv_cancel).performClick())
            }
        }
    }

    @Test fun searchSegmentsKeepSelectionAndSearchActionInSync() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity {
                val dialog = SearchScopeDialog()
                dialog.showNow(it.supportFragmentManager, "scope")
                val root = dialog.requireView()
                val group = root.findViewById<RadioButton>(R.id.rb_group)
                val source = root.findViewById<RadioButton>(R.id.rb_source)
                val search = root.findViewById<Toolbar>(R.id.tool_bar).menu.findItem(R.id.menu_screen)
                val selected = group.currentTextColor
                assertEquals(AccentBgTextView(group.context).currentTextColor, selected)
                assertTrue(group.isChecked)
                assertFalse(search.isVisible)
                source.performClick()
                assertFalse(group.isChecked)
                assertTrue(source.isChecked)
                assertEquals(selected, source.currentTextColor)
                assertTrue(search.isVisible)
                group.performClick()
                assertFalse(search.isVisible)
                assertTrue(root.findViewById<View>(R.id.tv_cancel).performClick())
            }
        }
    }
}
