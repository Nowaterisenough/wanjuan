package io.wanjuan.app.ui.book

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.ui.book.bookmark.BookmarkExport
import io.wanjuan.app.ui.book.bookmark.BookmarkMarkdownSync
import io.wanjuan.app.ui.book.bookmark.filterBookmarks
import io.wanjuan.app.ui.book.search.SearchScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TestReaderTools {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun noCrossBookHitsAndNoExpandedSourceScope() = runBlocking {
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
            val dao = db.bookSourceDao
            dao.insert(BookSource(bookSourceUrl = "first", bookSourceName = "One", bookSourceGroup = "Group"),
                BookSource(bookSourceUrl = "second", bookSourceName = "Two", bookSourceGroup = "Other", enabled = false))
            assertTrue(SearchScope("Absent").getBookSourceParts(dao).isEmpty())
            assertTrue(SearchScope("Gone::absent").getBookSourceParts(dao).isEmpty())
            assertTrue(SearchScope("Two::second").getBookSourceParts(dao).isEmpty())
            assertEquals("first", SearchScope("Group").getBookSourceParts(dao).single().bookSourceUrl)
            assertTrue(SearchScope("%").getBookSourceParts(dao).isEmpty())
            val scope = SearchScope("")
            scope.update("Two::second", postValue = false, allowDisabled = true)
            assertEquals("second", scope.getBookSourceParts(dao).single().bookSourceUrl)
            scope.update("Two::second", postValue = false)
            assertTrue(scope.getBookSourceParts(dao).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun markdownPreservesExternalEditsOnUpdateAndDelete() = runBlocking {
        val dir = File(context.cacheDir, "edited-notes-${UUID.randomUUID()}").apply { mkdirs() }
        val uri = Uri.fromFile(dir)
        val mark = Bookmark(bookName = "Book", bookAuthor = "Author", bookText = "A", content = "old")
        try {
            BookmarkMarkdownSync.update(uri, listOf(mark))
            val original = dir.walk().single { it.extension == "md" }
            original.appendText("Handwritten")
            val text = original.readText()
            BookmarkMarkdownSync.update(uri, listOf(mark.copy(content = "updated")))
            assertEquals(text, original.readText())
            val copy = dir.walk().single { it.extension == "md" && it != original }
            assertTrue(copy.readText().contains("updated"))
            BookmarkMarkdownSync.update(uri, listOf(mark.copy(content = "again")))
            assertEquals(2, dir.walk().count { it.extension == "md" })
            assertTrue(copy.readText().contains("again"))
            copy.appendText("External edit")
            BookmarkMarkdownSync.update(uri, emptyList())
            assertEquals(text, original.readText())
            assertTrue(copy.readText().endsWith("External edit"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun manualExportKeepsBothFormatsAndEveryBook() = runBlocking {
        val dir = File(context.cacheDir, "manual-notes-${UUID.randomUUID()}").apply { mkdirs() }
        val uri = Uri.fromFile(dir)
        val notes = listOf(Bookmark(1,"A",""), Bookmark(2,"B",""), Bookmark(3,"B","Author"))
        try {
            BookmarkExport.save(uri, notes, true)
            BookmarkExport.save(uri, notes, false)
            val md = dir.listFiles()!!.single { it.extension == "md" }.readLines()
            assertEquals(3, md.count { it.startsWith("## ") })
            val json = dir.listFiles()!!.single { it.extension == "json" }.readText()
            assertEquals(3, org.json.JSONArray(json).length())
        } finally {
            dir.deleteRecursively()
        }
    }
}
