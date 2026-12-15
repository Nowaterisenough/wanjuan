package io.wanjuan.app.ui.book.read

import io.wanjuan.app.ui.book.searchContent.ContentSearchOptions
import io.wanjuan.app.ui.book.searchContent.ContentSearchRange
import io.wanjuan.app.ui.book.searchContent.ReaderSearchMatches
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestReaderSearchMatches {
    @Test
    fun literalSearchPreservesUtf16OffsetsAndTreatsMetacharactersLiterally() {
        val content = "\uD83D\uDE00春夜\n春夜.*"
        assertEquals(listOf(2..3, 5..6), ReaderSearchMatches.find(content, "春夜").toList())
        assertEquals(listOf(7..8), ReaderSearchMatches.find(content, ".*").toList())
        assertTrue(ReaderSearchMatches.find(content, "").none())
    }

    @Test
    fun regexSkipsZeroWidthResultsAndSupportsMultilineMatches() {
        assertTrue(ReaderSearchMatches.find("abc", "^", Regex("^")).none())
        assertEquals(listOf(0..3), ReaderSearchMatches.find("春夜\n风", "春夜\\s风", Regex("春夜\\s风")).toList())
    }

    @Test
    fun repeatedMatchesAreNonOverlappingAndBounded() {
        assertEquals(listOf(0..1, 2..3), ReaderSearchMatches.find("aaaaa", "aa").toList())
        assertEquals(5000, ReaderSearchMatches.find("a".repeat(6000), "a").count())
        assertEquals(5000, ReaderSearchMatches.find("a".repeat(6000), "a", Regex("a")).count())
    }

    @Test fun limitsApplyAfterDirectionAndRetainOriginalOrdinals() = runBlocking {
        val text = "a".repeat(6010)
        val before = ReaderSearchMatches.positions(text, "a", null, ContentSearchRange.BEFORE, 7, 7, 6000, 3)
        val after = ReaderSearchMatches.positions(text, "a", Regex("a"), ContentSearchRange.AFTER, 7, 7, 6000, 3)
        assertEquals(listOf(6000, 5999, 5998), before.map { it.index })
        assertEquals(listOf(6000, 6001, 6002), after.map { it.value.first })
        assertEquals(6009, ReaderSearchMatches.find(text, "a", limit = Int.MAX_VALUE).last().first)
    }

    @Test fun optionsFollowTheCurrentBookOnly() {
        val custom = ContentSearchOptions(regex = true, original = true)
        ContentSearchOptions.update("test-a", custom)
        assertEquals(custom, ContentSearchOptions.current("test-a"))
        assertEquals(ContentSearchOptions(), ContentSearchOptions.current("test-b"))
    }
}
