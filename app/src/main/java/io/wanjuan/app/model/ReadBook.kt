package io.wanjuan.app.model

import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PageAnim.scrollPageAnim
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.ReadRecentBook
import io.wanjuan.app.data.entities.BookProgress
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.ReadRecord
import io.wanjuan.app.help.ReadRecordDailyHelper
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.ContentProcessor
import io.wanjuan.app.help.book.ParagraphRuleProcessor
import io.wanjuan.app.help.book.isEpub
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.book.isLocal
import io.wanjuan.app.help.book.isPdf
import io.wanjuan.app.help.book.isSameNameAuthor
import io.wanjuan.app.help.book.readSimulating
import io.wanjuan.app.help.book.simulatedTotalChapterNum
import io.wanjuan.app.help.book.BookCatalogUpdate
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.coroutine.Coroutine
import io.wanjuan.app.help.globalExecutor
import io.wanjuan.app.model.localBook.TextFile
import io.wanjuan.app.model.webBook.WebBook
import io.wanjuan.app.service.BaseReadAloudService
import io.wanjuan.app.service.CacheBookService
import io.wanjuan.app.sync.SyncManager
import io.wanjuan.app.ui.about.ReadRecordWidgetStore
import io.wanjuan.app.ui.book.read.page.entities.TextChapter
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.ui.book.read.page.provider.LayoutProgressListener
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.stackTraceStr
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min


@Suppress("MemberVisibilityCanBePrivate")
object ReadBook : CoroutineScope by MainScope() {
    @Volatile private var session: ReaderBookSession? = null
    var book: Book?
        get() = session?.book
        set(value) {
            if (value !== session?.book) session = value?.let(::ReaderBookSession)
        }
    var callBack: CallBack? = null
    var inBookshelf = false
    @Volatile internal var progressIndex = ChapterProgressIndex.uniform(0)
        private set

    private fun loadProgressIndex(owner: Book) {
        val initial = ChapterProgressIndex.uniform(chapterSize)
        progressIndex = initial
        launch(IO) {
            val counts = runCatching { appDb.bookChapterDao.progressLengths(owner.bookUrl) }.getOrNull() ?: return@launch
            if (counts.size != initial.count || progressIndex !== initial) return@launch
            val index = ChapterProgressIndex.fromCounts(counts)
            withContext(Main) {
                if (progressIndex === initial && book === owner) {
                    progressIndex = index
                    callBack?.refreshProgress()
                }
            }
        }
    }

    fun progressRatio(chapter: Int, pages: Int, page: Int): Double {
        val current = curTextChapter?.takeIf { it.chapter.index == chapter && it.pageSize == pages }
        val within = when {
            current != null && current.isCompleted && page == pages - 1 && pages > 1 && chapter == chapterSize - 1 -> 1.0
            current != null && current.isCompleted -> {
                val last = current.lastPage
                val length = if (last == null) 0 else last.chapterPosition + last.charSize
                current.getReadLength(page).toDouble() / length.coerceAtLeast(1)
            }
            else -> page.toDouble() / pages.coerceAtLeast(1)
        }
        val map = progressIndex.takeIf { it.count == chapterSize } ?: ChapterProgressIndex.uniform(chapterSize)
        return map.ratio(chapter, within)
    }

    fun seekBook(fraction: Double) {
        if (chapterSize <= 0) return
        val owner = book ?: return
        val map = progressIndex.takeIf { it.count == chapterSize } ?: ChapterProgressIndex.uniform(chapterSize)
        val target = map.locate(fraction)
        fun seek() {
            val text = curTextChapter ?: return
            if (owner !== book || durChapterIndex != target.chapter || text.chapter.index != target.chapter) return
            val end = text.lastPage ?: return
            val offset = ((end.chapterPosition + end.charSize) * target.fraction).toInt()
            skipToPage(text.getPageIndexByCharIndex(offset).coerceIn(0, text.lastIndex))
        }
        if (target.chapter == durChapterIndex && curTextChapter?.isCompleted == true) seek()
        else openChapter(target.chapter, success = ::seek)
    }

    fun markEndOfBook() {
        val current = curTextChapter ?: return
        if (durChapterIndex != chapterSize - 1 || !current.isLastIndex(durPageIndex) ||
            current.lastPage?.isMsgPage != false) return
        book?.config?.readingPosition = ReadingPosition(durChapterIndex, durChapterPos, chapterSize, 1.0, true)
        saveRead(true)
    }

    var chapterSize = 0
    var simulatedChapterSize = 0
    var durChapterIndex = 0
    var durChapterPos = 0
    var isLocalBook = true
    var chapterChanged = false
    var prevTextChapter: TextChapter? = null
    var curTextChapter: TextChapter? = null
    var nextTextChapter: TextChapter? = null
    var bookSource: BookSource? = null
    var msg: String? = null
    private val loadingChapters = arrayListOf<Int>()
    private val chapterLoadingJobs = ConcurrentHashMap<Int, Coroutine<*>>()
    private val chapterLayoutKeys = ConcurrentHashMap<Int, String>()
    @Volatile
    private var paragraphRuleLayoutKey: String = ""
    private var chapterProgressPageBreak: ChapterProgressPageBreak? = null
    private val prevChapterLoadingLock = Mutex()
    private val curChapterLoadingLock = Mutex()
    private val nextChapterLoadingLock = Mutex()
    var readStartTime: Long = System.currentTimeMillis()

