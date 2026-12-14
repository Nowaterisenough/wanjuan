package io.wanjuan.app.ui.book

import android.os.SystemClock
import android.view.MotionEvent
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.ui.book.manga.MangaProgressMinimapView
import io.wanjuan.app.ui.book.read.ChapterProgressMinimapView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestProgressMinimapTouch {
    @Test
    fun bothReadersKeepFingerOffsetAndOnlyCommitRealDrags() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            val context = ContextThemeWrapper(ins.targetContext, R.style.AppTheme_Light)
            val text = ChapterProgressMinimapView(context).apply { updateProgress(4, 0) }
            val manga = MangaProgressMinimapView(context).apply { updateProgress(4, 0, 0f) }
            var finishes = 0
            manga.onProgressDragFinished = { finishes++ }
            listOf(text, manga).forEach { bar ->
                bar.layout(0, 0, 100, 1200)
                val previews = mutableListOf<Float>()
                val commits = mutableListOf<Float>()
                bar.onProgressChanging = {
                    assertTrue(bar.shouldPreservePanelPosition())
                    if (bar === manga) assertTrue(manga.isDraggingProgress())
                    previews.add(it)
                }
                bar.onProgressChanged = { commits.add(it) }
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, y: Float) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, 50f, y, 0)
                    try { assertTrue(bar.dispatchTouchEvent(event)) } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, 50f)
                send(MotionEvent.ACTION_MOVE, 51f)
                send(MotionEvent.ACTION_UP, 51f)
                assertTrue(previews.isEmpty())
                assertTrue(commits.isEmpty())
                send(MotionEvent.ACTION_DOWN, 600f)
                assertEquals(.5f, previews.last(), .001f)
                send(MotionEvent.ACTION_CANCEL, 600f)
                assertTrue(commits.isEmpty())
                assertFalse(bar.shouldPreservePanelPosition())
                send(MotionEvent.ACTION_DOWN, 50f)
                send(MotionEvent.ACTION_MOVE, 950f)
                assertEquals(1f, previews.last(), .001f)
                send(MotionEvent.ACTION_MOVE, 500f)
                assertEquals(.5f, previews.last(), .001f)
                assertTrue(commits.isEmpty())
                send(MotionEvent.ACTION_UP, 500f)
                assertEquals(.5f, commits.single(), .001f)
                bar.clearPinnedProgressRatio()
                assertFalse(bar.shouldPreservePanelPosition())
            }
            assertEquals(2, finishes)
        }
    }
}
