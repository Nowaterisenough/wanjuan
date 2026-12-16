package io.wanjuan.app.help

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import io.wanjuan.app.ui.widget.image.CoverCropCalculator
import io.wanjuan.app.utils.MD5Utils
import io.wanjuan.app.utils.compressPreservingAlpha
import io.wanjuan.app.utils.preferredCoverExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

object CoverThumbnailCache {

    private const val thumbWidth = 240
    private const val thumbHeight = 320
    private const val dirName = "cover_thumbs_v4"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun file(context: Context, key: String?, extension: String): File? {
        if (key.isNullOrBlank()) return null
        val dir = File(context.cacheDir, dirName)
        return File(dir, "${MD5Utils.md5Encode(key)}.$extension")
    }

    fun existing(context: Context, key: String?): File? {
        if (key.isNullOrBlank()) return null
        return listOf("png", "jpg")
            .asSequence()
            .mapNotNull { file(context, key, it) }
            .firstOrNull { it.exists() && it.length() > 0L }
    }

    fun saveAsync(context: Context, key: String?, drawable: Drawable) {
        if (key.isNullOrBlank()) return
        val source = (drawable as? BitmapDrawable)?.bitmap ?: return
        if (source.isRecycled) return
        val size = CoverCropCalculator.fitWithin(
            maxWidth = thumbWidth,
            maxHeight = thumbHeight,
            drawableWidth = source.width,
            drawableHeight = source.height
        ) ?: return
        // Glide may reuse the source as soon as the view is rebound. Only queue owned pixels.
        val thumb = runCatching {
            if (size.width == source.width && size.height == source.height) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(source, size.width, size.height, true)
            }
        }.getOrNull() ?: return
        val appContext = context.applicationContext
        scope.launch {
            try {
                val extension = thumb.preferredCoverExtension()
                val target = file(appContext, key, extension) ?: return@launch
                if (target.length() > 0L) return@launch
                target.parentFile?.mkdirs()
                val temp = File.createTempFile("cover-", ".tmp", target.parentFile)
                try {
                    if (FileOutputStream(temp).use { thumb.compressPreservingAlpha(it, 86) }) {
                        temp.renameTo(target)
                    }
                } finally {
                    temp.delete()
                }
            } catch (_: java.io.IOException) {
                // A missing thumbnail can be regenerated on the next load.
            } finally {
                thumb.recycle()
            }
        }
    }
}
