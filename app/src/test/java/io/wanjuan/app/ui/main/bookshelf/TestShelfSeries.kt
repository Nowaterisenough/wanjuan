package io.wanjuan.app.ui.main.bookshelf

import io.wanjuan.app.data.entities.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TestShelfSeries {
    private fun book(title: String, author: String = "甲", series: String? = null) =
        Book(bookUrl = "$title/$author", name = title, author = author, seriesName = series)

    @Test fun seriesCardOnlyRebindsWhenItsTitleCountOrDisplayedCoversChange() {
        val books = (1..4).map { book("长夜 第${it}卷") }
        val series = BookSeries(SeriesKey("长夜"), books)
        fun changed(index: Int, replacement: Book) =
            series.copy(books = books.toMutableList().apply { set(index, replacement) })
        assertTrue(series.sameCardAs(changed(0, books[0].copy(durChapterPos = 5))))
        assertTrue(series.sameCardAs(changed(3, books[3].copy(coverUrl = "new"))))
        assertFalse(series.sameCardAs(changed(2, books[2].copy(customCoverUrl = "new"))))
        assertFalse(series.sameCardAs(changed(0, books[0].copy(origin = "changed"))))
        assertFalse(series.sameCardAs(series.copy(books = books.reversed())))
        assertFalse(series.sameCardAs(series.copy(books = books.take(3))))
        assertFalse(series.sameCardAs(series.copy(key = SeriesKey("新标题"))))
    }

    @Test fun cachedTitlesDoNotPinGroupOverridesAuthorsOrRenamedBooks() {
        val a = book("春风")
        val b = book("春风 第二卷")
        assertTrue(ShelfSeries.fold(listOf(a, b)).single() is BookSeries)
        assertEquals(2, ShelfSeries.fold(listOf(a, b.copy(seriesName = ""))).size)
        assertEquals(2, ShelfSeries.fold(listOf(a, b.copy(author = "乙"))).size)
        assertEquals(2, ShelfSeries.fold(listOf(a, b.copy(name = "夏雨"))).size)
        assertTrue(ShelfSeries.fold(listOf(a, b)).single() is BookSeries)
    }

    @Test fun positionsUseDisplayedRowsAndSkipStacksAndHeaders() {
        val a = book("甲")
        val b = book("乙")
        val stack = BookSeries(SeriesKey("春风"), listOf(book("一"), book("二")))
        assertEquals(mapOf(a.bookUrl to 1, b.bookUrl to 3),
            ShelfSeries.bookPositions(listOf("header", a, stack, b)))
        assertEquals(mapOf(b.bookUrl to 0), ShelfSeries.bookPositions(listOf(b)))
    }

    @Test fun crossAuthorExtraFollowsVolumesInReadingOrder() {
        val extra = book("《海岸线》番外：远航", "乙")
        val two = book("海岸线 第２话")
        val ten = book("海岸线 第十话")
        val main = book("海岸线")
        val other = book("月落")
        val rows = ShelfSeries.fold(listOf(extra, other, ten, main, two))
        assertEquals(listOf(main, two, ten, extra), (rows.first() as BookSeries).books)
        assertEquals(listOf(other), rows.drop(1))
        assertEquals(listOf(main, two, ten, extra, other), ShelfSeries.booksInOrder(rows))
    }

    @Test fun ambiguousExtraStaysSeparateUntilAssigned() {
        val a = book("长夜", "甲")
        val b = book("长夜", "乙")
        val extra = book("长夜 番外", "丙")
        assertEquals(listOf(a, b, extra), ShelfSeries.fold(listOf(a, b, extra)))
        val rows = ShelfSeries.fold(listOf(a.copy(seriesName = "长夜"), b, extra.copy(seriesName = "长夜")))
        assertEquals(listOf(a, extra), (rows.first() as BookSeries).books)
        assertEquals(b, rows.last())
    }

    @Test fun separateOverridesRecognitionAndManualSeriesCanSpanUnrelatedTitles() {
        val first = book("雪原 01")
        val next = book("雪原 02", series = "")
        val extra = book("来信", "乙", "雪原")
        val rows = ShelfSeries.fold(listOf(first, next, extra))
        assertEquals(listOf(first, extra), (rows.first() as BookSeries).books)
        assertEquals(next, rows.last())
    }
}
