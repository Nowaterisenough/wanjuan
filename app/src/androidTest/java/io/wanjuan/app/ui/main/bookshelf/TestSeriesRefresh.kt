package io.wanjuan.app.ui.main.bookshelf

import android.os.SystemClock
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.ui.main.bookshelf.style1.books.BaseBooksAdapter as TabAdapter
import io.wanjuan.app.ui.main.bookshelf.style1.books.BooksAdapterGrid as TabGrid
import io.wanjuan.app.ui.main.bookshelf.style2.BaseBooksAdapter as FolderAdapter
import io.wanjuan.app.ui.main.bookshelf.style2.BooksAdapterGrid as FolderGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestSeriesRefresh {
    @Test fun tabShelfUsesLatestMembersWithoutRebindingTheStack() = checkSeries(false)
    @Test fun folderShelfUsesLatestMembersWithoutRebindingTheStack() = checkSeries(true)

    private fun checkSeries(folder: Boolean) {
        val ins = InstrumentationRegistry.getInstrumentation()
        val series = BookSeries(SeriesKey("测试"), List(4) { Book(bookUrl = "volume-$it", name = "第${it}卷") })
        val updated = series.copy(books = series.books.map { it.copy(durChapterPos = 55) })
        var current = series
        var opened: BookSeries? = null
        var details: BookSeries? = null
        var changes = 0
        val actions = object : TabAdapter.CallBack, FolderAdapter.CallBack {
            override fun getItems() = listOf(current)
            override fun isUpdate(bookUrl: String) = false
            override fun isWaitingUpdate(bookUrl: String) = false
            override fun open(book: Book) = Unit
            override fun openBookInfo(book: Book) = Unit
            override fun openSeries(series: BookSeries, details: Boolean) {
                if (details) onItemLongClick(series) else onItemClick(series)
            }
            override fun onItemClick(item: Any) { opened = item as BookSeries }
            override fun onItemLongClick(item: Any) { details = item as BookSeries }
        }
        lateinit var recycler: RecyclerView
        lateinit var shelfAdapter: RecyclerView.Adapter<*>
        fun submit() {
            val a = shelfAdapter
            if (a is FolderGrid) a.updateItems(0) else (a as TabGrid).setItems(actions.getItems())
        }
        ins.runOnMainSync {
            val context = ContextThemeWrapper(ins.targetContext, R.style.AppTheme_Light)
            shelfAdapter = if (folder) FolderGrid(context, actions) else TabGrid(context, actions)
            recycler = RecyclerView(context).apply {
                layoutManager = LinearLayoutManager(context)
                this.adapter = shelfAdapter
                itemAnimator = null
            }
            submit()
            val spec = View.MeasureSpec.EXACTLY
            recycler.measure(View.MeasureSpec.makeMeasureSpec(360, spec), View.MeasureSpec.makeMeasureSpec(1080, spec))
            recycler.layout(0, 0, 360, 1080)
            shelfAdapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                    changes += itemCount
                }
            })
            current = updated
            submit()
        }
        var committed = false
        val deadline = SystemClock.uptimeMillis() + 3000
        while (!committed && SystemClock.uptimeMillis() < deadline) {
            ins.runOnMainSync {
                val a = shelfAdapter
                committed = (if (a is FolderGrid) a.getItem(0) else (a as TabGrid).getItem(0)) === updated
            }
            if (!committed) SystemClock.sleep(20)
        }
        assertTrue(committed)
        ins.runOnMainSync {
            assertEquals(0, changes)
            val row = requireNotNull(recycler.findViewHolderForAdapterPosition(0)).itemView
            row.performClick()
            row.performLongClick()
            assertSame(updated, opened)
            assertSame(updated, details)
            recycler.adapter = null
        }
    }
}
