package io.wanjuan.app.ui.book.info

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.help.config.AppConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestReadingDetails {
    @Test fun cachedComicOpensAtTheSavedChapter() = checkDetails(true)
    @Test fun cachedNovelOpensOnIntroductionWithWorkingContents() = checkDetails(false)

    private fun checkDetails(comic: Boolean) {
        val device = InstrumentationRegistry.getInstrumentation()
        val context = device.targetContext
        val key = "detail-${System.nanoTime()}"
        val book = Book(
            bookUrl = key, origin = key, originName = "山岚文库", author = "林川",
            name = if (comic) "海风与灯塔" else "潮汐来信", type = if (comic) BookType.image else BookType.text,
            tocUrl = key, coverUrl = "use_default_cover", kind = "冒险,奇幻",
            intro = "岛上的钟楼停了十年。一个起雾的早晨，海边的邮筒里多了一封信，收件人是十年前离开小岛的守灯人。",
            durChapterIndex = 6, durChapterPos = 8,
            durChapterTitle = if (comic) "第6话" else "第六章 消失的雾笛",
            latestChapterTitle = if (comic) "第40话" else "第四十章 回声"
        )
        val chapters = (0..40).map { i ->
            val title = when {
                i == 0 -> "第一卷 岛屿"
                i == 6 -> book.durChapterTitle!!
                comic -> "第${i}话"
                else -> "第${i}章"
            }
            BookChapter(bookUrl = key, index = i, isVolume = i == 0, title = title, url = "$key/$i")
        }
        check(appDb.bookDao.getBook(book.name, book.author) == null)
        try {
            appDb.bookDao.insert(book)
            appDb.bookChapterDao.insert(*chapters.toTypedArray())
            val intent = Intent(context, BookInfoActivity::class.java).putExtra("bookUrl", key)
            ActivityScenario.launch<BookInfoActivity>(intent).use { scenario ->
                fun await(condition: (BookInfoActivity) -> Boolean) {
                    val until = SystemClock.uptimeMillis() + 6000
                    while (SystemClock.uptimeMillis() < until) {
                        var ready = false
                        scenario.onActivity { ready = condition(it) }
                        if (ready) return
                        SystemClock.sleep(40)
                    }
                    fail("Detail content failed to appear")
                }
                fun grid(activity: BookInfoActivity) = activity.findViewById<ViewGroup>(R.id.ll_toc_page)
                    .getChildAt(1) as? MangaChapterGrid
                await { activity ->
                    activity.findViewById<TextView>(R.id.tv_name).text == book.name &&
                        (!comic || grid(activity)?.findViewHolderForAdapterPosition(6) != null)
                }
                scenario.onActivity { activity ->
                    val progress = activity.findViewById<TextView>(R.id.tv_toc)
                    assertTrue(progress.text.contains(book.durChapterTitle!!))
                    if (comic) {
                        val selected = grid(activity)!!.findViewHolderForAdapterPosition(6)!!.itemView
                        assertTrue(selected.isSelected)
                        if (AppConfig.showMangaUi) assertTrue(progress.text.contains("9"))
                        activity.findViewById<View>(R.id.tv_tab_intro).performClick()
                    }
                    assertTrue(activity.findViewById<View>(R.id.ll_intro_page).isShown)
                    activity.findViewById<View>(R.id.tv_tab_toc).performClick()
                }
                await { activity ->
                    if (comic) grid(activity)?.childCount?.let { it > 0 } == true
                    else activity.findViewById<ViewGroup>(R.id.ll_toc_preview).childCount > 1
                }
            }
            assertEquals(8, appDb.bookDao.getBook(key)!!.durChapterPos)
        } finally {
            appDb.bookChapterDao.delByBook(key)
            appDb.bookDao.delete(book)
        }
    }
}