    /* 全文搜索结果跳转前的进度记录 */
    var searchOriginProgress: BookProgress? = null

    /* web端阅读进度记录 */
    var webBookProgress: BookProgress? = null

    var preDownloadTask: Job? = null

    private data class ChapterProgressPageBreak(
        val chapterIndex: Int,
        val position: Int
    )
    val downloadedChapters = hashSetOf<Int>()
    val downloadFailChapters = hashMapOf<Int, Int>()
    var contentProcessor: ContentProcessor? = null
    val downloadScope = CoroutineScope(SupervisorJob() + IO)
    val preDownloadSemaphore = Semaphore(2)
    val executor = globalExecutor

    fun markRecentRead(book: Book, readTime: Long = System.currentTimeMillis()) {
        executor.execute {
            kotlin.runCatching {
                book.durChapterTime = readTime
                appDb.bookDao.touchRecentRead(book.bookUrl, readTime)
                appDb.readRecentBookDao.insert(ReadRecentBook(book.bookUrl, readTime))
                ReadRecordWidgetStore.updateRecentSnapshot(book, readTime)
            }.onFailure {
                AppLog.put("更新最近在读出错\n$it", it)
            }
        }
    }

    fun resetData(book: Book) {
        releaseAndCancel()
        ReadBook.book = book
        refreshParagraphRuleLayoutKey()
        chapterSize = appDb.bookChapterDao.getChapterCount(book.bookUrl)
        loadProgressIndex(book)
        simulatedChapterSize = if (book.readSimulating()) {
            book.simulatedTotalChapterNum()
        } else {
            chapterSize
        }
        contentProcessor = ContentProcessor.get(book)
        durChapterIndex = book.durChapterIndex
        durChapterPos = book.durChapterPos
        isLocalBook = book.isLocal
        clearTextChapter()
        callBack?.upContent()
        callBack?.upMenuView()
        callBack?.upPageAnim()
        upWebBook(book)
        searchOriginProgress = null
        webBookProgress = null
        TextFile.clear()
        synchronized(this) {
            loadingChapters.clear()
            chapterLayoutKeys.clear()
            downloadedChapters.clear()
            downloadFailChapters.clear()
        }
    }

    fun upData(book: Book) {
        releaseAndCancel()
        ReadBook.book = book
        refreshParagraphRuleLayoutKey()
        chapterSize = appDb.bookChapterDao.getChapterCount(book.bookUrl)
        loadProgressIndex(book)
        simulatedChapterSize = if (book.readSimulating()) {
            book.simulatedTotalChapterNum()
        } else {
            chapterSize
        }
        if (durChapterIndex != book.durChapterIndex || durChapterPos != book.durChapterPos) {
            durChapterIndex = book.durChapterIndex
            durChapterPos = book.durChapterPos
            clearTextChapter()
        }
        if (curTextChapter?.isCompleted == false) {
            curTextChapter = null
        }
        if (nextTextChapter?.isCompleted == false) {
            nextTextChapter = null
        }
        if (prevTextChapter?.isCompleted == false) {
            prevTextChapter = null
        }
        callBack?.upMenuView()
        upWebBook(book)
        synchronized(this) {
            loadingChapters.clear()
            chapterLayoutKeys.clear()
            downloadedChapters.clear()
            downloadFailChapters.clear()
        }
    }

    fun upWebBook(book: Book) {
        if (book.isLocal) {
            bookSource = null
            if (book.getImageStyle().isNullOrBlank() && (book.isImage || book.isPdf)) {
                book.setImageStyle(Book.imgStyleFull)
            }
        } else {
            appDb.bookSourceDao.getBookSource(book.origin)?.let {
                bookSource = it
                if (book.getImageStyle().isNullOrBlank()) {
                    var imageStyle = it.getContentRule().imageStyle
                    if (imageStyle.isNullOrBlank() && (book.isImage || book.isPdf)) {
                        imageStyle = Book.imgStyleFull
                    }
                    book.setImageStyle(imageStyle)
                    if (imageStyle.equals(Book.imgStyleSingle, true)) {
                        book.setPageAnim(0)
                    }
                }
            } ?: let {
                bookSource = null
            }
        }
    }

