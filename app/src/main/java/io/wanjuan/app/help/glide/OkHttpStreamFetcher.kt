package io.wanjuan.app.help.glide

import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.util.ContentLengthInputStream
import com.script.rhino.runScriptWithContext
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.entities.BaseSource
import io.wanjuan.app.exception.NoStackTraceException
import io.wanjuan.app.help.glide.progress.MangaProgressKey
import io.wanjuan.app.help.glide.progress.ProgressManager
import io.wanjuan.app.help.http.addHeaders
import io.wanjuan.app.help.http.okHttpClient
import io.wanjuan.app.help.http.okHttpClientManga
import io.wanjuan.app.help.source.SourceHelp
import io.wanjuan.app.model.ReadManga
import io.wanjuan.app.model.analyzeRule.AnalyzeUrl
import io.wanjuan.app.utils.ImageUtils
import io.wanjuan.app.utils.isWifiConnect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import splitties.init.appCtx
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap


class OkHttpStreamFetcher(
    private val url: GlideUrl,
    private val options: Options,
) :
    DataFetcher<InputStream>, okhttp3.Callback {
    private var stream: InputStream? = null
    private var responseBody: ResponseBody? = null
    private var callback: DataFetcher.DataCallback<in InputStream>? = null
    private var source: BaseSource? = null
    private val manga = options.get(OkHttpModelLoader.mangaOption) == true
    private val coroutineContext = SupervisorJob()
    private val coroutineScope = CoroutineScope(coroutineContext)
    private lateinit var analyzedUrl: GlideUrl

    private val fallbackLifecycle = MangaImageFallbackLifecycle(
        onConnecting = { ProgressManager.notifyConnecting(url.toStringUrl()) },
        onDataReady = { downloaded ->
            // The download can disappear from the cache before Glide opens it.
            val input = try {
                downloaded.file.inputStream()
            } catch (e: IOException) {
                callback?.onLoadFailed(e)
                null
            }
            input?.let { onStreamReady(it, downloaded.file.length()) }
        },
        onLoadFailed = { error ->
            callback?.onLoadFailed(error as? Exception ?: IOException(error))
        },
    )

    @Volatile
    private var call: Call? = null

    companion object {
        private val failUrl = ConcurrentHashMap.newKeySet<String>()
    }

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        if (!manga && failUrl.contains(url.toStringUrl())) {
            callback.onLoadFailed(NoStackTraceException("跳过加载失败的图片"))
            return
        }
        val loadOnlyWifi = options.get(OkHttpModelLoader.loadOnlyWifiOption) ?: false
        if (loadOnlyWifi && !appCtx.isWifiConnect) {
            callback.onLoadFailed(NoStackTraceException("只在wifi加载图片"))
            return
        }

        this.callback = callback
        try {
            startRequest()
        } catch (e: Exception) {
            if (coroutineContext.isActive) callback.onLoadFailed(e)
        }
    }

    private fun startRequest() {
        source = SourceHelp.getSource(options.get(OkHttpModelLoader.sourceOriginOption))
        val analyzeUrl = AnalyzeUrl(
            url.toString(),
            source = source,
            coroutineContext = coroutineContext
        )
        analyzedUrl = analyzeUrl.getGlideUrl()
        val fallbackUrls = analyzeUrl.getFallbackUrls()
        if (manga && fallbackUrls.isNotEmpty()) {
            loadMangaWithFallback(fallbackUrls, analyzeUrl.getFallbackTimeout())
            return
        }

        val requestBuilder = Request.Builder().url(analyzedUrl.toStringUrl())
        requestBuilder.addHeaders(analyzedUrl.headers)
        if (manga) {
            requestBuilder.tag(MangaProgressKey::class.java, MangaProgressKey(url.toStringUrl()))
        }
        val request: Request = requestBuilder.build()
        call = if (manga) {
            okHttpClientManga.newCall(request)
        } else {
            okHttpClient.newCall(request)
        }
        call?.enqueue(this)
    }

    override fun cleanup() {
        coroutineContext.cancel()
        fallbackLifecycle.cancel()
        kotlin.runCatching {
            stream?.close()
        }
        responseBody?.close()
        callback = null
    }

    override fun cancel() {
        coroutineContext.cancel()
        fallbackLifecycle.cancel()
        call?.cancel()
    }

    override fun getDataClass(): Class<InputStream> {
        return InputStream::class.java
    }

    override fun getDataSource(): DataSource {
        return DataSource.REMOTE
    }

    override fun onFailure(call: Call, e: IOException) {
        callback?.onLoadFailed(e)
    }

    override fun onResponse(call: Call, response: Response) {
        responseBody = response.body
        val responseError = try {
            ImageResponseError.from(response)
        } catch (error: IOException) {
            error
        }
        if (responseError != null) {
            if (!manga && response.code in setOf(404, 410)) {
                failUrl.add(url.toStringUrl())
            }
            callback?.onLoadFailed(responseError)
            return
        }
        if (ImageUtils.skipDecode(source, !manga)) {
            onStreamReady(responseBody!!.byteStream())
            return
        }
        coroutineScope.launch(IO) {
            // A truncated response can throw while reading bytes, before the image rule runs.
            // Glide needs a terminal callback even when the decode coroutine fails immediately.
            val decodeResult = try {
                runScriptWithContext(coroutineContext) {
                    if (manga) {
                        ImageUtils.decode(
                            url.toString(), response.body.bytes(), isCover = false, source, ReadManga.book
                        )?.inputStream()
                    } else {
                        ImageUtils.decode(
                            analyzedUrl.toStringUrl(), response.body.byteStream(), isCover = true, source
                        )
                    }
                }
            } catch (e: Exception) {
                if (isActive) callback?.onLoadFailed(e)
                return@launch
            }
            if (isActive) onStreamReady(decodeResult) else decodeResult?.close()
        }
    }

    private fun loadMangaWithFallback(
        fallbackUrls: List<String>,
        fallbackTimeout: Long,
    ) {
        val requestChain = MangaImageRequestChain(
            urls = listOf(analyzedUrl.toStringUrl()) + fallbackUrls,
            headers = analyzedUrl.headers.toMap(),
            readTimeoutMillis = fallbackTimeout,
            progressUrl = url.toStringUrl(),
        )
        val downloader = MangaImageFallbackDownloader(
            baseClient = okHttpClientManga,
            createTempFile = ::createMangaTempFile,
            onConnecting = { fallbackLifecycle.notifyConnecting() },
            onAttemptFailed = ::logFallbackFailure,
        )

        if (!fallbackLifecycle.start(downloader::cancel)) return
        coroutineScope.launch(IO) {
            var downloaded: DownloadedMangaImage? = null
            try {
                downloaded = downloader.download(requestChain, ::prepareMangaImage)
                fallbackLifecycle.deliverSuccess(downloaded)
                downloaded = null
            } catch (error: Throwable) {
                fallbackLifecycle.deliverFailure(error)
            } finally {
                downloaded?.file?.delete()
            }
        }
    }

    private fun createMangaTempFile(): File =
        File.createTempFile("manga_fallback_", ".img", appCtx.cacheDir)

    private fun prepareMangaImage(
        candidate: DownloadedMangaImage,
        files: MangaImagePreparationFiles,
    ): DownloadedMangaImage? {
        if (ImageUtils.skipDecode(source, isCover = false)) return candidate
        val decoded = decodeMangaImageWithContext(
            coroutineContext = coroutineContext,
            src = url.toString(),
            candidate = candidate,
            files = files,
        ) { src, bytes ->
            ImageUtils.decode(src, bytes, false, source, ReadManga.book)
        } ?: return null
        return candidate.copy(file = files.write(decoded))
    }

    private fun logFallbackFailure(host: String, error: Throwable) {
        val statusCode = Regex("^HTTP (\\d{3})$").matchEntire(error.message.orEmpty())
            ?.groupValues?.get(1)
        AppLog.putDebug("漫画图片候选加载失败 host=$host reason=${statusCode ?: error.javaClass.simpleName}")
    }

    private fun onStreamReady(inputStream: InputStream?, contentLength: Long? = null): InputStream? {
        if (inputStream == null) {
            if (!manga) {
                failUrl.add(url.toStringUrl())
            }
            callback?.onLoadFailed(NoStackTraceException(if (manga) "漫画图片解密失败" else "封面二次解密失败"))
        } else {
            val resolvedContentLength: Long = contentLength ?:
                if (inputStream is ByteArrayInputStream) inputStream.available().toLong()
                else responseBody!!.contentLength()
            stream = ContentLengthInputStream.obtain(inputStream, resolvedContentLength)
            callback?.onDataReady(stream)
        }
        return stream
    }

}
