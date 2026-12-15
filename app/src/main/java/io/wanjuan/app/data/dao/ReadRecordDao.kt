package io.wanjuan.app.data.dao

import androidx.room.*
import io.wanjuan.app.data.entities.ReadRecord
import io.wanjuan.app.data.entities.ReadRecordShow

@Dao
interface ReadRecordDao {

    @get:Query("select * from readRecord")
    val all: List<ReadRecord>

    @get:Query(
        """
        select bookName, authorKey, sum(readTime) as readTime, max(lastRead) as lastRead
        from readRecord
        group by bookName, authorKey
        order by bookName collate localized"""
    )
    val allShow: List<ReadRecordShow>

    @get:Query("select sum(readTime) from readRecord")
    val allTime: Long

    @Query(
        """
        select bookName, authorKey, sum(readTime) as readTime, max(lastRead) as lastRead
        from readRecord
        where bookName like '%' || :searchKey || '%'
        group by bookName, authorKey
        order by bookName collate localized"""
    )
    fun search(searchKey: String): List<ReadRecordShow>

    @Query("select sum(readTime) from readRecord where bookName = :bookName and authorKey = :authorKey")
    fun getReadTime(bookName: String, authorKey: String): Long?

    @Query("select readTime from readRecord where deviceId = :device and bookName = :name and authorKey = :author")
    fun deviceTime(device: String, name: String, author: String): Long?

    @Transaction
    fun addTime(entry: ReadRecord) {
        val previous = deviceTime(entry.deviceId, entry.bookName, entry.authorKey) ?: 0L
        insert(entry.copy(readTime = previous + entry.readTime))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg readRecord: ReadRecord)

    @Update
    fun update(vararg record: ReadRecord)

    @Delete
    fun delete(vararg record: ReadRecord)

    @Query("delete from readRecord")
    fun clear()

    @Query("delete from readRecord where bookName = :bookName and authorKey = :authorKey")
    fun deleteBookTime(bookName: String, authorKey: String)
}