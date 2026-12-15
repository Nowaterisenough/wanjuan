package io.wanjuan.app.ui.book.bookmark

import io.wanjuan.app.data.entities.Bookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

internal fun Bookmark.matchesBookmark(query: String, acrossBooks: Boolean = false): Boolean {
    if (query.isBlank()) return true
    val key = query.trim()
    return chapterName.contains(key, ignoreCase = true) ||
        bookText.contains(key, ignoreCase = true) || content.contains(key, ignoreCase = true) ||
        (acrossBooks && (bookName.contains(key, ignoreCase = true) || bookAuthor.contains(key, ignoreCase = true)))
}

// Scope the database stream before applying literal, case-insensitive text matching.
internal fun Flow<List<Bookmark>>.filterBookmarks(query: Flow<String>, acrossBooks: Boolean = false) =
    combine(query) { rows, key ->
        if (key.isBlank()) rows else rows.filter { it.matchesBookmark(key, acrossBooks) }
    }