    fun upReadBookConfig(book: Book) {
        val oldIndex = ReadBookConfig.styleSelect
        ReadBookConfig.isComic = book.isImage
        if (oldIndex != ReadBookConfig.styleSelect) {
            postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 5))
            if (AppConfig.readBarStyleFollowPage) {
                postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
            }
        }
    }

    fun setProgress(progress: BookProgress) {
        if (progress.durChapterIndex < chapterSize &&
            (durChapterIndex != progress.durChapterIndex
                    || durChapterPos != progress.durChapterPos)
        ) {
            durChapterIndex = progress.durChapterIndex
            durChapterPos = progress.durChapterPos
            saveRead(progressUpdatedAt = progress.durChapterTime)
            clearTextChapter()
            callBack?.upContent()
            loadContent(resetPageOffset = true)
        }
    }

    // 暂时保存打开首个全文搜索结果前的进度
    fun saveSearchOriginProgress() {
        if (searchOriginProgress != null) return // 连续查看搜索结果时保留最初的阅读位置
        searchOriginProgress = book?.let { BookProgress(it) }
    }

    // 恢复打开全文搜索结果前的进度
    fun restoreSearchOriginProgress() {
        searchOriginProgress?.let {
            setProgress(it)
            searchOriginProgress = null
        }
    }

    fun clearTextChapter() {
        clearExpiredChapterLoadingJob(true)
        chapterProgressPageBreak = null
        prevTextChapter = null
        curTextChapter = null
        nextTextChapter = null
        chapterLayoutKeys.clear()
    }

    fun invalidateParagraphRuleLayout() {
        refreshParagraphRuleLayoutKey()
        clearTextChapter()
    }

    fun clearSearchResult() {
        curTextChapter?.clearSearchResult()
        prevTextChapter?.clearSearchResult()
        nextTextChapter?.clearSearchResult()
    }

    fun uploadProgress(
        toast: Boolean = false,
        successAction: (() -> Unit)? = null,
        force: Boolean = false
    ) {
        book?.let { book ->
            launch(IO) {
                if (!SyncManager.bookshelf.pushProgress(book, toast, force)) {
                    return@launch
                }
                ensureActive()
                successAction?.invoke()
            }
        }
    }

    /**
     * 同步阅读进度
     * 手动拉取统一增量日志，并应用其中的阅读进度。
     */
    fun syncProgress(
        newProgressAction: ((progress: BookProgress) -> Unit)? = null,
        syncSuccessAction: (() -> Unit)? = null
    ) {
        if (!AppConfig.webDavObjectSync) return
        val book = book ?: return
        Coroutine.async {
            SyncManager.bookshelf.pullProgress(book)
        }.onError {
            AppLog.put("拉取阅读进度失败", it)
        }.onSuccess { progress ->
            if (progress != null) {
                if (newProgressAction != null) {
                    newProgressAction(progress)
                } else {
                    setProgress(progress)
                    syncSuccessAction?.invoke()
                }
            } else syncSuccessAction?.invoke()
        }
    }

    @Synchronized
    fun upReadTime(forceWidgetUpdate: Boolean = false) {
        val now = System.currentTimeMillis()
        val delta = now - readStartTime
        readStartTime = now
        val current = book ?: return
        if (!AppConfig.enableReadRecord || delta <= 0) return
        val entry = ReadRecord(bookName = current.name, authorKey = ReadRecord.authorKey(current.author),
            readTime = delta, lastRead = now)
        executor.execute { ReadRecordDailyHelper.record(entry, forceWidgetUpdate) }
    }

    fun upMsg(msg: String?) {
        if (ReadBook.msg != msg) {
            ReadBook.msg = msg
            callBack?.upContent()
        }
    }

    fun moveToNextPage(): Boolean {
        var hasNextPage = false
        curTextChapter?.let {
            val nextPagePos = it.getNextPageLength(durChapterPos)
            if (nextPagePos >= 0) {
                hasNextPage = true
                it.getPage(durPageIndex)?.removePageAloudSpan()
                durChapterPos = nextPagePos
                callBack?.cancelSelect()
                callBack?.upContent()
                saveRead(true)
            }
        }
        return hasNextPage
    }

    fun moveToPrevPage(): Boolean {
        var hasPrevPage = false
        curTextChapter?.let {
            val prevPagePos = it.getPrevPageLength(durChapterPos)
            if (prevPagePos >= 0) {
                hasPrevPage = true
                durChapterPos = prevPagePos
                callBack?.upContent()
                saveRead(true)
            }
        }
        return hasPrevPage
    }

    fun moveToNextChapter(upContent: Boolean, upContentInPlace: Boolean = true): Boolean {
        if (durChapterIndex < simulatedChapterSize - 1) {
            chapterProgressPageBreak = null
            durChapterPos = 0
            durChapterIndex++
            clearExpiredChapterLoadingJob()
            prevTextChapter = curTextChapter
            curTextChapter = nextTextChapter
            nextTextChapter = null
            if (curTextChapter == null) {
                AppLog.putDebug("moveToNextChapter-章节未加载,开始加载")
                if (upContentInPlace) callBack?.upContent()
                loadContent(durChapterIndex, upContent, resetPageOffset = false)
            } else if (upContent && upContentInPlace) {
                AppLog.putDebug("moveToNextChapter-章节已加载,刷新视图")
                callBack?.upContent()
            }
            loadContent(durChapterIndex.plus(1), upContent, false)
            saveRead()
            callBack?.upMenuView()
            AppLog.putDebug("moveToNextChapter-curPageChanged()")
            curPageChanged()
            return true
        } else {
            AppLog.putDebug("跳转下一章失败,没有下一章")
            return false
        }
    }

    suspend fun moveToNextChapterAwait(
        upContent: Boolean,
        upContentInPlace: Boolean = true
    ): Boolean {
        if (durChapterIndex < simulatedChapterSize - 1) {
            chapterProgressPageBreak = null
            durChapterPos = 0
            durChapterIndex++
            clearExpiredChapterLoadingJob()
            prevTextChapter = curTextChapter
            curTextChapter = nextTextChapter
            nextTextChapter = null
            if (curTextChapter == null) {
                AppLog.putDebug("moveToNextChapter-章节未加载,开始加载")
                if (upContentInPlace) callBack?.upContentAwait()
                loadContentAwait(durChapterIndex, upContent, resetPageOffset = false)
            } else if (upContent && upContentInPlace) {
                AppLog.putDebug("moveToNextChapter-章节已加载,刷新视图")
                callBack?.upContentAwait()
            }
            loadContent(durChapterIndex.plus(1), upContent, false)
            saveRead()
            callBack?.upMenuView()
            AppLog.putDebug("moveToNextChapter-curPageChanged()")
            curPageChanged()
            return true
        } else {
            AppLog.putDebug("跳转下一章失败,没有下一章")
            return false
        }
    }

    fun moveToPrevChapter(
        upContent: Boolean,
        toLast: Boolean = true,
        upContentInPlace: Boolean = true
    ): Boolean {
        if (durChapterIndex > 0) {
            chapterProgressPageBreak = null
            durChapterPos = if (toLast) prevTextChapter?.lastReadLength ?: Int.MAX_VALUE else 0
            durChapterIndex--
            clearExpiredChapterLoadingJob()
            nextTextChapter = curTextChapter
            curTextChapter = prevTextChapter
            prevTextChapter = null
            if (curTextChapter == null) {
                if (upContentInPlace) callBack?.upContent()
                loadContent(durChapterIndex, upContent, resetPageOffset = false)
            } else if (upContent && upContentInPlace) {
                callBack?.upContent()
            }
            loadContent(durChapterIndex.minus(1), upContent, false)
            saveRead()
            callBack?.upMenuView()
            curPageChanged()
            return true
        } else {
            return false
        }
    }

    fun skipToPage(index: Int, success: (() -> Unit)? = null) {
        durChapterPos = curTextChapter?.getReadLength(index) ?: index
        callBack?.upContent {
            success?.invoke()
        }
        curPageChanged()
        saveRead(true)
    }

    fun commitChapterProgressPosition(position: Int, success: (() -> Unit)? = null) {
        val textChapter = curTextChapter ?: return
        val chapterEndPosition = textChapter.lastPage?.let { page ->
            page.chapterPosition + page.charSize
        } ?: textChapter.lastReadLength
        val targetPosition = position.coerceIn(0, chapterEndPosition.coerceAtLeast(0))
        chapterProgressPageBreak = ChapterProgressPageBreak(durChapterIndex, targetPosition)
        durChapterPos = targetPosition
        chapterLoadingJobs[durChapterIndex]?.cancel()
        removeLoading(durChapterIndex)
        textChapter.cancelLayout()
        loadContent(durChapterIndex, upContent = true, resetPageOffset = true) {
            saveRead(true)
            success?.invoke()
        }
    }

    fun chapterProgressPageBreakPosition(chapterIndex: Int): Int? {
        return chapterProgressPageBreak
            ?.takeIf { it.chapterIndex == chapterIndex }
            ?.position
    }

    fun setPageIndex(index: Int) {
        recycleRecorders(durPageIndex, index)
        durChapterPos = curTextChapter?.getReadLength(index) ?: index
        saveRead(true)
        curPageChanged(true)
    }

    fun recycleRecorders(beforeIndex: Int, afterIndex: Int) {
        if (!AppConfig.optimizeRender) {
            return
        }
        executor.execute {
            val textChapter = curTextChapter ?: return@execute
            if (afterIndex > beforeIndex) {
                textChapter.getPage(afterIndex - 2)?.recycleRecorders()
            }
            if (afterIndex < beforeIndex) {
                textChapter.getPage(afterIndex + 3)?.recycleRecorders()
            }
        }
    }

    fun openChapter(
        index: Int,
        durChapterPos: Int = 0,
        upContent: Boolean = true,
        success: (() -> Unit)? = null
    ) {
        if (index in 0 until chapterSize) {
            if (index == 0 && durChapterPos == 0) book?.readConfig?.readingPosition = null
            clearTextChapter()
            if (upContent) callBack?.upContent()
            durChapterIndex = index
            ReadBook.durChapterPos = durChapterPos
            saveRead()
            loadContent(resetPageOffset = true) {
                success?.invoke()
            }
        }
    }

    /**
     * 当前页面变化
     */
    private fun curPageChanged(pageChanged: Boolean = false) {
        callBack?.pageChanged()
        curTextChapter?.let {
            if (BaseReadAloudService.isRun && it.isCompleted) {
                val scrollPageAnim = pageAnim() == 3
                if (scrollPageAnim && pageChanged) {
                    ReadAloud.pause(appCtx)
                } else {
                    readAloud(!BaseReadAloudService.pause)
                }
            }
        }
        upReadTime()
        preDownload()
    }

    /**
     * 朗读
     */
    fun readAloud(play: Boolean = true, startPos: Int = 0) {
        book ?: return
        val textChapter = curTextChapter ?: return
        if (textChapter.isCompleted) {
            ReadAloud.play(appCtx, play, startPos = startPos)
        }
    }

    /**
     * 当前页数
     */
    val durPageIndex: Int
        get() {
            return curTextChapter?.getPageIndexByCharIndex(durChapterPos) ?: durChapterPos
        }

    /**
     * 是否排版到了当前阅读位置
     */
    val isLayoutAvailable inline get() = durPageIndex >= 0

    val isScroll inline get() = pageAnim() == scrollPageAnim

    val contentLoadFinish get() = curTextChapter != null || msg != null

    /**
     * chapterOnDur: 0为当前页,1为下一页,-1为上一页
     */
    fun textChapter(chapterOnDur: Int = 0): TextChapter? {
        return when (chapterOnDur) {
            0 -> curTextChapter
            1 -> nextTextChapter
            -1 -> prevTextChapter
            else -> null
        }
    }

    /**
     * 加载当前章节和前后一章内容
     * @param resetPageOffset 滚动阅读是否重置滚动位置
     * @param success 当前章节加载完成回调
     */
    fun loadContent(
        resetPageOffset: Boolean,
        success: (() -> Unit)? = null
    ) {
        val isEpub = book?.isEpub == true
        loadContent(durChapterIndex, resetPageOffset = resetPageOffset) {
            success?.invoke()
            if (isEpub) {
                loadContent(durChapterIndex + 1, upContent = false, resetPageOffset = false)
                loadContent(durChapterIndex - 1, upContent = false, resetPageOffset = false)
            }
        }
        if (!isEpub) {
            loadContent(durChapterIndex + 1, resetPageOffset = resetPageOffset)
            loadContent(durChapterIndex - 1, resetPageOffset = resetPageOffset)
        }
    }

    fun loadOrUpContent(success: (() -> Unit)? = null) {
        if (curTextChapter == null) {
            loadContent(durChapterIndex) {
                success?.invoke()
            }
        } else {
            callBack?.upContent()
        }
        if (nextTextChapter == null) {
            loadContent(durChapterIndex + 1)
        }
        if (prevTextChapter == null) {
            loadContent(durChapterIndex - 1)
        }
    }

    private fun currentChapterLayoutKey(chapterIndex: Int? = null): String {
        val paint = ChapterProvider.contentPaint
        val titlePaint = ChapterProvider.titlePaint
        return buildString {
            append(ChapterProvider.viewWidth).append('x').append(ChapterProvider.viewHeight)
            append('|').append(ChapterProvider.visibleWidth).append('x')
                .append(ChapterProvider.visibleHeight)
            append('|').append(paint.textSize).append('|').append(paint.color)
            append('|').append(ReadBookConfig.textFont)
            append('|').append(ReadBookConfig.systemTypeface)
            append('|').append(ReadBookConfig.textWeight)
            append('|').append(ReadBookConfig.textBold)
            append('|').append(paint.letterSpacing)
            append('|').append(paint.typeface?.style ?: 0)
            append('|').append(titlePaint.textSize).append('|').append(titlePaint.color)
            append('|').append(titlePaint.letterSpacing)
            append('|').append(titlePaint.typeface?.style ?: 0)
            append('|').append(ChapterProvider.contentPaintTextHeight)
            append('|').append(ChapterProvider.titlePaintTextHeight)
            append('|').append(ChapterProvider.lineSpacingExtra)
            append('|').append(ChapterProvider.paragraphSpacing)
            append('|').append(ReadBookConfig.paragraphIndent)
            append('|').append(paragraphRuleLayoutKey)
            chapterIndex?.let { index ->
                append('|').append(chapterProgressPageBreakPosition(index) ?: -1)
            }
        }
    }

    private fun refreshParagraphRuleLayoutKey() {
        val currentBook = book
        paragraphRuleLayoutKey = if (currentBook == null || currentBook.isEpub) {
            ""
        } else {
            appDb.paragraphRuleDao.enabledRulesForBook(currentBook.bookUrl)
                .joinToString("|") { ParagraphRuleProcessor.stableKey(it) }
        }
    }

    /**
     * 加载章节内容
     * @param index 章节序号
     * @param upContent 是否更新视图
     * @param resetPageOffset 滚动阅读是否重置滚动位置
     * @param success 加载完成回调
     */
    fun loadContent(
        index: Int,
        upContent: Boolean = true,
        resetPageOffset: Boolean = false,
        success: (() -> Unit)? = null
    ) {
        val layoutKey = currentChapterLayoutKey(index)
        val cached = textChapter(index - durChapterIndex)
        if (cached?.isCompleted == true && chapterLayoutKeys[index] == layoutKey) {
            if (upContent) {
                callBack?.upContent(index - durChapterIndex, resetPageOffset)
            }
            success?.invoke()
            return
        }
        Coroutine.async {
            val book = book!!
            refreshParagraphRuleLayoutKey()
            val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, index) ?: return@async
            if (addLoading(index)) {
                BookHelp.getContent(book, chapter)?.let {
                    contentLoadFinish(
                        book,
                        chapter,
                        it,
                        upContent,
                        resetPageOffset,
                        success = success
                    )
                } ?: download(
                    downloadScope,
                    chapter,
                    resetPageOffset,
                    success = success
                )
            }
        }.onError {
            AppLog.put("加载正文出错\n${it.localizedMessage}")
        }
    }

    suspend fun loadContentAwait(
        index: Int,
        upContent: Boolean = true,
        resetPageOffset: Boolean = false,
        success: (() -> Unit)? = null
    ) = withContext(IO) {
        if (addLoading(index)) {
            try {
                val book = book!!
                refreshParagraphRuleLayoutKey()
                val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, index)!!
                val content = BookHelp.getContent(book, chapter) ?: downloadAwait(chapter)
                contentLoadFinishAwait(book, chapter, content, upContent, resetPageOffset)
                success?.invoke()
            } catch (e: Exception) {
                AppLog.put("加载正文出错\n${e.localizedMessage}")
            } finally {
                removeLoading(index)
            }
        }
    }

    /**
     * 下载正文
     */
    private suspend fun downloadIndex(index: Int) {
        if (index < 0) return
        if (index > chapterSize - 1) {
            upToc()
            return
        }
        val book = book ?: return
        val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, index) ?: return
        if (BookHelp.hasContent(book, chapter)) {
            downloadedChapters.add(chapter.index)
        } else {
            delay(1000)
            if (addLoading(index)) {
                download(downloadScope, chapter, false, preDownloadSemaphore)
            }
        }
    }

    /**
     * 下载正文
     */
    private fun download(
        scope: CoroutineScope,
        chapter: BookChapter,
        resetPageOffset: Boolean,
        semaphore: Semaphore? = null,
        success: (() -> Unit)? = null
    ) {
        val book = book ?: return removeLoading(chapter.index)
        val bookSource = bookSource
        if (bookSource != null) {
            CacheBook.getOrCreate(bookSource, book).download(
                scope,
                chapter,
                semaphore,
                resetPageOffset,
                success
            )
        } else {
            val msg = if (book.isLocal) "无内容" else "没有书源"
            contentLoadFinish(
                book,
                chapter,
                "加载正文失败\n$msg",
                resetPageOffset = resetPageOffset,
                success = success
            )
        }
    }

    private suspend fun downloadAwait(chapter: BookChapter): String {
        val book = book!!
        val bookSource = bookSource
        if (bookSource != null) {
            return CacheBook.getOrCreate(bookSource, book).downloadAwait(chapter)
        } else {
            val msg = if (book.isLocal) "无内容" else "没有书源"
            return "加载正文失败\n$msg"
        }
    }

    @Synchronized
    private fun addLoading(index: Int): Boolean {
        if (loadingChapters.contains(index)) return false
        loadingChapters.add(index)
        return true
    }

    @Synchronized
    fun removeLoading(index: Int) {
        loadingChapters.remove(index)
    }

    /**
     * 内容加载完成
     */
    @Synchronized
    fun contentLoadFinish(
        book: Book,
        chapter: BookChapter,
        content: String,
        upContent: Boolean = true,
        resetPageOffset: Boolean,
        canceled: Boolean = false,
        success: (() -> Unit)? = null
    ) {
        removeLoading(chapter.index)
        if (canceled || chapter.index !in durChapterIndex - 1..durChapterIndex + 1) {
            return
        }
        chapterLoadingJobs[chapter.index]?.cancel()
        val job = Coroutine.async(this, start = CoroutineStart.LAZY) {
            val contentProcessor = ContentProcessor.get(book.name, book.origin)
            val displayTitle = chapter.getDisplayTitle(
                contentProcessor.getTitleReplaceRules(),
                book.getUseReplaceRule(),
                replaceBook = book.toReplaceBook()
            )
            val contents = ParagraphRuleProcessor.process(
                book,
                chapter,
                contentProcessor.getContent(book, chapter, content, includeTitle = false)
            )
            ensureActive()
            val textChapter = ChapterProvider.getTextChapterAsync(
                this, book, chapter, displayTitle, contents, simulatedChapterSize
            )
            val layoutKey = currentChapterLayoutKey(chapter.index)
            when (val offset = chapter.index - durChapterIndex) {
                0 -> curChapterLoadingLock.withLock {
                    withContext(Main) {
                        ensureActive()
                        curTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    callBack?.upMenuView()
                    var available = false
                    for (page in textChapter.layoutChannel) {
                        val index = page.index
                        if (!available && page.containPos(durChapterPos)) {
                            if (upContent) {
                                callBack?.upContent(offset, resetPageOffset)
                            }
                            available = true
                        }
                        if (upContent && isScroll) {
                            if (max(index - 3, 0) < durPageIndex) {
                                callBack?.upContent(offset, false)
                            }
                        }
                        callBack?.onLayoutPageCompleted(index, page)
                    }
                    if (upContent) callBack?.upContent(offset, !available && resetPageOffset)
                    curPageChanged()
                    callBack?.contentLoadFinish()
                }

                -1 -> prevChapterLoadingLock.withLock {
                    withContext(Main) {
                        ensureActive()
                        prevTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    textChapter.layoutChannel.receiveAsFlow().collect()
                    if (upContent) callBack?.upContent(offset, resetPageOffset)
                }

                1 -> nextChapterLoadingLock.withLock {
                    withContext(Main) {
                        ensureActive()
                        nextTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    for (page in textChapter.layoutChannel) {
                        if (page.index > 1) {
                            continue
                        }
                        if (upContent) callBack?.upContent(offset, resetPageOffset)
                    }
                }
            }

            return@async
        }.onError {
            if (it is CancellationException) {
                return@onError
            }
            AppLog.put("ChapterProvider ERROR", it)
            appCtx.toastOnUi("ChapterProvider ERROR:\n${it.stackTraceStr}")
        }.onSuccess {
            success?.invoke()
        }
        chapterLoadingJobs[chapter.index] = job
        job.start()
    }

    suspend fun contentLoadFinishAwait(
        book: Book,
        chapter: BookChapter,
        content: String,
        upContent: Boolean = true,
        resetPageOffset: Boolean
    ) {
        removeLoading(chapter.index)
        if (chapter.index !in durChapterIndex - 1..durChapterIndex + 1) {
            return
        }
        kotlin.runCatching {
            val contentProcessor = ContentProcessor.get(book.name, book.origin)
            val displayTitle = chapter.getDisplayTitle(
                contentProcessor.getTitleReplaceRules(),
                book.getUseReplaceRule(),
                replaceBook = book.toReplaceBook()
            )
            val contents = ParagraphRuleProcessor.process(
                book,
                chapter,
                contentProcessor.getContent(book, chapter, content, includeTitle = false)
            )
            val textChapter = ChapterProvider.getTextChapterAsync(
                this@ReadBook, book, chapter, displayTitle, contents, simulatedChapterSize
            )
            val layoutKey = currentChapterLayoutKey(chapter.index)
            when (val offset = chapter.index - durChapterIndex) {
                0 -> {
                    curTextChapter?.cancelLayout()
                    withContext(Main) {
                        curTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    callBack?.upMenuView()
                    var available = false
                    for (page in textChapter.layoutChannel) {
                        val index = page.index
                        if (!available && page.containPos(durChapterPos)) {
                            if (upContent) {
                                callBack?.upContent(offset, resetPageOffset)
                            }
                            available = true
                        }
                        if (upContent && isScroll) {
                            if (max(index - 3, 0) < durPageIndex) {
                                callBack?.upContent(offset, false)
                            }
                        }
                        callBack?.onLayoutPageCompleted(index, page)
                    }
                    if (upContent) callBack?.upContent(offset, !available && resetPageOffset)
                    curPageChanged()
                    callBack?.contentLoadFinish()
                }

                -1 -> {
                    prevTextChapter?.cancelLayout()
                    withContext(Main) {
                        prevTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    textChapter.layoutChannel.receiveAsFlow().collect()
                    if (upContent) callBack?.upContent(offset, resetPageOffset)
                }

                1 -> {
                    nextTextChapter?.cancelLayout()
                    withContext(Main) {
                        nextTextChapter = textChapter
                        chapterLayoutKeys[chapter.index] = layoutKey
                    }
                    for (page in textChapter.layoutChannel) {
                        if (page.index > 1) {
                            continue
                        }
                        if (upContent) callBack?.upContent(offset, resetPageOffset)
                    }
                }
            }
        }.onFailure {
            if (it is CancellationException) {
                return@onFailure
            }
            AppLog.put("ChapterProvider ERROR", it)
            appCtx.toastOnUi("ChapterProvider ERROR:\n${it.stackTraceStr}")
        }
    }

    /**
     * 预下载时，章节已完，更新目录
     */
    fun invalidateEpubResource(bookUrl: String, chapterIndex: Int, src: String) {
        val currentBook = book ?: return
        if (currentBook.bookUrl != bookUrl || !currentBook.isEpub) return
        launch(Main) {
            val changed = sequenceOf(prevTextChapter, curTextChapter, nextTextChapter)
                .filterNotNull()
                .filter { it.chapter.index == chapterIndex }
                .flatMap { it.pages.asSequence() }
                .filter { it.invalidateEpubResource(src) }
                .any()
            if (changed) {
                callBack?.upContent(0, false)
            }
        }
    }

    @Synchronized
    fun upToc() {
        val bookSource = bookSource ?: return
        val book = book ?: return
        if (!book.canUpdate) return
        if (chapterSize - durChapterIndex - 1 >= 3) return
        if (System.currentTimeMillis() - book.lastCheckTime < 600000) return
        book.lastCheckTime = System.currentTimeMillis()
        val oldBook = book.copy()
        val fetched = book.copy()
        WebBook.getChapterList(this, bookSource, fetched).onSuccess(IO) { cList ->
            ensureActive()
            if (cList.size > chapterSize) {
                val oldChapterList = appDb.bookChapterDao.getChapterList(oldBook.bookUrl)
                val updated = BookCatalogUpdate.save(appDb, oldBook, fetched, cList) ?: return@onSuccess
                BookHelp.remapContentCache(oldBook, oldChapterList, cList)
                if (oldBook.bookUrl != updated.bookUrl) BookHelp.updateCacheFolder(oldBook, updated)
                onChapterListUpdated(updated, false)
                nextTextChapter ?: loadContent(durChapterIndex + 1)
            }
        }
    }

    fun pageAnim(): Int {
        return book?.getPageAnim() ?: ReadBookConfig.pageAnim
    }

    fun setCharset(charset: String) {
        book?.let {
            it.charset = charset
            callBack?.loadChapterList(it)
        }
        saveRead()
    }

    fun saveRead(pageChanged: Boolean = false, progressUpdatedAt: Long? = null): Deferred<Unit> {
        val currentSession = session ?: return CompletableDeferred(Unit)
        val book = currentSession.book
        val chapterIndex = durChapterIndex
        val chapterPos = durChapterPos
        val current = curTextChapter
        if (current != null && current.chapter.index == chapterIndex && current.isCompleted &&
            current.pageSize > 0 && current.lastPage?.isMsgPage == false && progressUpdatedAt == null) {
            val page = current.getPageIndexByCharIndex(chapterPos)
            val marked = book.readConfig?.readingPosition?.let {
                it.finished && it.count == chapterSize && it.position == chapterPos && it.chapter == chapterIndex
            } == true
            val done = chapterIndex == chapterSize - 1 && page == current.lastIndex && (page > 0 || marked)
            val ratio = if (done) 1.0 else progressRatio(chapterIndex, current.pageSize, page).coerceAtMost(.999)
            book.config.readingPosition = ReadingPosition(chapterIndex, chapterPos, chapterSize, ratio, done, progressIndex.estimated && !done)
        }
        val durTime = System.currentTimeMillis()
        val saved = CompletableDeferred<Unit>()
        executor.execute {
            kotlin.runCatching {
                book.lastCheckCount = 0
                val chapterChanged = book.durChapterIndex != chapterIndex
                val progressChanged = chapterChanged || book.durChapterPos != chapterPos
                book.durChapterTime = durTime
                book.durChapterIndex = chapterIndex
                book.durChapterPos = chapterPos
                if (progressUpdatedAt != null) {
                    book.syncTime = progressUpdatedAt
                } else if (progressChanged) {
                    book.syncTime = durTime
                }
                if (!pageChanged || chapterChanged) {
                    appDb.bookChapterDao.getChapter(book.bookUrl, chapterIndex)?.let {
                        book.durChapterTitle = it.getDisplayTitle(
                            ContentProcessor.get(book.name, book.origin).getTitleReplaceRules(),
                            book.getUseReplaceRule(),
                            replaceBook = book.toReplaceBook()
                        )
                        SourceCallBack.callBackBook(SourceCallBack.SAVE_READ, bookSource, book, it, durTime.toString())
                    }
                }
                currentSession.save(appDb.bookDao)
                appDb.readRecentBookDao.insert(ReadRecentBook(book.bookUrl, durTime))
                ReadRecordWidgetStore.updateRecentSnapshot(book, durTime)
            }.onSuccess {
                saved.complete(Unit)
            }.onFailure {
                saved.completeExceptionally(it)
                AppLog.put("保存书籍阅读进度信息出错\n$it", it)
            }
        }
        return saved
    }

    /**
     * 预下载
     */
    private fun preDownload() {
        if (book?.isLocal == true) return
        executor.execute {
            val preDownloadNum = bookSource?.effectivePreDownloadNum(AppConfig.preDownloadNum)
                ?: AppConfig.preDownloadNum
            if (preDownloadNum < 2) {
                upToc()
                return@execute
            }
            preDownloadTask?.cancel()
            preDownloadTask = launch(IO) {
                //预下载
                launch {
                    val maxChapterIndex =
                        min(durChapterIndex + preDownloadNum, chapterSize)
                    for (i in durChapterIndex.plus(2)..maxChapterIndex) {
                        if (downloadedChapters.contains(i)) continue
                        if ((downloadFailChapters[i] ?: 0) >= 3) continue
                        downloadIndex(i)
                    }
                }
                launch {
                    val minChapterIndex = durChapterIndex - min(5, preDownloadNum)
                    for (i in durChapterIndex.minus(2) downTo minChapterIndex) {
                        if (downloadedChapters.contains(i)) continue
                        if ((downloadFailChapters[i] ?: 0) >= 3) continue
                        downloadIndex(i)
                    }
                }
            }
        }
    }

    fun cancelPreDownloadTask() {
        if (contentLoadFinish) {
            preDownloadTask?.cancel()
            downloadScope.coroutineContext.cancelChildren()
        }
    }

    fun onChapterListUpdated(newBook: Book, loadContent: Boolean = true) {
        if (newBook.isSameNameAuthor(book)) {
            book = newBook
            chapterSize = newBook.totalChapterNum
            loadProgressIndex(newBook)
            simulatedChapterSize = newBook.simulatedTotalChapterNum()
            if (simulatedChapterSize > 0 && durChapterIndex > simulatedChapterSize - 1) {
                durChapterIndex = simulatedChapterSize - 1
            }
            callBack?.upMenuView()
            if (callBack == null) {
                clearTextChapter()
            } else if (loadContent) {
                loadContent(true)
            }
        }
    }

    private fun clearExpiredChapterLoadingJob(clearAll: Boolean = false) {
        val iterator = chapterLoadingJobs.iterator()
        while (iterator.hasNext()) {
            val (index, job) = iterator.next()
            if (clearAll || index !in durChapterIndex - 1..durChapterIndex + 1) {
                job.cancel()
                iterator.remove()
            }
        }
    }

    /**
     * 注册回调
     */
    fun register(cb: CallBack) {
        callBack?.notifyBookChanged()
        callBack = cb
    }

    /**
     * 取消注册回调
     */
    fun unregister(cb: CallBack) {
        if (callBack === cb) {
            callBack = null
        }
        releaseAndCancel()
    }

    private fun releaseAndCancel() {
        msg = null
        preDownloadTask?.cancel()
        downloadScope.coroutineContext.cancelChildren()
        coroutineContext.cancelChildren()
        ImageProvider.clear()
        clearExpiredChapterLoadingJob(true)
        if (!CacheBookService.isRun) {
            CacheBook.close()
        }
    }

    interface CallBack : LayoutProgressListener {
        fun upMenuView()

        fun loadChapterList(book: Book)

        fun upContent(
            relativePosition: Int = 0,
            resetPageOffset: Boolean = true,
            success: (() -> Unit)? = null
        )

        suspend fun upContentAwait(
            relativePosition: Int = 0,
            resetPageOffset: Boolean = true,
            success: (() -> Unit)? = null
        )

        fun refreshProgress() = Unit
        fun pageChanged()

        fun contentLoadFinish()

        fun upPageAnim(upRecorder: Boolean = false)

        fun notifyBookChanged()

        fun sureNewProgress(progress: BookProgress)

        fun cancelSelect()
    }

}
