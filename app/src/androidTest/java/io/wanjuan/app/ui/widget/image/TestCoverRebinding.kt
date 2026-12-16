package io.wanjuan.app.ui.widget.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bumptech.glide.Glide
import io.wanjuan.app.help.CoverThumbnailCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TestCoverRebinding {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun cachedThumbnailKeepsOriginalPixelsWhenGlideReusesBitmap() {
        val key = "cover-reuse-${System.nanoTime()}"
        val source = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        source.setPixel(0, 0, Color.TRANSPARENT)
        CoverThumbnailCache.saveAsync(context, key, BitmapDrawable(context.resources, source))
        source.eraseColor(Color.BLUE)
        val file = runBlocking {
            withTimeout(5000) {
                while (CoverThumbnailCache.existing(context, key) == null) delay(10)
                requireNotNull(CoverThumbnailCache.existing(context, key))
            }
        }
        try {
            val cached = BitmapFactory.decodeFile(file.path)
            assertEquals(Color.RED, cached.getPixel(120, 160))
            assertEquals(Color.TRANSPARENT, cached.getPixel(0, 0))
            assertEquals(Color.BLUE, source.getPixel(120, 160))
        } finally {
            source.recycle()
            file.delete()
        }
    }

    @Test
    fun returningToFirstBookWhileSecondLoadsShowsFirstCover() {
        val first = coverFile(Color.RED)
        val second = coverFile(Color.BLUE)
        lateinit var view: BookshelfCoverImageView
        fun bind(file: File, finished: CountDownLatch) {
            view.load(
                path = file.path,
                name = file.name,
                sourceOrigin = "test",
                forcePath = true,
                onLoadFinish = { finished.countDown() }
            )
        }
        try {
            val initial = CountDownLatch(1)
            instrumentation.runOnMainSync {
                view = BookshelfCoverImageView(context)
                bind(first, initial)
            }
            assertTrue(initial.await(5, TimeUnit.SECONDS))
            val rebound = CountDownLatch(1)
            instrumentation.runOnMainSync {
                assertEquals(Color.RED, (view.drawable as BitmapDrawable).bitmap.getPixel(0, 0))
                // The second file is new, so Glide cannot finish decoding it on this main-loop turn.
                bind(second, rebound)
                bind(first, rebound)
            }
            assertTrue(rebound.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertEquals(Color.RED, (view.drawable as BitmapDrawable).bitmap.getPixel(0, 0))
                assertEquals(first.path, view.bitmapPath)
            }
        } finally {
            instrumentation.runOnMainSync { Glide.with(context).clear(view) }
            first.delete()
            second.delete()
        }
    }

    private fun coverFile(color: Int): File {
        val file = File.createTempFile("cover-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }
}
