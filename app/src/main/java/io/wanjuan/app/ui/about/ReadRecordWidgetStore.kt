package io.wanjuan.app.ui.about

import io.wanjuan.app.R
import io.wanjuan.app.data.entities.ReadRecord
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.ReadRecordShow
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.putPrefString
import io.wanjuan.app.utils.fromJsonArray
import io.wanjuan.app.utils.fromJsonObject
import splitties.init.appCtx

data class ReadRecentVisualSnapshot(
    val bookUrl: String,
    val name: String,
    val author: String = "",
    val coverUrl: String? = null,
    val customCoverUrl: String? = null,
    val lastRead: Long = System.currentTimeMillis()
) {
    fun displayCover(): String? = if (customCoverUrl.isNullOrBlank()) coverUrl else customCoverUrl
}

data class ReadRecentVisualItem(
    val snapshot: ReadRecentVisualSnapshot,
    val book: Book?
)

data class ReadRecordGoalConfig(
    val userName: String? = null,
    val avatar: String? = null,
    val dailyGoalMinutes: Int = 120
)

data class ReadRecordRankItem(
    val book: Book?,
    val snapshot: ReadRecentVisualSnapshot?,
    val displayName: String,
    val displayAuthor: String,
    val readTime: Long,
    val authorKey: String = ""
)

internal fun sanitizeRecentVisualSnapshots(
    snapshots: List<ReadRecentVisualSnapshot>
): List<ReadRecentVisualSnapshot> = snapshots.mapNotNull { it.sanitizedOrNull() }

object ReadRecordWidgetStore {

    private const val MAX_SNAPSHOTS = 24

    fun updateRecentSnapshot(book: Book, lastRead: Long) {
        val current = loadRecentSnapshots().toMutableList()
        current.removeAll { it.sameBook(book.name, book.author) || it.bookUrl == book.bookUrl }
        current.add(
            0,
            ReadRecentVisualSnapshot(
                bookUrl = book.bookUrl,
                name = book.name,
                author = book.author,
                coverUrl = book.coverUrl,
                customCoverUrl = book.customCoverUrl,
                lastRead = lastRead
            )
        )
        saveRecentSnapshots(current.take(MAX_SNAPSHOTS))
    }

    fun loadRecentSnapshots(): List<ReadRecentVisualSnapshot> {
        val raw = appCtx.getPrefString(PreferKey.readRecordRecentSnapshots).orEmpty()
        if (raw.isBlank()) return emptyList()
        return sanitizeRecentVisualSnapshots(
            GSON.fromJsonArray<ReadRecentVisualSnapshot>(raw).getOrDefault(emptyList())
        )
    }

    private fun saveRecentSnapshots(items: List<ReadRecentVisualSnapshot>) {
        appCtx.putPrefString(PreferKey.readRecordRecentSnapshots, GSON.toJson(items))
    }

    fun removeRecentSnapshot(bookUrl: String) {
        val current = loadRecentSnapshots()
            .filterNot { it.bookUrl == bookUrl }
        saveRecentSnapshots(current)
    }

    fun removeRecentSnapshot(book: Book) {
        val current = loadRecentSnapshots()
            .filterNot { it.sameBook(book.name, book.author) || it.bookUrl == book.bookUrl }
        saveRecentSnapshots(current)
    }

    fun clearRecentSnapshots() {
        saveRecentSnapshots(emptyList())
    }

    fun loadRecentVisualItems(
        limit: Int, books: List<Book>, snapshots: List<ReadRecentVisualSnapshot>
    ): List<ReadRecentVisualItem> {
        val booksByUrl = books.associateBy { it.bookUrl }
        return snapshots
            .sortedByDescending { it.lastRead }
            .distinctBy { it.identityKey() }
            .take(limit)
            .map { ReadRecentVisualItem(it, booksByUrl[it.bookUrl]) }
    }

    fun loadGoalConfig(): ReadRecordGoalConfig {
        val raw = appCtx.getPrefString(PreferKey.readRecordGoalConfig).orEmpty()
        if (raw.isBlank()) return ReadRecordGoalConfig()
        return GSON.fromJsonObject<ReadRecordGoalConfig>(raw).getOrDefault(ReadRecordGoalConfig())
    }

    fun saveGoalConfig(config: ReadRecordGoalConfig) {
        appCtx.putPrefString(PreferKey.readRecordGoalConfig, GSON.toJson(config))
    }

    fun buildRankItems(
        limit: Int? = null,
        records: List<ReadRecordShow> = appDb.readRecordDao.allShow,
        books: List<Book> = appDb.bookDao.all,
        snapshots: List<ReadRecentVisualSnapshot> = loadRecentSnapshots()
    ): List<ReadRecordRankItem> {
        val readRecords = records.sortedByDescending { it.readTime }
        val byBook = books.groupBy { it.name to ReadRecord.authorKey(it.author) }
        val bySnapshot = snapshots.groupBy { it.name to ReadRecord.authorKey(it.author) }
        val result = readRecords.map { record ->
            val key = record.bookName to record.authorKey
            val book = byBook[key]?.maxByOrNull { it.durChapterTime }
            val snapshot = bySnapshot[key]?.maxByOrNull { it.lastRead }
            ReadRecordRankItem(
                book = book,
                snapshot = snapshot,
                displayName = record.bookName,
                displayAuthor = if (record.authorKey.isEmpty()) appCtx.getString(R.string.record_legacy_name)
                    else book?.author ?: snapshot?.author ?: record.authorKey.removePrefix(":"),
                readTime = record.readTime,
                authorKey = record.authorKey
            )
        }
        return if (limit != null) result.take(limit) else result
    }

    private fun ReadRecentVisualSnapshot.identityKey(): String {
        val normalizedName = safeName().trim()
        val normalizedAuthor = safeAuthor().trim()
        return if (normalizedName.isNotEmpty()) {
            "$normalizedName\n$normalizedAuthor"
        } else {
            safeBookUrl()
        }
    }

    private fun ReadRecentVisualSnapshot.sameBook(name: String, author: String?): Boolean {
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return false
        return safeName().trim() == normalizedName &&
            safeAuthor().trim() == author.orEmpty().trim()
    }
}

private fun ReadRecentVisualSnapshot.sanitizedOrNull(): ReadRecentVisualSnapshot? {
    val safeBookUrl = safeBookUrl()
    val safeName = safeName()
    val safeAuthor = safeAuthor()
    if (safeBookUrl.isBlank() && safeName.isBlank()) return null
    return if (bookUrl == safeBookUrl && name == safeName && author == safeAuthor) {
        this
    } else {
        copy(bookUrl = safeBookUrl, name = safeName, author = safeAuthor)
    }
}

private fun ReadRecentVisualSnapshot.safeBookUrl(): String {
    val value: String? = bookUrl
    return value.orEmpty()
}

private fun ReadRecentVisualSnapshot.safeName(): String {
    val value: String? = name
    return value.orEmpty()
}

private fun ReadRecentVisualSnapshot.safeAuthor(): String {
    val value: String? = author
    return value.orEmpty()
}
