package io.wanjuan.app.ui.book.manga

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.model.ReadManga
import io.wanjuan.app.model.localBook.LocalComic
import io.wanjuan.app.ui.book.manga.entities.MangaPage
import io.wanjuan.app.ui.book.manga.recyclerview.MangaAdapter
import io.wanjuan.app.ui.book.read.MangaMenu
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class TestLocalComicResume {
    @Test fun localArchiveOrdersChaptersAndRestoresVisibleImageOffset() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val zip = File.createTempFile("comic-", ".cbz", ctx.cacheDir)
        val bitmap = Bitmap.createBitmap(160, 780, Bitmap.Config.ARGB_8888)
        ZipOutputStream(zip.outputStream()).use { stream ->
            for (name in listOf("10/1.png", "2/2.png", "2/1.png")) {
                stream.putNextEntry(ZipEntry(name))
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.closeEntry()
            }
        }
        bitmap.recycle()
        val book = LocalComic.import(ctx, listOf(Uri.fromFile(zip)), 0)
        val open = Intent(ctx, ReadMangaActivity::class.java).putExtra("bookUrl", book.bookUrl)
        try {
            assertEquals(listOf("2", "10"), appDb.bookChapterDao.getChapterList(book.bookUrl).map { it.title })
            ActivityScenario.launch<ReadMangaActivity>(open).use { scene ->
                scene.await { page() != null && page()!!.height > 2 * list.height }
                scene.onActivity {
                    it.list.scrollBy(0, it.list.height / 2)
                    it.findViewById<MangaMenu>(R.id.manga_menu).runMenuIn(false)
                }
                scene.await { (page()?.top ?: 0) < -list.height / 3 }
                scene.onActivity { it.findViewById<View>(R.id.btn_manga_layout).performClick() }
                scene.await { list.layoutManager!!.canScrollHorizontally() }
                scene.onActivity { it.findViewById<View>(R.id.btn_manga_layout).performClick() }
                scene.await { list.layoutManager!!.canScrollVertically() && abs((page()?.top ?: 0) + list.height / 2) < 6 }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            ActivityScenario.launch<ReadMangaActivity>(open).use { scene ->
                scene.await { abs((page()?.top ?: 0) + list.height / 2) < 6 && list.height > 0 }
            }
        } finally {
            appDb.bookDao.delete(book)
            BookHelp.clearCache(book)
            File(book.bookUrl).parentFile!!.deleteRecursively()
            zip.delete()
        }
    }

    private val ReadMangaActivity.list get() = findViewById<RecyclerView>(R.id.recycler_view)
    private fun ReadMangaActivity.page(): View? {
        val pos = (list.adapter as MangaAdapter).getItems().indexOfFirst {
            it is MangaPage && it.chapterIndex == 0 && it.index == 0
        }
        return (list.layoutManager as LinearLayoutManager).findViewByPosition(pos)
            ?.takeIf { it.findViewById<ImageView>(R.id.image)?.drawable != null }
    }

    private fun ActivityScenario<ReadMangaActivity>.await(until: ReadMangaActivity.() -> Boolean) {
        repeat(120) {
            var ready = false
            onActivity { ready = it.until() }
            if (ready) return
            SystemClock.sleep(60)
        }
        onActivity { fail("Page ${ReadManga.durChapterPos}, top ${it.page()?.top}, viewport ${it.list.height}") }
    }
}
