package io.wanjuan.app.ui.book.read

import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.service.PlaybackTiming
import io.wanjuan.app.ui.book.bookmark.BookmarkExport
import io.wanjuan.app.ui.book.bookmark.matchesBookmark
import io.wanjuan.app.ui.book.cache.mediaChapterRange
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TestReaderBoundaries {
    @Test fun separateHeadersEvenWhenOnlyOneFieldChanges() {
        val notes = listOf(
            Bookmark(3, "甲", "", 2, 3), Bookmark(2, "甲", "", 1, 4),
            Bookmark(4, "乙", ""), Bookmark(5, "乙", "作者"), Bookmark(7, "丙", "作者")
        )
        val groups = BookmarkExport.groups(notes)
        assertEquals(4, groups.size)
        assertEquals(listOf(2L, 3L), groups.values.first().map { it.time })
        val text = groups.entries.joinToString("") { (book, rows) -> BookmarkExport.markdown(book, rows) }
        assertEquals(listOf("## 甲", "## 乙", "## 乙 作者", "## 丙 作者"),
            text.lineSequence().filter { it.startsWith("## ") }.toList())
    }

    @Test fun bookmarkTextIsLiteralAndBookFieldsAreGlobalOnly() {
        val note = Bookmark(bookName = "书名", bookAuthor = "作者", chapterName = "章一",
            bookText = "100% A_B", content = "海港")
        for (key in listOf("章一", "海港", "100%", "a_b")) assertTrue(note.matchesBookmark(key))
        assertFalse(note.matchesBookmark("书名"))
        assertTrue(note.matchesBookmark("书名", acrossBooks = true))
        assertTrue(note.matchesBookmark("作者", acrossBooks = true))
        assertFalse(note.copy(bookText = "other").matchesBookmark("%"))
    }

    @Test fun sourceGroupsAreWholeNamesIncludingLiteralWildcards() {
        val source = BookSourcePart(bookSourceGroup = "甲乙, 乙；小说%组")
        assertTrue(source.belongsToAny(setOf("乙")))
        assertTrue(source.belongsToAny(setOf("小说%组")))
        assertFalse(source.belongsToAny(setOf("甲", "%", "_")))
    }

    @Test fun disabledTimerNeverStartsAndMinuteChangesStayInRange() = runBlocking {
        val times = mutableListOf<Int>()
        val timer = PlaybackTiming.countdown(this, -1, { false }, { times += it }) { fail() }
        assertNull(timer)
        assertEquals(listOf(0), times)
        assertEquals(0, PlaybackTiming.tick(0, false))
        assertEquals(10, PlaybackTiming.addTen(-1))
        assertEquals(0, PlaybackTiming.tick(1, false))
        assertEquals(61, PlaybackTiming.tick(61, true))
        assertEquals(60, PlaybackTiming.tick(61, false))
        assertEquals(180, PlaybackTiming.addTen(175))
        assertEquals(0, PlaybackTiming.addTen(180))
    }

    @Test fun speedThumbRoundTripsOnAllApiLevels() {
        for (step in 0..25) assertEquals(step, PlaybackTiming.toStep(PlaybackTiming.fromStep(step)))
        assertEquals(0.5f, PlaybackTiming.speed(0f), 0f)
        assertEquals(3f, PlaybackTiming.speed(4f), 0f)
        assertEquals(1f, PlaybackTiming.speed(Float.NaN), 0f)
    }

    @Test fun mediaRangeUsesInclusiveOneBasedInput() {
        assertEquals(0..9, mediaChapterRange("", "", 10))
        assertEquals(2..2, mediaChapterRange("3","3",10))
        assertNull(mediaChapterRange("5","1",10))
        assertNull(mediaChapterRange("0","4",10))
        assertNull(mediaChapterRange("1","11",10))
    }
}
