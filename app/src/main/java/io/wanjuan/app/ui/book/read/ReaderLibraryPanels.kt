package io.wanjuan.app.ui.book.read

import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.ContentProcessor
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.book.searchContent.ContentSearchRange
import io.wanjuan.app.ui.book.searchContent.SearchResult
import io.wanjuan.app.ui.widget.recycler.scroller.FastScrollRecyclerView
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReaderLibraryPanels(private val host: ReadMenuWorkbench) {
    var tocExpanded = false
        private set
    private var dataJob: Job? = null
    private var query = ""
    private var regexSearch = false
    private var searchResults = emptyList<SearchResult>()
    private var searchMessage = "输入关键词，搜索已缓存的章节"
    private var searchOrigin: Triple<String, Int, Int>? = null
    private var chapters = emptyList<BookChapter>()
    private var cachedChapters = emptySet<Int>()
    private val downloadingChapters = mutableSetOf<Int>()
    private var chapterCount: TextView? = null
    private var bookmarks = emptyList<Bookmark>()
    private var showBookmarks = false
    private var chapterQuery = ""
    private var reverseChapters = false
    private var showChapterSearch = false
    private val collapsedVolumes = mutableSetOf<Int>()
    private var locateChapterAfterLoad = false
    private var list: RecyclerView? = null
    private var listAdapter: RowsAdapter? = null
    private var searchCount: TextView? = null

    fun enter(next: Page, bookChanged: Boolean) {
        dataJob?.cancel()
        dataJob = null
        locateChapterAfterLoad = next == Page.TOC
        if (next == Page.TOC) {
            tocExpanded = false
            showChapterSearch = false
            showBookmarks = false
            chapterQuery = ""
        }
        if (bookChanged) {
            query = ""
            searchResults = emptyList()
            searchOrigin = null
            chapters = emptyList()
            cachedChapters = emptySet()
            downloadingChapters.clear()
            collapsedVolumes.clear()
            bookmarks = emptyList()
            searchMessage = "输入关键词，搜索已缓存的章节"
        }
    }

    fun clearViews() {
        list = null
        listAdapter = null
        chapterCount = null
        searchCount = null
    }

    fun buildTocHeader(header: LinearLayout) = with(host) {
            listOf("目录", "书签").forEachIndexed { index, name ->
                val selected = showBookmarks == (index == 1)
                header.addView(text(name, Ui.TEXT_TITLE, if (selected) palette.accentText else palette.secondary, selected).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { showBookmarks = index == 1; refresh() }
                }, LayoutParams(dp(58), dp(Ui.CONTROL_NORMAL)))
            }
            header.addView(View(context), LayoutParams(0, 1, 1f))
            header.addView(icon(R.drawable.ic_lucide_search, "查找章节") {
                showChapterSearch = !showChapterSearch
                if (!showChapterSearch) {
                    hideKeyboard()
                    chapterQuery = ""
                }
                refresh()
            }, LayoutParams(dp(44), dp(44)))
            header.addView(icon(if (tocExpanded) R.drawable.ic_lucide_chevron_down else R.drawable.ic_lucide_chevron_up,
                if (tocExpanded) "还原目录高度" else "展开目录") {
                val position = (list?.layoutManager as? LinearLayoutManager)?.findFirstVisibleItemPosition()
                tocExpanded = !tocExpanded
                refresh()
                if (position != null && position >= 0) list?.scrollToPosition(position)
            }, LayoutParams(dp(44), dp(44)))
    }

    private fun createList(parent: LinearLayout): Unit = with(host) {
        val adapter = RowsAdapter()
        val recycler = if (page == Page.TOC) {
            FastScrollRecyclerView(context).apply {
                id = View.generateViewId()
                setFastScrollEnabled(true)
                setHideScrollbar(true)
                setHandleColor(palette.accentText)
                setBubbleVisible(false)
            }
        } else RecyclerView(context)
        recycler.layoutManager = LinearLayoutManager(context)
        recycler.adapter = adapter
        recycler.itemAnimator = null
        // Keep the fast scroller inside the list bounds when the sheet is resized.
        val container = FrameLayout(context)
        container.addView(recycler, FrameLayout.LayoutParams(-1, -1))
        parent.addView(container, LayoutParams(-1, 0, 1f))
        list = recycler
        listAdapter = adapter
    }

    private data class Entry(
        val title: String,
        val detail: CharSequence = "",
        val selected: Boolean = false,
        val download: BookChapter? = null,
        val onClick: () -> Unit
    )
    private inner class RowsAdapter : RecyclerView.Adapter<RowsAdapter.Holder>() {
        var entries = emptyList<Entry>()
            set(value) { field = value; notifyDataSetChanged() }
        inner class Holder(
            val root: LinearLayout, val title: TextView, val detail: TextView, val download: ImageView?
        ) : RecyclerView.ViewHolder(root)
        override fun getItemCount() = entries.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = with(host) {
            val compact = page == Page.TOC && !showBookmarks
            val root = (if (compact) row() else column()).apply {
                setPadding(dp(10), dp(if (compact) 8 else 13), dp(10), dp(if (compact) 8 else 13))
                minimumHeight = dp(46)
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            val title = text("", Ui.TEXT_BODY)
            val detail = text("", Ui.TEXT_CAPTION, palette.secondary).apply {
                setLineSpacing(dp(if (compact) 0 else 4).toFloat(), 1.1f)
                setPadding(if (compact) dp(8) else 0, dp(if (compact) 0 else 8), 0, 0)
            }
            root.addView(title, if (compact) LayoutParams(0, -2, 1f) else LayoutParams(-1, -2))
            root.addView(detail)
            val download = if (compact && !ReadBook.isLocalBook) {
                icon(R.drawable.ic_lucide_download, context.getString(R.string.read_menu_download_chapter))
                    .also { root.addView(it, LayoutParams(dp(40), dp(40))) }
            } else null
            return Holder(root, title, detail, download)
        }
        override fun onBindViewHolder(holder: Holder, position: Int): Unit = with(host) {
            val entry = entries[position]
            holder.title.text = entry.title
            holder.title.setTextColor(if (entry.selected) palette.accentText else palette.text)
            holder.detail.text = entry.detail; holder.detail.isVisible = entry.detail.isNotEmpty()
            holder.detail.setTextColor(if (entry.selected) palette.accentText else palette.secondary)
            holder.root.background = if (entry.selected) rounded(palette.selected, Ui.RADIUS_CONTROL) else null
            holder.download?.apply {
                isVisible = entry.download != null
                setOnClickListener(null)
                entry.download?.let { chapter -> setOnClickListener { cacheChapter(chapter) } }
            }
            holder.root.setOnClickListener { entry.onClick() }
        }
    }

    fun buildSearch(body: LinearLayout): Unit = with(host) {
        val field = input("搜索已缓存的章节", query).apply { imeOptions = EditorInfo.IME_ACTION_SEARCH }
        val searchLine = row()
        searchLine.addView(field, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        searchLine.addView(icon(R.drawable.ic_lucide_search, "开始搜索", palette.accentText) { query = field.text.toString(); startSearch() }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        body.addView(searchLine)
        field.setOnEditorActionListener { _, actionId, _ -> if (actionId == EditorInfo.IME_ACTION_SEARCH) { query = field.text.toString(); startSearch(); true } else false }
        field.doAfterTextChanged {
            query = it?.toString().orEmpty()
            dataJob?.cancel()
            searchResults = emptyList()
            searchMessage = "点击搜索或键盘搜索键查看结果"
            searchCount?.text = searchMessage
            renderSearchResults()
        }
        val filters = row()
        filters.addView(text(if (regexSearch) "✓ 正则表达式" else "正则表达式", Ui.TEXT_CAPTION, palette.secondary).apply { minHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { regexSearch = !regexSearch; startSearch() } }, LayoutParams(0, -2, 1f))
        val ranges = ContentSearchRange.entries
        filters.addView(disclosureText(context.getString(ContentSearchRange.saved(context).label), Ui.TEXT_CAPTION, dropdown = true).apply {
            setOnClickListener { choose("搜索范围", ranges.map { context.getString(it.label) }) { index ->
                ranges[index].remember(context)
                if (query.isBlank()) refresh() else startSearch()
            } }
        })
        body.addView(filters)
        searchCount = text(searchMessage, Ui.TEXT_CAPTION, palette.secondary)
        body.addView(searchCount, LayoutParams(-1, dp(31)))
        createList(body)
        renderSearchResults()
        if (searchOrigin?.first == ReadBook.book?.bookUrl) button(body, "返回搜索前的阅读位置") {
            searchOrigin?.let { origin -> dismissMenu { callbacks.returnFromInlineSearch(origin.second, origin.third) } }
        }
    }

    private fun startSearch(): Unit = with(host) {
        hideKeyboard()
        val book = ReadBook.book ?: return
        dataJob?.cancel()
        val term = query.trim()
        if (term.isEmpty()) { searchResults = emptyList(); searchMessage = "输入关键词，搜索已缓存的章节"; refresh(); return }
        val expression = runCatching { if (regexSearch) Regex(term) else null }.getOrElse { searchResults = emptyList(); searchMessage = "正则表达式无效：${it.message}"; refresh(); return }
        if (searchOrigin == null) searchOrigin = Triple(book.bookUrl, ReadBook.durChapterIndex, ReadBook.durChapterPos)
        val chapterIndex = ReadBook.durChapterIndex
        val range = ContentSearchRange.saved(context)
        val offset = ReadBook.durChapterPos
        val regex = regexSearch
        dataJob?.cancel()
        searchResults = emptyList(); searchMessage = "正在搜索已缓存的章节…"; refresh()
        dataJob = scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val result = arrayListOf<SearchResult>()
                    val processor = ContentProcessor.get(book.name, book.origin)
                    range.chapters(appDb.bookChapterDao.getChapterList(book.bookUrl), chapterIndex).forEach { chapter ->
                        ensureActive()
                        if (chapter.isVolume || !BookHelp.hasContent(book, chapter)) return@forEach
                        val raw = BookHelp.getContent(book, chapter) ?: return@forEach
                        val value = processor.getContent(book, chapter, raw, useReplace = book.getUseReplaceRule()).toString()
                        val matches = ReaderSearchMatches.find(value, term, expression).withIndex().toList()
                        val sorted = if (range == ContentSearchRange.BEFORE) matches.asReversed() else matches
                        sorted.forEach matchLoop@{ (localIndex, match) ->
                            if (!range.includes(chapter.index, chapterIndex, match.first, offset)) return@matchLoop
                            ensureActive()
                            if (result.size < 5000) {
                                val start = (match.first - 35).coerceAtLeast(0)
                                val end = (match.last + 71).coerceAtMost(value.length)
                                result.add(SearchResult(resultCount = result.size, resultCountWithinChapter = localIndex, resultText = value.substring(start, end).replace('\n', ' '), chapterTitle = chapter.title, query = term, chapterIndex = chapter.index, queryIndexInResult = match.first - start, queryIndexInChapter = match.first, isRegex = regex))
                            }
                        }
                    }
                    result.toList()
                }
            }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                searchResults = it
                searchMessage = if (it.isEmpty()) "已缓存章节中未找到匹配内容" else "${if (it.size >= 5000) "前 " else ""}${it.size} 处匹配 · ${it.map { result -> result.chapterIndex }.distinct().size} 章"
                if (page == Page.SEARCH) refresh()
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) { searchMessage = "搜索失败，可重试：${it.localizedMessage.orEmpty()}"; searchCount?.text = searchMessage } }
        }
    }

    private fun renderSearchResults(): Unit = with(host) {
        listAdapter?.entries = searchResults.mapIndexed { index, result ->
            val value = SpannableString(result.resultText)
            val start = result.queryIndexInResult.coerceIn(0, value.length)
            val length = if (result.isRegex) runCatching { Regex(result.query).find(value, start)?.value?.length ?: 0 }.getOrDefault(0) else result.query.length
            val end = (start + length).coerceAtMost(value.length)
            if (end > start) {
                value.setSpan(ForegroundColorSpan(palette.accentText), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                value.setSpan(BackgroundColorSpan(palette.selected), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            Entry(result.chapterTitle, value, result.chapterIndex == ReadBook.durChapterIndex) { callbacks.openInlineSearchResult(result, searchResults, index) }
        }
    }

    fun buildToc(body: LinearLayout): Unit = with(host) {
        if (showChapterSearch) {
            val filter = input("查找章节名称或序号", chapterQuery)
            body.addView(filter, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
            filter.setSelection(filter.length())
            filter.doAfterTextChanged { chapterQuery = it?.toString().orEmpty(); renderChapters() }
        }
        val meta = row()
        chapterCount = text("", Ui.TEXT_CAPTION, palette.secondary).also {
            meta.addView(it, LayoutParams(0, dp(40), 1f))
        }
        if (!showBookmarks) meta.addView(disclosureText(if (reverseChapters) "倒序" else "正序", Ui.TEXT_CAPTION, dropdown = true).apply {
            setOnClickListener {
                reverseChapters = !reverseChapters
                renderChapters()
                list?.scrollToPosition(0)
                text = if (reverseChapters) "倒序" else "正序"
            }
        })
        body.addView(meta)
        createList(body)
        val tools = row()
        tools.addView(text("定位当前", Ui.TEXT_BODY, palette.accentText).apply {
            setOnClickListener { locateCurrentChapter() }
        }, LayoutParams(0, dp(46), 1f))
        tools.addView(icon(R.drawable.ic_lucide_more_horizontal, "打开完整目录和书签") {
            dismissMenu { callbacks.openChapterList() }
        }, LayoutParams(dp(44), dp(46)))
        val offerCache = !showBookmarks && !ReadBook.isLocalBook
        tools.addView(text(if (offerCache) "批量缓存" else "添加书签").apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setOnClickListener {
                val reader = callbacks as? ReadBookActivity ?: return@setOnClickListener
                if (offerCache) reader.showDownloadDialog() else reader.addBookmark()
            }
        }, LayoutParams(0, dp(46), 1f))
        body.addView(tools)
        renderChapters()
    }

    private fun locateCurrentChapter(): Unit = with(host) {
        hideKeyboard()
        showBookmarks = false
        showChapterSearch = false
        chapterQuery = ""
        collapsedVolumes.clear()
        refresh()
        val values = if (reverseChapters) chapters.reversed() else chapters
        val target = values.indexOfFirst { it.index == ReadBook.durChapterIndex }
        if (target >= 0) (list?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(target, dp(46))
    }

    fun loadChapters(): Unit = with(host) {
        val book = ReadBook.book ?: return
        dataJob = scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val values = appDb.bookChapterDao.getChapterList(book.bookUrl)
                Triple(values, values.filter { !it.isVolume && BookHelp.hasContent(book, it) }.map { it.index }.toSet(), appDb.bookmarkDao.getByBook(book.name, book.author))
            } }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                chapters = it.first; cachedChapters = it.second; bookmarks = it.third
                if (page == Page.TOC) {
                    if (locateChapterAfterLoad) {
                        locateChapterAfterLoad = false
                        if (showChapterSearch || showBookmarks) refresh() else locateCurrentChapter()
                    } else refresh()
                }
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) context.toastOnUi("目录加载失败，请重试") }
        }
    }

    private fun cacheChapter(chapter: BookChapter): Unit = with(host) {
        val book = ReadBook.book ?: return
        val index = chapter.index
        if (book.bookUrl != chapter.bookUrl || index in cachedChapters || !downloadingChapters.add(index)) return
        renderChapters()
        scope.launch {
            try {
                ReadBook.loadContentAwait(index, upContent = false)
                val cached = withContext(Dispatchers.IO) { BookHelp.hasContent(book, chapter) }
                if (cached && currentBookUrl == book.bookUrl) cachedChapters = cachedChapters + index
            } finally {
                if (currentBookUrl == book.bookUrl) {
                    downloadingChapters.remove(index)
                    if (page == Page.TOC && isAttachedToWindow) renderChapters()
                }
            }
        }
    }

    private fun renderChapters(): Unit = with(host) {
        chapterCount?.text = when {
            showBookmarks && bookmarks.isEmpty() -> context.getString(R.string.read_menu_bookmark_empty)
            showBookmarks -> "共 ${bookmarks.size} 个书签"
            else -> "共 ${chapters.count { !it.isVolume }} 章 · 已缓存 ${cachedChapters.size} 章"
        }
        listAdapter?.entries = if (showBookmarks) {
            bookmarks.filter { chapterQuery.isBlank() || it.chapterName.contains(chapterQuery, true) }.map { bookmark ->
                Entry(bookmark.chapterName, bookmark.bookText) { dismissMenu { ReadBook.openChapter(bookmark.chapterIndex, bookmark.chapterPos) } }
            }
        } else {
            var folded = false
            val values = chapters.filter { chapter ->
                if (chapter.isVolume) folded = chapter.index in collapsedVolumes
                if (chapterQuery.isBlank()) chapter.isVolume || !folded
                else chapter.title.contains(chapterQuery, true) || (chapter.index + 1).toString() == chapterQuery
            }
            (if (reverseChapters) values.reversed() else values).map { chapter ->
                val current = chapter.index == ReadBook.durChapterIndex
                if (chapter.isVolume) Entry(chapter.title, if (chapter.index in collapsedVolumes) "展开" else "收起") {
                    if (!collapsedVolumes.add(chapter.index)) collapsedVolumes.remove(chapter.index)
                    renderChapters()
                } else {
                    val cached = chapter.index in cachedChapters
                    val downloading = chapter.index in downloadingChapters
                    val status = when {
                        downloading -> context.getString(R.string.downloading)
                        current -> "正在阅读"
                        cached -> "已缓存"
                        else -> "未缓存"
                    }
                    val download = chapter.takeUnless { ReadBook.isLocalBook || cached || downloading }
                    Entry(chapterRowTitle(chapter), status, current, download) {
                        dismissMenu { callbacks.skipToChapter(chapter.index) }
                    }
                }
            }
        }
    }

    private fun chapterRowTitle(chapter: BookChapter): String = with(host) {
        val ordinal = chapter.index + 1
        val title = chapter.title.trim()
        val prefix = context.getString(R.string.reader_chapter_number, ordinal)
        return if (title.startsWith(prefix) || title.startsWith(prefix.replace(" ", ""))) title
        else "$ordinal  $title"
    }

}

internal object ReaderSearchMatches {
    fun find(content: String, query: String, regex: Regex? = null): Sequence<IntRange> = sequence {
        if (query.isEmpty()) return@sequence
        if (regex != null) {
            regex.findAll(content).filter { it.value.isNotEmpty() }.take(5000).forEach { yield(it.range) }
        } else {
            var start = 0
            var count = 0
            while (start < content.length && count < 5000) {
                val index = content.indexOf(query, start)
                if (index < 0) break
                yield(index until index + query.length)
                start = index + query.length
                count++
            }
        }
    }
}
