package io.wanjuan.app.ui.book

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.ui.book.bookmark.filterBookmarks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestReaderTools {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun noCrossBookHits() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val marks = db.bookmarkDao
            marks.insert(
                Bookmark(1, "A", "one", 1, 20, "标题含海港"),
                Bookmark(2, "A", "one", 2, 30, "章二", "", "笔记海港"),
                Bookmark(3, "B", "two", 3, 10, "章三", "", "另一书的海港"),
                Bookmark(4, "A", "two", 4, 30, "章四", "", "同名异作者海港"),
                Bookmark(5, "A", "one", 5, 10, "章五", "原文海港")
            )
            val results = marks.flowByBook("A","one").filterBookmarks(flowOf("海港")).first()
            assertEquals(listOf(1L, 2L, 5L), results.map { it.time })
            assertEquals(5, marks.flowAll().filterBookmarks(flowOf("海港"), true).first().size)
        } finally {
            db.close()
        }
    }
}
