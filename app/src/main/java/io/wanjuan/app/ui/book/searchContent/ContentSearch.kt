package io.wanjuan.app.ui.book.searchContent

import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.ContentProcessor
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.ChineseUtils
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The two search surfaces share options only for the current book. */
internal data class ContentSearchOptions(val regex: Boolean = false, val original: Boolean = false) {
    companion object {
        private var bookUrl: String? = null
        private var options = ContentSearchOptions()

        fun current(url: String?): ContentSearchOptions {
            if (bookUrl != url) {
                bookUrl = url
                options = ContentSearchOptions()
            }
            return options
        }

        fun update(url: String?, value: ContentSearchOptions) {
            bookUrl = url
            options = value
        }
    }
}

internal object ReaderSearchMatches {
    const val PREVIEW_LIMIT = 5000

    fun find(
        content: String, query: String, regex: Regex? = null, limit: Int = PREVIEW_LIMIT
    ): Sequence<IntRange> = sequence {
        if (query.isEmpty()) return@sequence
        if (regex != null) {
            regex.findAll(content).filter { it.value.isNotEmpty() }.take(limit).forEach { yield(it.range) }
        } else {
            var start = 0
            repeat(limit) {
                val index = content.indexOf(query, start)
                if (index < 0) return@sequence
                yield(index until index + query.length)
                start = index + query.length
            }
        }
    }

    // Apply the limit after filtering. For backward search retain the nearest hits.
    suspend fun positions(
        content: String, query: String, regex: Regex?, range: ContentSearchRange,
        chapter: Int, current: Int, offset: Int, limit: Int
    ): List<IndexedValue<IntRange>> {
        if (limit <= 0) return emptyList()
        val matches = ArrayDeque<IndexedValue<IntRange>>()
        val backwards = range == ContentSearchRange.BEFORE
        for (hit in find(content, query, regex, Int.MAX_VALUE).withIndex()) {
            currentCoroutineContext().ensureActive()
            if (!range.includes(chapter, current, hit.value.first, offset)) {
                if (backwards) break
                continue
            }
            matches.addLast(hit)
            if (matches.size > limit) matches.removeFirst()
            if (!backwards && matches.size == limit) break
        }
        return if (backwards) matches.asReversed() else matches
    }
}

internal class ContentSearch(
    private val query: String,
    private val options: ContentSearchOptions,
    private val range: ContentSearchRange,
    private val current: Int,
    private val offset: Int
) {
    private val pattern = if (options.regex) Regex(query) else null

    suspend fun scan(book: Book, limit: Int = Int.MAX_VALUE, onChapter: suspend (List<SearchResult>) -> Unit) {
        val processor = ContentProcessor.get(book.name, book.origin)
        val useReplace = !options.original && book.getUseReplaceRule()
        var count = 0
        val chapters = range.chapters(appDb.bookChapterDao.getChapterList(book.bookUrl), current)
        for (chapter in chapters) {
            currentCoroutineContext().ensureActive()
            val raw = BookHelp.getContent(book, chapter) ?: continue
            chapter.title = when (AppConfig.chineseConverterType) {
                1 -> ChineseUtils.t2s(chapter.title)
                2 -> ChineseUtils.s2t(chapter.title)
                else -> chapter.title
            }
            val text = processor.getContent(book, chapter, raw, useReplace = useReplace).toString()
            val hits = ReaderSearchMatches.positions(text, query, pattern, range, chapter.index, current, offset, limit - count)
            if (hits.isEmpty()) continue
            onChapter(hits.map { (ordinal, hit) ->
                currentCoroutineContext().ensureActive()
                val start = (hit.first - 35).coerceAtLeast(0)
                val end = (hit.last + 71).coerceAtMost(text.length)
                SearchResult(
                    resultCount = count++, resultCountWithinChapter = ordinal,
                    resultText = text.substring(start, end), chapterTitle = chapter.title,
                    query = query, chapterIndex = chapter.index, queryIndexInResult = hit.first - start,
                    queryIndexInChapter = hit.first, isRegex = options.regex,
                    matchLength = hit.last - hit.first + 1, original = options.original, range = range
                )
            })
            if (count >= limit) break
        }
    }
}
