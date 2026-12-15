package io.wanjuan.app.model.webBook

import io.wanjuan.app.constant.AppConst
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.data.entities.SearchBook
import io.wanjuan.app.exception.NoStackTraceException
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.search.SearchScope
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.mapParallelSafe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import splitties.init.appCtx
import java.util.concurrent.Executors
import kotlin.math.min

class SearchModel(private val scope: CoroutineScope, private val callBack: CallBack) {
    val threadCount = AppConfig.threadCount
    private var searchPool: ExecutorCoroutineDispatcher? = null
    private var mSearchId = 0L
    private var searchPage = 1
    private var searchKey: String = ""
    private var bookSourceParts = emptyList<BookSourcePart>()
    private var searchBooks: List<SearchBook> = emptyList()
    @Volatile private var resultIndex = SearchResultIndex()
    private var searchJob: Job? = null
    private var workingState = MutableStateFlow(true)


    private fun initSearchPool() {
        searchPool?.close()
        searchPool = Executors
            .newFixedThreadPool(min(threadCount, AppConst.MAX_THREAD)).asCoroutineDispatcher()
    }

    fun search(searchId: Long, key: String) {
        if (searchId != mSearchId) {
            if (key.isEmpty()) {
                return
            }
            searchKey = key
            if (mSearchId != 0L) {
                close()
            }
            searchBooks = emptyList()
            resultIndex = SearchResultIndex()
            val selected = callBack.getSearchScope()
            val requested = selected.toString()
            bookSourceParts = selected.getBookSourceParts()
            if (bookSourceParts.isEmpty()) {
                callBack.onSearchSourcesReset(emptyList())
                if (requested.isEmpty()) callBack.onSearchCancel(NoStackTraceException("启用书源为空"))
                else callBack.onScopeUnavailable(requested)
                return
            }
            mSearchId = searchId
            searchPage = 1
            initSearchPool()
        } else {
            searchPage++
        }
        startSearch()
    }

    private fun startSearch() {
        val precision = appCtx.getPrefBoolean(PreferKey.precisionSearch)
        val matchKey = searchKey
            .let {
                if (it.length >= 2 && it[0].isLetter() && (it[1] == ':' || it[1] == '：')) {
                    it.substring(2)
                } else {
                    it
                }
            }
            .substringBeforeLast("@")
            .trim()
        var hasMore = false
        callBack.onSearchSourcesReset(bookSourceParts)
        searchJob = scope.launch(searchPool!!) {
            flow {
                for (bs in bookSourceParts) {
                    emit(bs)
                    workingState.first { it }
                }
            }.onStart {
                callBack.onSearchStart()
            }.mapParallelSafe(threadCount) { sourcePart ->
                searchSource(sourcePart, precision, matchKey)
            }.onEach { items ->
                if (items.isEmpty()) {
                    // The WebSocket client also observes empty source responses.
                    callBack.onSearchSuccess(searchBooks)
                    return@onEach
                }
                for (book in items) {
                    book.releaseHtmlData()
                }
                hasMore = true
                appDb.searchBookDao.insert(*items.toTypedArray())
                mergeItems(items, precision, matchKey)
                currentCoroutineContext().ensureActive()
                callBack.onSearchSuccess(searchBooks)
            }.onCompletion {
                if (it == null) callBack.onSearchFinish(searchBooks.isEmpty(), hasMore)
            }.catch {
                AppLog.put("书源搜索出错\n${it.localizedMessage}", it)
            }.collect()
        }
    }

