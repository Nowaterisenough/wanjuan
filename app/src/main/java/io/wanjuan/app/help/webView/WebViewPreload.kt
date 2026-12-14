package io.wanjuan.app.help.webView

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import io.wanjuan.app.help.http.newCallResponse
import io.wanjuan.app.help.http.okHttpClient
import io.wanjuan.app.help.http.text
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.JS_INJECTION
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.JS_URL
import kotlinx.coroutines.CancellationException

/** Page-specific URL and script policies stay with each WebViewClient. */
internal object WebViewPreload {
    fun script(preloadJs: String?): WebResourceResponse {
        val source = "(() => {$JS_INJECTION\n${preloadJs.orEmpty()}\n})();"
        return WebResourceResponse("text/javascript", "utf-8", source.byteInputStream())
    }

    fun insertScript(html: String, prependIfMissing: Boolean, tag: String = JS_URL): String {
        val head = html.indexOf("<head", ignoreCase = true)
        val end = if (head >= 0) html.indexOf('>', head) else -1
        return when {
            end >= 0 -> StringBuilder(html).insert(end + 1, tag).toString()
            prependIfMissing -> tag + html
            else -> html
        }
    }

    suspend fun fetch(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        return try {
            val cookies = CookieManager.getInstance()
            val cookie = cookies.getCookie(url)
            okHttpClient.newCallResponse {
                url(url)
                method(request.method, null)
                if (!cookie.isNullOrEmpty()) addHeader("Cookie", cookie)
                request.requestHeaders?.forEach { (key, value) -> addHeader(key, value) }
            }.use { response ->
                response.headers("Set-Cookie").forEach { cookies.setCookie(url, it) }
                val type = response.body.contentType()
                val mime = type?.toString()?.substringBefore(';') ?: "text/html"
                val charset = type?.charset() ?: Charsets.UTF_8
                val html = insertScript(response.body.text(), prependIfMissing = false)
                WebResourceResponse(mime, charset.name(), html.byteInputStream(charset))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // Let WebView handle the original request.
        }
    }
}
