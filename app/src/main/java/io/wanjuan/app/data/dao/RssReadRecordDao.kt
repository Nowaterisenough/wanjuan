package io.wanjuan.app.data.dao

import androidx.room.*
import io.wanjuan.app.data.entities.RssReadRecord

@Dao
interface RssReadRecordDao {

    @Transaction
    fun insertRecord(entry: RssReadRecord) {
        val previous = getRecord(entry.record, entry.origin)
        saveVisit(if (previous == null) entry else entry.copy(
            durPos = previous.durPos,
            title = entry.title ?: previous.title,
            image = entry.image ?: previous.image,
            pubDate = entry.pubDate ?: previous.pubDate
        ))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveVisit(entry: RssReadRecord)

    @Query("update rssReadRecords set readTime = :time where origin = :origin and record = :link")
    fun touch(origin: String, link: String, time: Long)

    @Query("select * from rssReadRecords order by readTime desc")
    fun getRecords(): List<RssReadRecord>

    @Query("select * from rssReadRecords where origin = :origin order by readTime desc")
    fun getRecordsByOrigin(origin: String): List<RssReadRecord>

    @Query("select * from rssReadRecords where record = :record and origin = :origin")
    fun getRecord( record: String, origin: String): RssReadRecord?

    @Update
    fun update(vararg rssRecord: RssReadRecord)

    @get:Query("select count(1) from rssReadRecords")
    val countRecords: Int

    @Query("select count(1) from rssReadRecords where origin = :origin")
    fun countRecordsByOrigin(origin: String): Int

    @Query("delete from rssReadRecords")
    fun deleteAllRecord()

    @Query("delete from rssReadRecords where origin = :origin")
    fun deleteRecordsByOrigin(origin: String)

}