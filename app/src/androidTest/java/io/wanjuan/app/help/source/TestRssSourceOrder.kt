package io.wanjuan.app.help.source

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.RssSource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TestRssSourceOrder {
    @Test
    fun movingMultipleSourcesPreservesOrderingRulesAndOriginalItems() {
        val dao = appDb.rssSourceDao
        val sources = Array(3) { RssSource(sourceUrl = UUID.randomUUID().toString(), customOrder = it) }
        val (first, middle, last) = sources
        try {
            dao.insert(*sources)
            val selected = arrayOf(last, first)
            val min = dao.minOrder
            SourceHelp.moveRssSources(selected, toTop = true)
            assertEquals(min - 1, dao.getByKey(first.sourceUrl)?.customOrder)
            assertEquals(min - 2, dao.getByKey(last.sourceUrl)?.customOrder)
            val max = dao.maxOrder
            SourceHelp.moveRssSources(selected, toTop = false)
            assertEquals(max + 1, dao.getByKey(first.sourceUrl)?.customOrder)
            assertEquals(max + 2, dao.getByKey(last.sourceUrl)?.customOrder)
            assertEquals(1, dao.getByKey(middle.sourceUrl)?.customOrder)
            assertEquals(listOf(2, 0), selected.map { it.customOrder })
        } finally {
            dao.delete(*sources)
        }
    }
}
