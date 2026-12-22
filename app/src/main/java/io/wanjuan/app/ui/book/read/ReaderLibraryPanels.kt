package io.wanjuan.app.ui.book.read

import kotlinx.coroutines.flow.catch
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.ui.book.bookmark.BookmarkDialog
import io.wanjuan.app.ui.book.bookmark.matchesBookmark
import io.wanjuan.app.ui.book.searchContent.ReaderSearchMatches
import io.wanjuan.app.ui.book.searchContent.ContentSearchOptions
import io.wanjuan.app.ui.book.searchContent.ContentSearch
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReaderLibraryPanels(private val host: ReadMenuWorkbench) {
    var tocExpanded = false
        private set
    private var dataJob: Job? = null
    private var query = ""
    private var options: ContentSearchOptions
        get() = ContentSearchOptions.current(ReadBook.book?.bookUrl)
        set(value) = ContentSearchOptions.update(ReadBook.book?.bookUrl, value)
    private var searchResults = emptyList<SearchResult>()
    private var searchMessage = "输入关键词，搜索已缓存的章节"
    private var searchOrigin: Triple<String, Int, Int>? = null
    private var chapters = emptyList<BookChapter>()
    private var cachedChapters = emptySet<Int>()
    private val downloadingChapters = mutableSetOf<Int>()
    private var chapterCount: TextView? = null
    private var bookmarkJob: Job? = null
    private var bookmarks = emptyList<Bookmark>()
    private var showBookmarks = false
    fun showBookmarkList() {
        showBookmarks = true
        host.refresh()
    }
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
        bookmarkJob?.cancel()
        bookmarkJob = null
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
            header.addView(icon(R.drawable.ic_lucide_search, if (showBookmarks) context.getString(R.string.mark_search) else "查找章节") {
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
        val onLongClick: (() -> Unit)? = null,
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
            holder.title.setTextColor(if (entry.selected) palette.selectedText else palette.text)
            holder.detail.text = entry.detail; holder.detail.isVisible = entry.detail.isNotEmpty()
            holder.detail.setTextColor(if (entry.selected) palette.selectedText else palette.secondary)
            holder.root.background = if (entry.selected) rounded(palette.selected, Ui.RADIUS_CONTROL) else null
            holder.download?.apply {
                setColorFilter(if (entry.selected) palette.selectedText else palette.secondary)
                isVisible = entry.download != null
                setOnClickListener(null)
                entry.download?.let { chapter -> setOnClickListener { cacheChapter(chapter) } }
            }
            holder.root.setOnClickListener { entry.onClick() }
            holder.root.setOnLongClickListener(null)
            holder.root.isLongClickable = false
            entry.onLongClick?.let { edit -> holder.root.setOnLongClickListener { edit(); true } }
        }
    }

    fun buildSearch(body: LinearLayout): Unit = with(host) {
        val previous = searchResults.firstOrNull()
        if (previous != null && (previous.isRegex != options.regex || previous.original != options.original ||
                    previous.range != ContentSearchRange.saved(context))) {
            searchResults = emptyList()
            searchMessage = "搜索条件已更改，请重新搜索"
        }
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
        fun filter(label: String, checked: Boolean, toggle: () -> Unit) {
            filters.addView(text(if (checked) "✓ $label" else label, Ui.TEXT_CAPTION,
                if (checked) palette.selectedText else palette.secondary).apply {
                isSelected = checked
                gravity = Gravity.CENTER
                if (checked) background = rounded(palette.selected, 10)
                minHeight = dp(Ui.CONTROL_NORMAL)
                setOnClickListener { toggle(); startSearch() }
            }, LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        }
        filter("正则表达式", options.regex) { options = options.copy(regex = !options.regex) }
        filter("搜索原文", options.original) { options = options.copy(original = !options.original) }
        val ranges = ContentSearchRange.entries
        filters.addView(disclosureText(context.getString(ContentSearchRange.saved(context).label), Ui.TEXT_CAPTION, dropdown = true).apply {
            setOnClickListener { choose("搜索范围", ranges.map { context.getString(it.label) }) { index ->
                ranges[index].remember(context)
                if (query.isBlank()) refresh() else startSearch()
            } }
        })
        body.addView(filters)
        searchCount = text(searchMessage, Ui.TEXT_CAPTION, palette.secondary).apply {
            if (searchResults.size >= ReaderSearchMatches.PREVIEW_LIMIT) {
                text = "$searchMessage · 查看全部"
                setTextColor(palette.accentText)
                setOnClickListener {
                    if (searchResults.isNotEmpty()) {
                        dismissMenu { (callbacks as? ReadBookActivity)?.openSearchActivity(query.trim()) }
                    }
                }
            }
        }
        body.addView(searchCount, LayoutParams(-1, dp(36)))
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
        val search = try {
            ContentSearch(term, options, ContentSearchRange.saved(context), ReadBook.durChapterIndex, ReadBook.durChapterPos)
        } catch (_: IllegalArgumentException) {
            searchResults = emptyList()
            searchMessage = context.getString(R.string.expression_invalid)
            refresh()
            return
        }
        if (searchOrigin == null) searchOrigin = Triple(book.bookUrl, ReadBook.durChapterIndex, ReadBook.durChapterPos)
        searchResults = emptyList()
        searchMessage = "正在搜索已缓存的章节…"
        refresh()
        dataJob = scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val result = arrayListOf<SearchResult>()
                    search.scan(book, ReaderSearchMatches.PREVIEW_LIMIT) { result.addAll(it) }
                    result.toList()
                }
            }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                searchResults = it
                searchMessage = if (it.isEmpty()) "已缓存章节中未找到匹配内容" else "${if (it.size >= ReaderSearchMatches.PREVIEW_LIMIT) "前 " else ""}${it.size} 处匹配 · ${it.map { result -> result.chapterIndex }.distinct().size} 章"
                if (page == Page.SEARCH) refresh()
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) { searchMessage = "搜索失败，可重试：${it.localizedMessage.orEmpty()}"; searchCount?.text = searchMessage } }
        }
    }

    private fun renderSearchResults(): Unit = with(host) {
        listAdapter?.entries = searchResults.mapIndexed { index, result ->
            val value = SpannableString(result.resultText)
            val start = result.queryIndexInResult.coerceIn(0, value.length)
            val length = result.matchLength
            val end = (start + length).coerceAtMost(value.length)
            if (end > start) {
                value.setSpan(ForegroundColorSpan(palette.selectedText), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                value.setSpan(BackgroundColorSpan(palette.selected), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            Entry(result.chapterTitle, value, result.chapterIndex == ReadBook.durChapterIndex) { callbacks.openInlineSearchResult(result, searchResults, index) }
        }
    }

    fun buildToc(body: LinearLayout): Unit = with(host) {
        if (showChapterSearch) {
            val filter = input(if (showBookmarks) context.getString(R.string.mark_search) else "查找章节名称或序号", chapterQuery)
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
        bookmarkJob?.cancel()
        bookmarkJob = scope.launch {
            appDb.bookmarkDao.flowByBook(book.name, book.author)
                .catch { context.toastOnUi(it.localizedMessage.orEmpty()) }
                .collect { rows ->
                    if (ReadBook.book?.bookUrl != book.bookUrl || page != Page.TOC) return@collect
                    bookmarks = rows
                    if (showBookmarks) renderChapters()
                }
        }
        dataJob = scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val values = appDb.bookChapterDao.getChapterList(book.bookUrl)
                values to values.filter { !it.isVolume && BookHelp.hasContent(book, it) }.map { it.index }.toSet()
            } }.onSuccess {
                if (ReadBook.book?.bookUrl != book.bookUrl) return@onSuccess
                chapters = it.first; cachedChapters = it.second
                if (page == Page.TOC) {
                    if (locateChapterAfterLoad) {
                        locateChapterAfterLoad = false
                        if (showChapterSearch || showBookmarks) renderChapters() else locateCurrentChapter()
                    } else renderChapters()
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

    fun refreshChapterRows() {
        if (!showChapterSearch) renderChapters()
    }

    private fun renderChapters(): Unit = with(host) {
        val matches = if (showBookmarks) bookmarks.filter { it.matchesBookmark(chapterQuery) } else emptyList()
        chapterCount?.text = when {
            showBookmarks && bookmarks.isEmpty() -> context.getString(R.string.read_menu_bookmark_empty)
            showBookmarks -> context.getString(R.string.mark_count, matches.size, bookmarks.size)
            else -> "共 ${chapters.count { !it.isVolume }} 章 · 已缓存 ${cachedChapters.size} 章"
        }
        listAdapter?.entries = if (showBookmarks) {
            matches.mapIndexed { index, bookmark ->
                val snippet = listOf(bookmark.bookText, bookmark.content).filter { it.isNotBlank() }.joinToString("\n")
                Entry(bookmark.chapterName, snippet, onLongClick = {
                    (callbacks as? ReadBookActivity)?.showDialogFragment(BookmarkDialog(bookmark, index))
                }) { dismissMenu { ReadBook.openChapter(bookmark.chapterIndex, bookmark.chapterPos) } }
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
