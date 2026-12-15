package io.wanjuan.app.ui.association

import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.config.ConfigActivity
import io.wanjuan.app.ui.config.ConfigTag
import io.wanjuan.app.utils.GSON
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestSourceImportPreview {
    @Test fun bookPreviewSupportsStatusSelection() {
        val source = BookSource(bookSourceUrl = "https://preview.invalid/book",
            bookSourceName = "Preview", bookSourceComment = "Note")
        checkPreview(ImportBookSourceDialog(GSON.toJson(listOf(source))),
            GSON.toJson(source.copy(bookSourceName = "Edited")), true)
    }

    @Test fun subscriptionPreviewKeepsItsOwnFieldsAndActions() {
        val source = RssSource(sourceUrl = "https://preview.invalid/feed",
            sourceName = "Preview", sourceComment = "Note")
        checkPreview(ImportRssSourceDialog(GSON.toJson(listOf(source))),
            GSON.toJson(source.copy(sourceName = "Edited")), false)
    }

    private fun checkPreview(dialog: SourceImportDialog<*>, edited: String, book: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, ConfigActivity::class.java)
            .putExtra("configTag", ConfigTag.DISCOVERY_SUBSCRIPTION_CONFIG)
        val old = AppConfig.importShowComment
        try {
            AppConfig.importShowComment = true
            ActivityScenario.launch<ConfigActivity>(intent).use { scenario ->
                scenario.onActivity { dialog.showNow(it.supportFragmentManager, "preview") }
                fun awaitRow(name: String) {
                    repeat(120) {
                        var ready = false
                        scenario.onActivity {
                            ready = dialog.view?.findViewById<TextView>(R.id.cb_source_name)?.text?.toString() == name
                        }
                        if (ready) return
                        Thread.sleep(50)
                    }
                    fail("Preview did not display $name")
                }
                awaitRow("Preview")
                scenario.onActivity {
                    val root = dialog.requireView()
                    val menu = root.findViewById<Toolbar>(R.id.tool_bar).menu
                    val selectNew = menu.findItem(R.id.menu_select_new_source)
                    assertEquals(book, selectNew.isVisible)
                    assertEquals(book, menu.findItem(R.id.menu_select_update_source).isVisible)
                    val save = root.findViewById<View>(R.id.tv_ok)
                    assertTrue(save.isEnabled)
                    val item = root.findViewById<RecyclerView>(R.id.recycler_view).getChildAt(0)
                    if (book) {
                        dialog.onMenuItemClick(selectNew)
                        assertFalse(save.isEnabled)
                        // A tap can arrive before RecyclerView has rebound the bulk selection.
                        item.performClick()
                        assertTrue(save.isEnabled)
                    }
                    item.performClick()
                    assertFalse(save.isEnabled)
                    item.performClick()
                    assertTrue(save.isEnabled)
                    val note = item.findViewById<TextView>(R.id.show_comment)
                    assertEquals("Note", note.text.toString())
                    note.performClick()
                    assertEquals(39, note.maxLines)
                    dialog.onCodeSave(edited, "0")
                }
                awaitRow("Edited")
                scenario.onActivity {
                    assertEquals(3, dialog.requireView().findViewById<TextView>(R.id.show_comment).maxLines)
                    dialog.dismissNow()
                }
            }
        } finally {
            AppConfig.importShowComment = old
        }
    }
}
