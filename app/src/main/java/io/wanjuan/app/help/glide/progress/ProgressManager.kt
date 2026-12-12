package io.wanjuan.app.help.glide.progress

import android.os.Handler
import android.os.Looper
import io.wanjuan.app.model.analyzeRule.AnalyzeUrl
import java.util.concurrent.ConcurrentHashMap

private class Registration(val listener: OnProgressListener)

internal class ProgressListenerRegistry(
    private val postConnecting: (() -> Unit) -> Unit,
) : ProgressResponseBody.InternalProgressListener {
    private val listenersMap = ConcurrentHashMap<String, List<Registration>>()

    override fun onProgress(url: String, bytesRead: Long, totalBytes: Long) {
        if (listenersMap.isEmpty()) return
        val key = normalize(url)
        val registrations = listenersMap[key] ?: return
        val percentage = if (totalBytes > 0L) (bytesRead * 100.0 / totalBytes).toInt() else 0
        val isComplete = totalBytes > 0L && bytesRead >= totalBytes
        if (isComplete) listenersMap.remove(key, registrations)
        registrations.forEach { registration ->
            registration.listener.invoke(isComplete, percentage, bytesRead, totalBytes)
        }
    }

    // The same page can be attached in both columns. Each holder owns only its registration.
    fun addListener(url: String, listener: OnProgressListener): () -> Unit {
        if (url.isEmpty()) return {}
        val key = normalize(url)
        val registration = Registration(listener)
        listenersMap.compute(key) { _, current -> current.orEmpty() + registration }
        postConnecting {
            if (registration in listenersMap[key].orEmpty()) listener(false, 0, 0, 0)
        }
        return {
            listenersMap.computeIfPresent(key) { _, current ->
                (current - registration).ifEmpty { null }
            }
        }
    }

    fun notifyConnecting(url: String) {
        if (url.isEmpty()) return
        val key = normalize(url)
        val registrations = listenersMap[key].orEmpty()
        postConnecting {
            registrations.forEach { registration ->
                if (registration in listenersMap[key].orEmpty()) {
                    registration.listener(false, 0, 0, 0)
                }
            }
        }
    }

    fun removeListener(url: String) {
        if (url.isNotEmpty()) {
            listenersMap.remove(normalize(url))
        }
    }

    fun getProgressListener(url: String): OnProgressListener? {
        return listenersMap[normalize(url)]?.lastOrNull()?.listener
    }

    private fun normalize(url: String): String {
        val urlMatcher = AnalyzeUrl.paramPattern.matcher(url)
        return if (urlMatcher.find()) {
            url.take(urlMatcher.start())
        } else {
            url
        }
    }
}

/**
 * 进度监听器管理类
 * 加入图片加载进度监听，加入Https支持
 */
object ProgressManager {
    private val mainThreadHandler by lazy { Handler(Looper.getMainLooper()) }
    private val registry = ProgressListenerRegistry { action ->
        mainThreadHandler.post(action)
    }

    val LISTENER: ProgressResponseBody.InternalProgressListener = registry

    fun addListener(url: String, listener: OnProgressListener): () -> Unit =
        registry.addListener(url, listener)

    fun notifyConnecting(url: String) {
        registry.notifyConnecting(url)
    }

    fun removeListener(url: String) {
        registry.removeListener(url)
    }

    fun getProgressListener(url: String): OnProgressListener? {
        return registry.getProgressListener(url)
    }
}
