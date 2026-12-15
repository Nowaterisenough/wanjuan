package io.wanjuan.app.help

import io.wanjuan.app.data.entities.ReadRecord
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.ReadRecordDaily
import io.wanjuan.app.receiver.ReadGoalWidgetProvider
import io.wanjuan.app.receiver.ReadRankWidgetProvider
import splitties.init.appCtx
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object ReadRecordDailyHelper {

    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun record(
        entry: ReadRecord,
        forceWidgetUpdate: Boolean = false
    ) {
        val readTime = entry.readTime
        if (readTime <= 0L) return
        appDb.runInTransaction {
            appDb.readRecordDao.addTime(entry)
            addDailyTime(readTime, entry.lastRead)
        }
        ReadGoalWidgetProvider.updateAll(appCtx, force = forceWidgetUpdate)
        ReadRankWidgetProvider.updateAll(appCtx, force = forceWidgetUpdate)
    }

    private fun addDailyTime(readTime: Long, timestamp: Long) {
        val dateKey = Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(dateFormatter)
        val current = appDb.readRecordDailyDao.get(dateKey)
        val record = if (current == null) {
            ReadRecordDaily(
                date = dateKey,
                readTime = readTime,
                updatedAt = timestamp
            )
        } else {
            current.copy(
                readTime = current.readTime + readTime,
                updatedAt = timestamp
            )
        }
        appDb.readRecordDailyDao.insert(record)
    }
}
