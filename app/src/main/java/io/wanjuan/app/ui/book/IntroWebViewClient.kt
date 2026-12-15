package io.wanjuan.app.ui.book

import android.graphics.Bitmap
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import io.wanjuan.app.R
import io.wanjuan.app.help.webView.WebJsExtensions.Companion.getInjectionString
import io.wanjuan.app.ui.association.OnLineImportActivity
import io.wanjuan.app.utils.longSnackbar
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.startActivity

internal class IntroWebViewClient(
    private val root: View,
    private val onLoaded: () -> Unit
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return true
        when (uri.scheme) {
            "http", "https" -> return false
            "wanjuan", "yuedu" -> root.context.startActivity<OnLineImportActivity> { data = uri }
            else -> root.longSnackbar(R.string.jump_to_another_app, R.string.confirm) {
                root.context.openUrl(uri)
            }
        }
        return true
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        view?.evaluateJavascript(getInjectionString, null)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        view?.post { onLoaded() }
    }
}