    private suspend fun searchSource(
        sourcePart: BookSourcePart,
        precision: Boolean,
        matchKey: String
    ): ArrayList<SearchBook> {
        val source = sourcePart.getBookSource()
        if (source == null) {
            val throwable = NoStackTraceException("书源不存在")
            callBack.onSearchSourceFailed(sourcePart, throwable)
            return arrayListOf()
        }
        return kotlin.runCatching {
            withTimeout(30000L) {
                WebBook.searchBookAwait(
                    source, searchKey, searchPage,
                    filter = { name, author, kind ->
                        !precision || name.contains(matchKey) ||
                                author.contains(matchKey) ||
                                kind?.contains(matchKey) == true
                    })
            }
        }.onSuccess { items ->
            currentCoroutineContext().ensureActive()
            if (items.isEmpty()) {
                callBack.onSearchSourceEmpty(sourcePart)
            } else {
                callBack.onSearchSourceFound(sourcePart, items.size)
            }
        }.getOrElse { throwable ->
            currentCoroutineContext().ensureActive()
            AppLog.put("${sourcePart.bookSourceName}涔︽簮鎼滅储鍑洪敊\n${throwable.localizedMessage}", throwable)
            callBack.onSearchSourceFailed(sourcePart, throwable)
            arrayListOf()
        }
    }

    private suspend fun mergeItems(items: List<SearchBook>, precision: Boolean, matchKey: String) {
        val index = resultIndex
        val merged = index.merge(items, precision, matchKey)
        currentCoroutineContext().ensureActive()
        if (index === resultIndex) searchBooks = merged
    }

    fun pause() {
        workingState.value = false
    }

    fun resume() {
        workingState.value = true
    }

    fun cancelSearch() {
        close()
        callBack.onSearchCancel()
    }

    fun close() {
        searchJob?.cancel()
        searchPool?.close()
        searchPool = null
        mSearchId = 0L
    }

    interface CallBack {
        fun getSearchScope(): SearchScope
        fun onSearchStart()
        fun onSearchSourcesReset(sources: List<BookSourcePart>)
        fun onSearchSourceFound(source: BookSourcePart, resultCount: Int)
        fun onSearchSourceEmpty(source: BookSourcePart)
        fun onSearchSourceFailed(source: BookSourcePart, error: Throwable)
        fun onSearchSuccess(searchBooks: List<SearchBook>)
        fun onSearchFinish(isEmpty: Boolean, hasMore: Boolean)
        fun onSearchCancel(exception: Throwable? = null)
        fun onScopeUnavailable(requested: String) {
            onSearchCancel(NoStackTraceException("指定范围没有可用书源"))
        }
    }

}

/** Each search owns its index across result pages. Match priority is part of the identity. */
internal class SearchResultIndex {
    private class Group {
        val books = ArrayList<SearchBook>()
        private val byTitle = HashMap<Pair<String, String>, SearchBook>()
        private var reorder = false

        fun add(nBook: SearchBook) {
            val key = nBook.name to nBook.author
            val existing = byTitle[key]
            if (existing == null) {
                byTitle[key] = nBook
                books.add(nBook)
            } else {
                val count = existing.origins.size
                existing.addOrigin(nBook.origin, nBook.bookUrl)
                if (existing.origins.size != count) reorder = true
            }
        }

        fun appendTo(out: ArrayList<SearchBook>) {
            // Stable sorting preserves the previous order when two titles reach the same count.
            if (reorder) {
                books.sortByDescending { it.origins.size }
                reorder = false
            }
            out.addAll(books)
        }
    }

    private val exact = Group()
    private val tags = Group()
    private val partial = Group()
    private val other = Group()

    suspend fun merge(batch: List<SearchBook>, precision: Boolean, matchKey: String): List<SearchBook> {
        val context = currentCoroutineContext()
        for (book in batch) {
            context.ensureActive()
            when {
                book.name == matchKey || book.author == matchKey -> exact.add(book)
                book.kind?.contains(matchKey) == true -> tags.add(book)
                book.name.contains(matchKey) || book.author.contains(matchKey) -> partial.add(book)
                !precision -> other.add(book)
            }
        }
        val result = ArrayList<SearchBook>(exact.books.size + tags.books.size + partial.books.size + other.books.size)
        exact.appendTo(result)
        tags.appendTo(result)
        partial.appendTo(result)
        if (!precision) result.addAll(other.books)
        return result
    }
}
