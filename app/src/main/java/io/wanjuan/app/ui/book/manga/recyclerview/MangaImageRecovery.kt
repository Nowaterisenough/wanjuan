package io.wanjuan.app.ui.book.manga.recyclerview

import android.os.SystemClock
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.load.HttpException
import io.wanjuan.app.exception.SourceAccessException
import io.wanjuan.app.help.glide.progress.OnProgressListener
import io.wanjuan.app.help.glide.progress.ProgressManager
import io.wanjuan.app.utils.isAbsUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Only watch the current binding while the page is attached and the reader is in the foreground. */
internal class MangaImageRecovery(
    private val view: View,
    private val retry: (Int) -> Unit,
) : View.OnAttachStateChangeListener {
    private var pending: (suspend () -> Unit)? = null
    private var job: Job? = null

    init {
        view.addOnAttachStateChangeListener(this)
    }

    fun loading(url: String, attempt: Int, showRetry: () -> Unit, progress: OnProgressListener) {
        clear()
        if (!url.isAbsUrl()) return
        schedule {
            var lastProgress = SystemClock.uptimeMillis()
            val unsubscribe = ProgressManager.addListener(url) { complete, percent, read, total ->
                lastProgress = SystemClock.uptimeMillis()
                progress(complete, percent, read, total)
            }
            try {
                // Measure inactivity, not total download time. Slow transfers may still be healthy.
                suspend fun awaitIdle(timeout: Long) {
                    while (true) {
                        val lastActivity = maxOf(lastProgress, ProgressManager.lastReadAt(url))
                        val remaining = lastActivity + timeout - SystemClock.uptimeMillis()
                        if (remaining <= 0L) return
                        delay(remaining)
                    }
                }
                awaitIdle(SHOW_RETRY_AFTER_MS)
                showRetry()
                if (attempt >= RETRY_DELAYS.size) awaitCancellation()
                awaitIdle(STALLED_AFTER_MS)
                retry(attempt + 1)
            } finally {
                unsubscribe()
            }
        }
    }

    fun failed(url: String, attempt: Int, causes: List<Throwable>, onRetry: () -> Unit) {
        clear()
        val delayMillis = RETRY_DELAYS.getOrNull(attempt) ?: return
        if (!url.isAbsUrl() || causes.any(::requiresManualRetry)) return
        schedule {
            delay(delayMillis)
            onRetry()
        }
    }

    private fun requiresManualRetry(cause: Throwable): Boolean =
        cause is SourceAccessException || cause is HttpException &&
            cause.statusCode in 400..499 && cause.statusCode != 408

    fun clear() {
        pending = null
        job?.cancel()
        job = null
    }

    private fun schedule(action: suspend () -> Unit) {
        pending = action
        if (view.isAttachedToWindow) onViewAttachedToWindow(view)
    }

    override fun onViewAttachedToWindow(v: View) {
        val action = pending ?: return
        val owner = v.findViewTreeLifecycleOwner() ?: return
        job = owner.lifecycleScope.launch {
            // A paused reader can remain STARTED for the whole transition to another screen.
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { action() }
        }
    }

    override fun onViewDetachedFromWindow(v: View) {
        job?.cancel()
        job = null
    }

    private companion object {
        const val SHOW_RETRY_AFTER_MS = 8_000L
        const val STALLED_AFTER_MS = 30_000L
        val RETRY_DELAYS = longArrayOf(1_000L, 3_000L)
    }
}
