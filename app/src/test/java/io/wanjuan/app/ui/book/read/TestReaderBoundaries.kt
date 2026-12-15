package io.wanjuan.app.ui.book.read

import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.ui.book.bookmark.matchesBookmark
import org.junit.Assert.*
import org.junit.Test

class TestReaderBoundaries {
    @Test fun bookmarkTextIsLiteralAndBookFieldsAreGlobalOnly() {
        val note = Bookmark(bookName = "书名", bookAuthor = "作者", chapterName = "章一",
            bookText = "100% A_B", content = "海港")
        for (key in listOf("章一", "海港", "100%", "a_b")) assertTrue(note.matchesBookmark(key))
        assertFalse(note.matchesBookmark("书名"))
        assertTrue(note.matchesBookmark("书名", acrossBooks = true))
        assertTrue(note.matchesBookmark("作者", acrossBooks = true))
        assertFalse(note.copy(bookText = "other").matchesBookmark("%"))
    }
}
