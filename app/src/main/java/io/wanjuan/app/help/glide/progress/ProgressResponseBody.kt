package io.wanjuan.app.help.glide.progress

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import okhttp3.MediaType
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.IOException
import kotlin.jvm.Throws

internal class ProgressThrottle {
    private var sentBytes = 0L
    private var sentAt = 0L

    fun shouldPost(now: Long, read: Long, total: Long, eof: Boolean): Boolean {
        if (read <= sentBytes) return false
        val finished = eof || (total > 0 && read >= total)
        if (!finished && sentBytes > 0 && now - sentAt < 125L) return false
        sentBytes = read
        sentAt = now
        return true
    }
}

class ProgressResponseBody internal constructor(
    private val url: String,
    private val internalProgressListener: InternalProgressListener?,
    private val responseBody: ResponseBody
) : ResponseBody() {
    private var bufferedSource: BufferedSource? = null
    override fun contentType(): MediaType? {
        return responseBody.contentType()
    }

    override fun contentLength(): Long {
        return responseBody.contentLength()
    }

    override fun source(): BufferedSource {
        if (bufferedSource == null) {
            bufferedSource = source(responseBody.source()).buffer()
        }
        return bufferedSource!!
    }

    private fun source(source: Source): Source {
        val listener = internalProgressListener ?: return source
        val transfer = (listener as? ProgressListenerRegistry)?.Transfer(url)
        val length = contentLength()
        val throttle = ProgressThrottle()
        return object : ForwardingSource(source) {
            var totalBytesRead: Long = 0

            @Throws(IOException::class)
            override fun read(sink: Buffer, byteCount: Long): Long {
                val bytesRead = super.read(sink, byteCount)
                val now = SystemClock.uptimeMillis()
                if (bytesRead > 0) {
                    totalBytesRead += bytesRead
                    if (transfer?.recordRead(now) == false) return bytesRead
                }
                val read = totalBytesRead
                if (throttle.shouldPost(now, read, length, bytesRead == -1L)) {
                    if (transfer != null) transfer.postProgress(read, length)
                    else mainThreadHandler.post { listener.onProgress(url, read, length) }
                }
                return bytesRead
            }
        }
    }

    interface InternalProgressListener {
        fun onProgress(url: String, bytesRead: Long, totalBytes: Long)
    }

    companion object {
        private val mainThreadHandler = Handler(Looper.getMainLooper())
    }

}
