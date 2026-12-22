package io.wanjuan.app.ui.book.manga

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.iki.elonen.NanoHTTPD
import io.wanjuan.app.R
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.rule.ContentRule
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.model.ReadManga
import io.wanjuan.app.ui.book.manga.entities.MangaPage
import io.wanjuan.app.ui.book.manga.recyclerview.MangaAdapter
import io.wanjuan.app.ui.book.read.MangaMenu
import io.wanjuan.app.utils.isPad
import io.wanjuan.app.utils.putPrefBoolean
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TestMangaChapterNavigation {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val id = "manga-nav-${System.nanoTime()}"
    private val book = Book(bookUrl = id, tocUrl = id, name = id, origin = id,
        type = BookType.image, totalChapterNum = 6, canUpdate = false)
    private val chapters = List(book.totalChapterNum) {
        BookChapter(bookUrl = id, url = "$id/$it", index = it, title = "Chapter $it")
    }
    private val directory = File(context.cacheDir, id)
    private val oldAutoChange = AppConfig.autoChangeSource
    private val oldReadRecord = AppConfig.enableReadRecord

    @Before fun setUp() {
        context.putPrefBoolean(PreferKey.autoChangeSource, false)
        AppConfig.enableReadRecord = false
        book.config.mangaHorizontalScroll = false
        appDb.bookDao.insert(book)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
        directory.mkdirs()
        val image = Bitmap.createBitmap(100, 240, Bitmap.Config.ARGB_8888)
        repeat(3) { i -> File(directory, "$i.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        image.recycle()
    }

    @After fun cleanUp() {
        context.putPrefBoolean(PreferKey.autoChangeSource, oldAutoChange)
        AppConfig.enableReadRecord = oldReadRecord
        appDb.bookDao.delete(book)
        BookHelp.clearCache(book)
        directory.deleteRecursively()
    }

    private fun cache(index: Int, missingImages: Boolean = false) {
        // Deliberately share image URLs across chapters, as happens with credits and cover pages.
        BookHelp.saveText(book, chapters[index], (0..2).joinToString("\n") {
            val name = if (missingImages) "missing-$it.png" else "$it.png"
            "<img src=\"${File(directory, name).absolutePath}\">"
        })
    }

    private fun intent() = Intent(context, ReadMangaActivity::class.java).putExtra("bookUrl", id)
    private val ReadMangaActivity.reader get() = findViewById<RecyclerView>(R.id.recycler_view)
    private fun ReadMangaActivity.at(chapter: Int, page: Int): Boolean {
        if (findViewById<View>(R.id.fl_loading).visibility == View.VISIBLE || ReadManga.durChapterIndex != chapter) return false
        val manager = reader.layoutManager as LinearLayoutManager
        val position = manager.findFirstVisibleItemPosition()
        val item = (reader.adapter as MangaAdapter).getItem(position) as? MangaPage
        return item?.chapterIndex == chapter && item.index == page
    }

    @Test fun neighbourAloneCannotOpenOrSaveChapterTwo() {
        cache(1)
        ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
            scenario.await { findViewById<View>(R.id.ll_retry).visibility == View.VISIBLE && ReadManga.nextMangaChapter != null }
            scenario.onActivity {
                assertEquals(0, ReadManga.durChapterIndex)
                assertTrue((it.reader.adapter as MangaAdapter).getItems().isEmpty())
            }
            cache(0)
            scenario.onActivity { it.findViewById<View>(R.id.tv_retry).performClick() }
            scenario.await { at(0, 0) }
        }
        assertEquals(0, appDb.bookDao.getBook(id)!!.durChapterIndex)
    }

    @Test fun explicitPageAndRapidCatalogueJumpsSurviveLateResultsAndScrollBackAcrossChapters() {
        chapters.indices.forEach(::cache)
        ActivityScenario.launch<ReadMangaActivity>(intent().putExtra("index", 2).putExtra("chapterPos", 1)).use { scenario ->
            scenario.await { at(2, 1) }
            scenario.onActivity {
                it.skipToChapter(4)
                it.findViewById<View>(R.id.btn_manga_minimap_next).performClick()
            }
            // Chapter 4 was still loading when Next cancelled its request.
            scenario.await { at(5, 0) && ReadManga.prevMangaChapter?.chapter?.index == 4 }
            scenario.onActivity { it.findViewById<View>(R.id.btn_manga_minimap_previous).performClick() }
            scenario.await { at(4, 0) }
            scenario.onActivity {
                it.skipToChapter(1)
                it.skipToChapter(5)
                it.skipToChapter(4)
            }
            scenario.await { at(4, 0) && ReadManga.prevMangaChapter?.chapter?.index == 3 }
            for (target in listOf(3, 2)) {
                scenario.await { ReadManga.prevMangaChapter?.chapter?.index == target }
                scenario.scrollBackTo(target)
            }
        }
    }

    @Test fun dragAtTheTopRetriesAnUnavailablePreviousChapter() {
        cache(3)
        cache(4)
        ActivityScenario.launch<ReadMangaActivity>(intent().putExtra("index", 3)).use { scenario ->
            scenario.await { at(3, 0) && ReadManga.nextMangaChapter != null }
            scenario.onActivity { it.reader.scrollBy(0, -it.reader.height) }
            scenario.await { !reader.canScrollVertically(-1) }
            cache(2)
            scenario.onActivity {
                val view = it.reader
                val t = SystemClock.uptimeMillis()
                listOf(MotionEvent.ACTION_DOWN to .3f, MotionEvent.ACTION_MOVE to .5f,
                    MotionEvent.ACTION_MOVE to .8f, MotionEvent.ACTION_UP to .8f).forEachIndexed { i, (action, y) ->
                    val event = MotionEvent.obtain(t, t + i * 48, action, view.width / 2f, view.height * y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                }
            }
            scenario.await { ReadManga.prevMangaChapter?.chapter?.index == 2 || ReadManga.durChapterIndex == 2 }
            scenario.scrollBackTo(2)
        }
    }

    private fun ActivityScenario<ReadMangaActivity>.awaitToolbar() = await {
        val shell = findViewById<View>(R.id.title_bar_shell)
        shell.isShown && shell.animation?.hasEnded() != false
    }

    private fun openChapterMenu() {
        openActionBarOverflowOrOptionsMenu(context)
        onView(withText(R.string.chapter_list)).perform(click())
    }

    private fun ActivityScenario<ReadMangaActivity>.tapRefresh() {
        onView(withId(R.id.webtoon_frame)).perform(click())
        awaitToolbar()
        openActionBarOverflowOrOptionsMenu(context)
        onView(withText(R.string.refresh)).perform(click())
    }

    private enum class Reply { TRUNCATED, CORRUPT, ERROR, FORBIDDEN, STALLED }

    /** Serve one page locally. Once the scripted failures are exhausted, return a real PNG. */
    private fun withRemotePage(
        vararg replies: Reply,
        stallGate: CountDownLatch? = null,
        check: ActivityScenario<ReadMangaActivity>.(AtomicInteger) -> Unit,
    ) {
        val image = File(directory, "0.png").readBytes()
        val requests = AtomicInteger()
        val release = stallGate ?: CountDownLatch(1)
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                when (replies.getOrNull(requests.getAndIncrement())) {
                    Reply.TRUNCATED -> return newFixedLengthResponse(
                        Response.Status.OK, "image/png", image.inputStream(), image.size + 50L
                    ).apply { closeConnection(true) }
                    Reply.CORRUPT -> return newFixedLengthResponse(Response.Status.OK, "image/png", "invalid image")
                    Reply.ERROR -> return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "error")
                    Reply.FORBIDDEN -> return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "denied")
                    Reply.STALLED -> release.await(50, TimeUnit.SECONDS)
                    null -> Unit
                }
                return newFixedLengthResponse(Response.Status.OK, "image/png", image.inputStream(), image.size.toLong())
            }
        }
        val cronet = AppConfig.isCronet
        server.start()
        try {
            context.putPrefBoolean(PreferKey.cronet, false)
            val rule = ContentRule(content = "body@html", imageDecode = if (Reply.TRUNCATED in replies) "result" else null)
            appDb.bookSourceDao.insert(BookSource(bookSourceUrl = id, ruleContent = rule))
            chapters[0].apply {
                isVolume = true
                url = title
                tag = "<img src=\"http://127.0.0.1:${server.listeningPort}/$id.png\">"
                if (stallGate != null) tag += "\n<img src=\"${File(directory, "1.png").absolutePath}\">"
            }
            appDb.bookChapterDao.delByBook(id)
            appDb.bookChapterDao.insert(*chapters.toTypedArray())
            BookHelp.saveText(book, chapters[0], chapters[0].tag!!)
            cache(1)
            ActivityScenario.launch<ReadMangaActivity>(intent()).use { it.check(requests) }
        } finally {
            release.countDown()
            server.stop()
            context.putPrefBoolean(PreferKey.cronet, cronet)
            appDb.bookSourceDao.delete(id)
        }
    }

    private fun ReadMangaActivity.pageReady(): Boolean {
        if (!at(0, 0)) return false
        val manager = reader.layoutManager as LinearLayoutManager
        val page = manager.findViewByPosition(manager.findFirstVisibleItemPosition()) ?: return false
        return page.findViewById<View>(R.id.fl_progress)?.visibility == View.GONE &&
            page.findViewById<ImageView>(R.id.image)?.drawable != null
    }

    @Test fun railChangesLayoutAndOpensChaptersWithoutLosingTheCurrentPage() {
        cache(0)
        cache(1)
        ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
            scenario.await { pageReady() && ReadManga.nextMangaChapter != null }
            scenario.onActivity { it.findViewById<MangaMenu>(R.id.manga_menu).runMenuIn(anim = false) }
            scenario.await { findViewById<View>(R.id.manga_progress_minimap).height > 0 }
            onView(withId(R.id.btn_manga_layout)).perform(click())
            scenario.await { reader.layoutManager?.canScrollHorizontally() == true && at(0, 0) }
            onView(withId(R.id.btn_manga_layout)).perform(click())
            scenario.await { reader.layoutManager?.canScrollVertically() == true && at(0, 0) }
            onView(withId(R.id.btn_manga_minimap_next)).perform(click())
            scenario.await { at(1, 0) }
            onView(withId(R.id.btn_manga_minimap_current)).perform(click())
            onView(withText("1  Chapter 0")).perform(click())
            scenario.await { at(0, 0) }
        }
    }

    @Test fun scrollingWithinAPageDoesNotRewriteHiddenMenuLabels() {
        cache(0)
        cache(1)
        ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
            scenario.await { pageReady() && ReadManga.nextMangaChapter != null }
            scenario.onActivity { activity ->
                val menu = activity.findViewById<MangaMenu>(R.id.manga_menu)
                val title = menu.findViewById<TextView>(R.id.tv_chapter_url)
                val button = activity.findViewById<TextView>(R.id.tv_manga_minimap_current)
                var writes = 0
                title.doAfterTextChanged { writes++ }
                button.doAfterTextChanged { writes++ }
                val first = activity.reader.getChildAt(0)
                val top = first.top
                repeat(40) { activity.reader.scrollBy(0, 2) }
                assertEquals(80, top - first.top)
                assertEquals(0, ReadManga.durChapterPos)
                assertEquals(0, writes)
                menu.runMenuIn(anim = false)
                assertEquals(chapters.first().title, title.text.toString())
                activity.findViewById<View>(R.id.btn_manga_minimap_next).performClick()
            }
            scenario.await {
                at(1, 0) && findViewById<TextView>(R.id.tv_chapter_url).text.toString() == chapters[1].title
            }
        }
    }

    @Test fun aLateThumbnailDoesNotCancelTheOriginalPageRequest() {
        val gate = CountDownLatch(1)
        withRemotePage(Reply.STALLED, stallGate = gate) { requests ->
            await { at(0, 0) && requests.get() == 1 }
            var fullImages = 0
            onActivity { activity ->
                val adapter = activity.reader.adapter as MangaAdapter
                val listener = adapter.onPageImageReady
                adapter.onPageImageReady = { page ->
                    if (page.chapterIndex == 0 && page.index == 0) fullImages++
                    listener?.invoke(page)
                }
                activity.findViewById<MangaMenu>(R.id.manga_menu).runMenuIn(anim = false)
            }
            await { requests.get() == 2 && pageReady() }
            onActivity { assertEquals("The preview must not report full-size success", 0, fullImages) }
            gate.countDown()
            await { fullImages == 1 && pageReady() }
            assertEquals(2, requests.get())
        }
    }

    @Test fun cachedMinimapDragShowsTheRightPageOnItsFirstFrame() = checkCachedSeek()

    @Test fun cachedHorizontalSeekShowsTheRightPageOnItsFirstFrame() = checkCachedSeek(horizontal = true)

    @Test fun cachedSeekAcrossDifferentPageHeights() = checkCachedSeek(mixedHeights = true)

    private fun checkCachedSeek(horizontal: Boolean = false, mixedHeights: Boolean = false) {
        book.config.mangaHorizontalScroll = horizontal
        val doubleColumn = context.isPad && !horizontal
        book.config.mangaDoubleColumn = doubleColumn
        appDb.bookDao.update(book)
        val count = 24
        val colors = List(count) { Color.rgb(10 + it * 10, 170, 80) }
        val images = colors.mapIndexed { index, color ->
            val height = if (mixedHeights && index % 3 == 1) 320 else 1120
            val bitmap = Bitmap.createBitmap(480, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                bitmap.recycle()
                out.toByteArray()
            }
        }
        val offline = AtomicBoolean()
        val unexpected = AtomicInteger()
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                if (offline.get()) {
                    unexpected.incrementAndGet()
                    return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "offline")
                }
                val data = images[session.uri.substringAfterLast('/').substringBefore('.').toInt()]
                return newFixedLengthResponse(Response.Status.OK, "image/png", data.inputStream(), data.size.toLong())
            }
        }
        val preload = AppConfig.mangaPreDownloadNum
        val cronet = AppConfig.isCronet
        server.start()
        try {
            AppConfig.mangaPreDownloadNum = 0
            context.putPrefBoolean(PreferKey.cronet, false)
            BookHelp.saveText(book, chapters[0], colors.indices.joinToString("\n") {
                "<img src=\"http://127.0.0.1:${server.listeningPort}/$id/$it.png\">"
            })
            cache(1)
            ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
                scenario.await { pageReady() }
                val loaded = mutableSetOf<Int>()
                scenario.onActivity { activity ->
                    assertEquals(doubleColumn, activity.findViewById<View>(R.id.webtoon_frame_double_right).isShown)
                    assertEquals(horizontal, activity.reader.layoutManager?.canScrollHorizontally())
                    val strip = activity.findViewById<MangaProgressMinimapView>(R.id.manga_progress_minimap)
                    val listener = strip.onThumbnailReady
                    strip.onThumbnailReady = { page, url ->
                        loaded += page
                        listener?.invoke(page, url)
                    }
                    activity.findViewById<MangaMenu>(R.id.manga_menu).runMenuIn(anim = false)
                }
                scenario.await { loaded.size == count }
                offline.set(true)
                val misses = mutableListOf<String>()
                val visited = mutableSetOf<Int>()
                val downTime = SystemClock.uptimeMillis()
                val jumps = listOf(.75f, .23f, .87f, .39f, .62f, .16f, .80f, .36f, .71f, .71f)
                jumps.forEachIndexed { i, ratio ->
                    val frame = CountDownLatch(1)
                    scenario.onActivity { activity ->
                        val strip = activity.findViewById<MangaProgressMinimapView>(R.id.manga_progress_minimap)
                        val action = when (i) {
                            0 -> MotionEvent.ACTION_DOWN
                            jumps.lastIndex -> MotionEvent.ACTION_UP
                            else -> MotionEvent.ACTION_MOVE
                        }
                        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                            strip.width * .5f, strip.height * ratio, 0)
                        try { strip.dispatchTouchEvent(e) } finally { e.recycle() }
                        val target = ReadManga.durChapterPos
                        visited += target
                        val reader = activity.reader
                        reader.doOnPreDraw {
                            val row = reader.pageView(target)
                            val bitmap = (row?.findViewById<ImageView>(R.id.image)?.drawable as? BitmapDrawable)?.bitmap
                            if (row == null || row.bottom <= 0 || row.top >= reader.height ||
                                row.right <= 0 || row.left >= reader.width ||
                                row.findViewById<View>(R.id.fl_progress).isShown || bitmap == null ||
                                bitmap.isRecycled || bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) != colors[target]
                            ) misses += "$target bounds=${row?.top}..${row?.bottom} width=${bitmap?.width}"
                            if (doubleColumn) {
                                val right = activity.findViewById<RecyclerView>(R.id.recycler_view_double_right)
                                for (j in 0 until right.childCount) {
                                    val v = right.getChildAt(j)
                                    if (v.bottom <= 0 || v.top >= right.height) continue
                                    val p = (right.adapter as MangaAdapter).getItem(right.getChildAdapterPosition(v)) as? MangaPage ?: continue
                                    if (p.chapterIndex != 0) continue
                                    val b = (v.findViewById<ImageView>(R.id.image).drawable as? BitmapDrawable)?.bitmap
                                    if (b == null || b.isRecycled || v.findViewById<View>(R.id.fl_progress).isShown ||
                                        b.getPixel(b.width / 2, b.height / 2) != colors[p.index]
                                    ) misses += "right ${p.index}"
                                }
                            }
                            frame.countDown()
                        }
                        reader.postInvalidateOnAnimation()
                    }
                    assertTrue("No draw after seek", frame.await(3, TimeUnit.SECONDS))
                }
                scenario.await {
                    val view = reader.pageView(ReadManga.durChapterPos)
                    val image = view?.findViewById<ImageView>(R.id.image)
                    val bitmap = (image?.drawable as? BitmapDrawable)?.bitmap
                    view != null && bitmap != null && bitmap.width >= 480 && !view.findViewById<View>(R.id.fl_progress).isShown
                }
                assertTrue("Only visited $visited", visited.size >= 7)
                assertEquals("Cached seek must not refetch images", 0, unexpected.get())
                assertTrue("Missing or incorrect first frame on ${misses.size}/${jumps.size} jumps: $misses", misses.isEmpty())
            }
        } finally {
            server.stop()
            AppConfig.mangaPreDownloadNum = preload
            context.putPrefBoolean(PreferKey.cronet, cronet)
        }
    }

    private fun RecyclerView.pageView(page: Int): View? {
        val row = (adapter as MangaAdapter).getItems().indexOfFirst {
            it is MangaPage && it.chapterIndex == 0 && it.index == page
        }
        return layoutManager?.findViewByPosition(row)
    }

    @Test fun truncatedImageWithDecodeRuleRetriesInPlace() = withRemotePage(Reply.TRUNCATED) { requests ->
        await { pageReady() }
        assertEquals(2, requests.get())
    }

    @Test fun retryRecoversWhenTheFirstResponseCachedInvalidBytes() = withRemotePage(Reply.CORRUPT) { requests ->
        await { pageReady() }
        assertEquals(2, requests.get())
    }

    @Test fun retriesPauseInBackgroundAndStopUntilManualRetry() =
        withRemotePage(Reply.ERROR, Reply.ERROR, Reply.ERROR) { requests ->
            await { at(0, 0) && reader.findViewById<View>(R.id.retry)?.isShown == true }
            moveToState(Lifecycle.State.CREATED)
            SystemClock.sleep(1_300)
            assertEquals(1, requests.get())
            moveToState(Lifecycle.State.RESUMED)
            await { requests.get() == 3 && reader.findViewById<View>(R.id.retry)?.isShown == true }
            SystemClock.sleep(3_300)
            assertEquals(3, requests.get())
            onActivity { it.reader.findViewById<View>(R.id.retry).performClick() }
            await { pageReady() }
            assertEquals(4, requests.get())
        }

    @Test fun retryWaitsWhileTheReaderIsPausedButStillVisible() =
        withRemotePage(Reply.ERROR) { requests ->
            await { at(0, 0) && reader.findViewById<View>(R.id.retry)?.isShown == true }
            moveToState(Lifecycle.State.STARTED)
            SystemClock.sleep(1_300)
            assertEquals(1, requests.get())
            moveToState(Lifecycle.State.RESUMED)
            await { pageReady() }
            assertEquals(2, requests.get())
        }

    @Test fun refreshingAnUnchangedImageUrlRestartsAnAccessFailure() = withRemotePage(Reply.FORBIDDEN) { requests ->
        await { at(0, 0) && reader.findViewById<View>(R.id.retry)?.isShown == true }
        SystemClock.sleep(1_300)
        assertEquals(1, requests.get())
        tapRefresh()
        await { pageReady() }
        assertEquals(2, requests.get())
    }

    @Test fun stalledImageOffersRetryAndThenRecoversWithoutLeavingThePage() =
        withRemotePage(Reply.STALLED) { requests ->
            await { at(0, 0) && reader.findViewById<View>(R.id.retry)?.isShown == true }
            assertEquals(1, requests.get())
            await(timeoutMillis = 35_000) { pageReady() }
            assertEquals(2, requests.get())
        }

    @Test fun refreshFailureStillLetsTheReaderOpenTheCatalogueAndChangeChapter() {
        cache(0, missingImages = true)
        cache(1)
        ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
            scenario.await { at(0, 0) && reader.findViewById<View>(R.id.retry)?.isShown == true }
            scenario.tapRefresh()
            scenario.await { findViewById<View>(R.id.tv_retry).isShown }
            onView(withId(R.id.fl_loading)).perform(click())
            scenario.awaitToolbar()
            openChapterMenu()
            onView(withText("2  Chapter 1")).perform(click())
            scenario.await { at(1, 0) }
        }
    }

    @Test fun refreshingAChapterRemovedFromTheCatalogueShowsRetryInsteadOfLoadingForever() {
        cache(0)
        ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
            scenario.await { at(0, 0) }
            appDb.bookChapterDao.delByBook(id)
            scenario.tapRefresh()
            scenario.await { findViewById<View>(R.id.tv_retry).isShown }
            onView(withId(R.id.fl_loading)).perform(click())
            scenario.awaitToolbar()
        }
    }

    @Test fun menuCanOpenDuringRefreshAndReopenAfterNewPagesArrive() {
        // The source supplies one image in a volume entry. Its old cached body has three pages.
        appDb.bookSourceDao.insert(BookSource(bookSourceUrl = id, ruleContent = ContentRule(content = "body@html")))
        try {
            chapters[0].apply {
                isVolume = true
                url = title
                tag = "<img src=\"${File(directory, "2.png").absolutePath}\">"
            }
            appDb.bookChapterDao.delByBook(id)
            appDb.bookChapterDao.insert(*chapters.toTypedArray())
            cache(0)
            cache(1)
            ActivityScenario.launch<ReadMangaActivity>(intent()).use { scenario ->
                scenario.await { at(0, 0) && ReadManga.curMangaChapter?.imageCount == 3 }
                // Hold the UI delivery of the refreshed content so the loading screen can be tapped deterministically.
                scenario.onActivity { activity ->
                    ReadManga.register(object : ReadManga.Callback by activity { override fun upContent() = Unit })
                }
                try {
                    scenario.tapRefresh()
                    scenario.await { findViewById<View>(R.id.ll_loading).isShown && ReadManga.curMangaChapter?.imageCount == 1 }
                    onView(withId(R.id.fl_loading)).perform(click())
                    scenario.awaitToolbar()
                    openChapterMenu()
                    scenario.await { findViewById<View>(R.id.bottom_menu).isShown }
                } finally {
                    scenario.onActivity { activity -> ReadManga.register(activity); activity.upContent() }
                }
                scenario.await { at(0, 0) && ReadManga.curMangaChapter?.imageCount == 1 &&
                    reader.findViewById<View>(R.id.fl_progress)?.visibility == View.GONE }
                onView(withContentDescription("关闭面板")).perform(click())
                onView(withId(R.id.vw_menu_bg)).perform(click())
                scenario.await { !findViewById<View>(R.id.manga_menu).isShown }
                onView(withId(R.id.webtoon_frame)).perform(click())
                scenario.awaitToolbar()
            }
        } finally {
            appDb.bookSourceDao.delete(id)
        }
    }

    private fun ActivityScenario<ReadMangaActivity>.scrollBackTo(target: Int) = await {
        if (ReadManga.durChapterIndex == target) true
        else {
            reader.scrollBy(0, -reader.height / 2)
            false
        }
    }

    private fun ActivityScenario<ReadMangaActivity>.await(
        timeoutMillis: Long = 15_000,
        check: ReadMangaActivity.() -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            onActivity { ready = check(it) }
            if (ready) return
            SystemClock.sleep(40)
        }
        throw AssertionError("Timed out at chapter ${ReadManga.durChapterIndex}, page ${ReadManga.durChapterPos}, previous=${ReadManga.prevMangaChapter?.chapter?.index}")
    }
}
