package io.wanjuan.app.ui.main.bookshelf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.main.bookshelf.style1.books.BooksAdapterGrid
import io.wanjuan.app.ui.main.bookshelf.style1.books.BooksFragment
import io.wanjuan.app.ui.widget.image.BookshelfCoverImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TestShelfGroupCovers {
    @Test fun switchingGroupsReleasesOldCoversAndDisplaysTheNewRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "shelf-${System.nanoTime()}").apply { mkdirs() }
        try {
            val first = books(dir, "first", Color.RED)
            val stack = BookSeries(SeriesKey("series"), first.takeLast(2))
            val mixed = first.dropLast(2).toMutableList<Any>().apply { add(2, stack) }
            ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
                lateinit var current: BooksFragment
                fun show(index: Int, rows: List<Any>) {
                    scenario.onActivity { host ->
                        val next = BooksFragment(index, BookGroup(1L shl index))
                        host.supportFragmentManager.beginTransaction()
                            .replace(R.id.view_pager_bookshelf, next)
                            .setMaxLifecycle(next, Lifecycle.State.STARTED)
                            .commitNow()
                        next.updateBookshelfLayout(4)
                        // Keep the real grid and lifecycle but feed it only the fixture rows.
                        next.shelf.adapter = BooksAdapterGrid(host, next).apply { setItems(rows) }
                        current = next
                    }
                }
                scenario.onActivity { host ->
                    host.setContentView(FrameLayout(host).apply { id = R.id.view_pager_bookshelf })
                    val neighbor = BooksFragment(1, BookGroup(2L))
                    host.supportFragmentManager.beginTransaction()
                        .add(neighbor, "neighbor")
                        .setMaxLifecycle(neighbor, Lifecycle.State.STARTED)
                        .commitNow()
                    neighbor.updateBookshelfLayout(4)
                }
                show(0, mixed)
                val old = awaitCovers(scenario, current, mixed, Color.RED)
                // Reuse the addresses with different image data, as with a source-dependent URL.
                val second = books(dir, "second", Color.BLUE)
                show(2, second)
                awaitCovers(scenario, current, second, Color.BLUE)
                scenario.onActivity {
                    assertTrue("Recycled covers still have book data or images",
                        old.all { it.bitmapPath == null && it.drawable == null })
                }
                books(dir, "first", Color.RED)
                show(0, mixed)
                awaitCovers(scenario, current, mixed, Color.RED)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private val BooksFragment.shelf: RecyclerView
        get() = requireView().findViewById(R.id.rv_bookshelf)

    private fun awaitCovers(
        scenario: ActivityScenario<TxtTocRuleActivity>,
        page: BooksFragment,
        rows: List<Any>,
        color: Int
    ): List<BookshelfCoverImageView> {
        val deadline = SystemClock.uptimeMillis() + 5000
        val expected = rows.count { it is Book }
        while (SystemClock.uptimeMillis() < deadline) {
            val covers = mutableListOf<BookshelfCoverImageView>()
            scenario.onActivity {
                rows.forEachIndexed { position, item ->
                    if (item !is Book) return@forEachIndexed
                    val row = page.shelf.findViewHolderForAdapterPosition(position)?.itemView
                        ?: return@forEachIndexed
                    val cover = row.findViewById<BookshelfCoverImageView>(R.id.iv_cover)
                    assertEquals(item.name, row.findViewById<TextView>(R.id.tv_name).text)
                    assertEquals(item.coverUrl, cover.bitmapPath)
                    val bitmap = (cover.drawable as? BitmapDrawable)?.bitmap ?: return@forEachIndexed
                    if (bitmap.getPixel(0, 0) == color) covers.add(cover)
                }
            }
            if (covers.size == expected) return covers
            SystemClock.sleep(20)
        }
        error("Expected group ${page.groupId} to show $expected matching covers")
    }

    private fun books(dir: File, group: String, color: Int) = List(8) { index ->
        val file = File(dir, "cover-$index.png")
        val bitmap = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        bitmap.setPixel(23, 31, Color.TRANSPARENT)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        Book(bookUrl = "${dir.name}/$group/$index", name = "$group-$index", coverUrl = file.path)
    }
}
