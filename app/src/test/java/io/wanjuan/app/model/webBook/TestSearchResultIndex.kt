package io.wanjuan.app.model.webBook

import io.wanjuan.app.data.entities.SearchBook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TestSearchResultIndex {
    private fun book(name: String, source: String, author: String = "甲", kind: String? = null) =
        SearchBook(name = name, author = author, kind = kind, origin = source, bookUrl = "$source/$name")

    @Test fun prioritySeparatedByCategoryThenTitleAndAuthor() = runBlocking {
        val index = SearchResultIndex()
        val matches = listOf(
            book("其他", "a"), book("月下", "a"), book("月下", "b", kind = "月"),
            book("月", "c", kind = "月"), book("月下", "d", "乙"), book("相逢", "e", "月")
        )
        val result = index.merge(matches, false, "月")
        assertEquals(listOf("c", "e", "b", "a", "d", "a"), result.map { it.origin })
        assertEquals(listOf("c", "e", "b", "a", "d"),
            SearchResultIndex().merge(matches, true, "月").map { it.origin })
    }

    @Test fun stableTiesAndOriginUrlsSurviveMoreBatches() = runBlocking {
        val index = SearchResultIndex()
        val one = book("月光", "one")
        val two = book("月色", "two")
        val third = two.copy(bookUrl = "two/another")
        index.merge(listOf(one, two), false, "月")
        val promoted = index.merge(listOf(third, third.copy()), false, "月")
        assertEquals(listOf("月色", "月光"), promoted.map { it.name })
        assertEquals(listOf(two.bookUrl,third.bookUrl), promoted.first().originBookUrls())
        val tied = index.merge(listOf(book("月光", "more")), false, "月")
        assertEquals(listOf("月色", "月光"), tied.map { it.name })
        assertEquals(listOf(2, 2), tied.map { it.origins.size })
        assertTrue(tied.last().hasOrigin("more"))
        assertFalse(tied.last().hasOrigin("mor"))
        assertEquals(tied, index.merge(emptyList(), false, "月"))
    }

    @Test fun unrelatedTitlesPreserveInsertionOrderEvenWhenTheyGainMoreSources() = runBlocking {
        val data = listOf(book("甲", "one"), book("乙", "two"), book("乙", "three"))
        val result = SearchResultIndex().merge(data, false, "关键词")
        assertEquals(listOf("甲", "乙"), result.map { it.name })
        assertEquals(listOf(1,2), result.map { it.origins.size })
        assertEquals(0, SearchResultIndex().merge(data, true, "关键词").size)
    }

    @Test fun aNewSearchStartsWithNoOldResults() = runBlocking {
        val index = SearchResultIndex()
        val old = index.merge(listOf(book("秋", "a")), false, "秋")
        val next = SearchResultIndex().merge(listOf(book("秋", "b")), false, "秋")
        assertEquals(listOf("a/秋"), old.single().originBookUrls())
        assertEquals(listOf("b/秋"), next.single().originBookUrls())
    }
}
