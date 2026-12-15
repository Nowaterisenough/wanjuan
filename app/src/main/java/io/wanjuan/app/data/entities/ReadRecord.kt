package io.wanjuan.app.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "readRecord", primaryKeys = ["deviceId", "bookName", "authorKey"])
data class ReadRecord(
    var deviceId: String = "",
    var bookName: String = "",
    @ColumnInfo(defaultValue = "0")
    var readTime: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    var lastRead: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "")
    val authorKey: String = ""
) {
    companion object {
        // An empty key is reserved for unresolved records migrated from older versions.
        fun authorKey(author: String) = ":" + author.trim()
    }
}