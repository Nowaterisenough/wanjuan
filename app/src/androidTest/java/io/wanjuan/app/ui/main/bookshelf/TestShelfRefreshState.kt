package io.wanjuan.app.ui.main.bookshelf

import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ItemBookshelfGrid2Binding
import io.wanjuan.app.databinding.ItemBookshelfGridBinding
import io.wanjuan.app.databinding.ItemBookshelfList2Binding
import io.wanjuan.app.databinding.ItemBookshelfListBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.text.BadgeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestShelfRefreshState {
    @Test
    fun everyLayoutRebindsWaitingUpdatingFailedAndLocalBooks() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            val inflater = LayoutInflater.from(ContextThemeWrapper(ins.targetContext, R.style.AppTheme_Light))
            val state = object : ShelfRefreshState {
                override fun isUpdate(bookUrl: String) = bookUrl == "updating"
                override fun isWaitingUpdate(bookUrl: String) = bookUrl == "waiting"
            }
            fun check(overlay: View, badge: BadgeView, bind: (Book) -> Unit) {
                val book = Book(bookUrl = "waiting", totalChapterNum = 6, durChapterIndex = 2)
                AppConfig.showUnread = true
                bind(book)
                assertEquals(View.VISIBLE, overlay.visibility)
                assertEquals("3", badge.text.toString())
                bind(book.copy(bookUrl = "updating"))
                assertEquals(View.VISIBLE, overlay.visibility)
                assertEquals(View.INVISIBLE, badge.visibility)
                val failed = book.copy(bookUrl = "failed", type = BookType.text or BookType.updateError)
                bind(failed)
                assertNotEquals(View.VISIBLE, overlay.visibility)
                assertEquals("!", badge.text.toString())
                AppConfig.showUnread = false
                bind(failed)
                assertEquals(View.VISIBLE, badge.visibility)
                assertEquals("!", badge.text.toString())
                bind(book.copy(type = BookType.local))
                assertNotEquals(View.VISIBLE, overlay.visibility)
                assertEquals(View.INVISIBLE, badge.visibility)
                AppConfig.showUnread = true
                bind(book.copy(type = BookType.local))
                assertEquals("3", badge.text.toString())
                assertEquals(View.VISIBLE, badge.visibility)
            }
            val old = AppConfig.showUnread
            try {
                ItemBookshelfGridBinding.inflate(inflater).run {
                    check(vwCoverPendingOverlay, bvUnread) { updateShelfRefresh(it, state) }
                }
                ItemBookshelfGrid2Binding.inflate(inflater).run {
                    check(vwCoverPendingOverlay, bvUnread) { updateShelfRefresh(it, state) }
                }
                ItemBookshelfListBinding.inflate(inflater).run {
                    check(vwCoverPendingOverlay, bvUnread) { updateShelfRefresh(it, state) }
                }
                ItemBookshelfList2Binding.inflate(inflater).run {
                    check(vwCoverPendingOverlay, bvUnread) { updateShelfRefresh(it, state) }
                }
            } finally {
                AppConfig.showUnread = old
            }
        }
    }
}
