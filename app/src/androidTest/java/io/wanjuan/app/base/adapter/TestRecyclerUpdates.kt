package io.wanjuan.app.base.adapter

import android.content.Context
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.data.entities.RssArticle
import io.wanjuan.app.databinding.ItemSourceImportBinding
import io.wanjuan.app.ui.rss.article.RssArticleDiff
import io.wanjuan.app.ui.source.SourceSelectionAdapter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TestRecyclerUpdates {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun <T> main(block: () -> T): T {
        val task = FutureTask<T> { block() }
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private class Rows(context: Context) :
        SourceSelectionAdapter<String, ItemSourceImportBinding>(context, {}) {
        val events = mutableListOf<String>()
        var applied = CountDownLatch(1)

        init {
            setItems(listOf("a", "b"))
            upResumed(true)
            registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { events += "full" }
                override fun onItemRangeChanged(start: Int, count: Int, payload: Any?) {
                    events += "change $start $count $payload"
                }
                override fun onItemRangeInserted(start: Int, count: Int) {
                    events += "insert $start $count"
                }
                override fun onItemRangeRemoved(start: Int, count: Int) {
                    events += "remove $start $count"
                }
            })
        }

        override fun onCurrentListChanged() { applied.countDown() }
        override fun getViewBinding(parent: ViewGroup) = ItemSourceImportBinding.inflate(inflater, parent, false)
        override fun registerListener(holder: ItemViewHolder, binding: ItemSourceImportBinding) = Unit
        override fun convert(holder: ItemViewHolder, binding: ItemSourceImportBinding, item: String,
                             payloads: MutableList<Any>) = Unit

        fun choose(vararg items: String) { selected.addAll(items) }
        fun submit(list: List<String>, diff: Diff = Diff(), timeout: Boolean = false): CountDownLatch {
            applied = CountDownLatch(1)
            setItems(list, diff, timeout)
            return applied
        }
    }

    private open class Diff : DiffUtil.ItemCallback<String>() {
        override fun areItemsTheSame(oldItem: String, newItem: String) = oldItem.first() == newItem.first()
        override fun areContentsTheSame(oldItem: String, newItem: String) = oldItem == newItem
        override fun getChangePayload(oldItem: String, newItem: String) = "label"
    }

    private class Blocked : Diff() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        override fun areItemsTheSame(oldItem: String, newItem: String): Boolean {
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            finished.countDown()
            return super.areItemsTheSame(oldItem, newItem)
        }
    }

    private fun CountDownLatch.expect() = assertTrue(await(6, TimeUnit.SECONDS))

    @Test fun diffReportsOnlyDataRowsWithHeaderAndFooter() {
        val rows = main {
            Rows(instrumentation.targetContext).apply {
                addHeaderView { error("not rendered") }
                addFooterView { error("not rendered") }
                events.clear()
            }
        }
        val submitted = mutableListOf("a", "b2")
        main { rows.submit(submitted).also { submitted.clear() } }.expect()
        main { rows.submit(listOf("a", "b2", "c")) }.expect()
        main { rows.submit(listOf("b2", "c")) }.expect()
        main {
            assertEquals(listOf("change 2 1 label", "insert 3 1", "remove 1 1"), rows.events)
            assertEquals(4, rows.itemCount)
            rows.swapItem(0, 1)
            assertEquals(listOf("c", "b2"), rows.getItems())
            rows.removeItem("c")
            assertEquals("remove 1 1", rows.events.last())
        }
    }

    @Test fun lateResultCannotReplaceANewerSubmissionOrManualChange() {
        val rows = main { Rows(instrumentation.targetContext) }
        for (full in listOf(false, true)) {
            val blocked = Blocked()
            main { rows.submit(listOf("a-old", "b"), blocked) }
            blocked.started.expect()
            val latest = if (full) listOf("x", "y") else listOf("a-new", "b")
            if (full) main { rows.setItems(latest) } else main { rows.submit(latest) }.expect()
            blocked.release.countDown()
            blocked.finished.expect()
            instrumentation.waitForIdleSync()
            assertEquals(latest, main { rows.getItems() })
        }
    }

    @Test fun pausingOneListLeavesTheOtherListActiveAndRestoresPendingData() {
        val first = main { Rows(instrumentation.targetContext) }
        val second = main { Rows(instrumentation.targetContext) }
        val blocked = Blocked()
        main { first.submit(listOf("a1", "b"), blocked) }
        blocked.started.expect()
        main {
            val completion = second.submit(listOf("a2", "b"))
            first.upResumed(false)
            completion
        }.expect()
        blocked.release.countDown()
        blocked.finished.expect()
        main {
            assertTrue(first.events.isEmpty())
            assertEquals(listOf("change 0 1 label"), second.events)
            first.upResumed(true)
            assertEquals(listOf("a1", "b"), first.getItems())
        }
    }

    @Test fun slowDiffFallsBackToFullRefresh() {
        val rows = main { Rows(instrumentation.targetContext) }
        val slow = object : Diff() {
            var first = true
            override fun areItemsTheSame(oldItem: String, newItem: String): Boolean {
                if (first) Thread.sleep(650)
                first = false
                return super.areItemsTheSame(oldItem, newItem)
            }
        }
        main { rows.submit(listOf("a1", "b"), slow, true) }.expect()
        assertEquals(listOf("full"), main { rows.events })
    }

    @Test fun intervalSelectionUsesVisibleRowsAndHandlesEmptySelection() = main {
        val rows = Rows(instrumentation.targetContext)
        rows.setItems(listOf("a", "b", "c", "d"))
        rows.checkSelectedInterval()
        assertTrue(rows.selection.isEmpty())
        rows.choose("a", "c")
        rows.checkSelectedInterval()
        assertEquals(listOf("a", "b", "c"), rows.selection)
        rows.revertSelection()
        assertEquals(listOf("d"), rows.selection)
        rows.selectAll()
        assertEquals(rows.getItems(), rows.selection)
    }

    @Test fun articleChangesRebindAllAffectedFields() {
        val old = RssArticle(origin = "feed", link = "a", title = "A")
        assertFalse(RssArticleDiff.areItemsTheSame(old, old.copy(sort = "other")))
        assertEquals("read", RssArticleDiff.getChangePayload(old, old.copy(read = true)))
        assertEquals("title", RssArticleDiff.getChangePayload(old, old.copy(title = "B")))
        assertFalse(RssArticleDiff.areContentsTheSame(old, old.copy(pubDate = "today")))
        assertNull(RssArticleDiff.getChangePayload(old, old.copy(read = true, title = "B")))
        assertNull(RssArticleDiff.getChangePayload(old, old.copy(read = true, image = "cover")))
    }
}
