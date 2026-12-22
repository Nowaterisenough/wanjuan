package io.wanjuan.app.ui.book.read

import io.wanjuan.app.model.ChapterProgressIndex
import org.junit.Assert.*
import org.junit.Test

class TestChapterProgressIndex {
    @Test fun unequalChaptersRoundTripAcrossBoundaries() {
        val map = ChapterProgressIndex.fromCounts(listOf("1,000 字", "0.9万字"))
        assertFalse(map.estimated)
        assertEquals(0.1, map.ratio(1, 0.0), .00001)
        for (point in listOf(0.0, .099, .1, .5, .999, 1.0)) {
            val target = map.locate(point)
            assertEquals(point, map.ratio(target.chapter, target.fraction), .00001)
        }
        assertEquals(1, map.locate(.5).chapter)
        assertEquals(4.0/9, map.locate(.5).fraction, .00001)
    }

    @Test fun unavailableLengthsFallBackWithoutLosingChapters() {
        val map = ChapterProgressIndex.fromCounts(listOf("3千字", "", "待更新"))
        assertTrue(map.estimated)
        assertEquals(1, map.locate(.5).chapter)
        assertEquals(2, map.locate(1.0).chapter)
        assertEquals(0.0, ChapterProgressIndex.uniform(0).ratio(1, .5), 0.0)
    }
}
