package io.wanjuan.app.help.webView

import org.junit.Assert.assertEquals
import org.junit.Test

class TestWebViewPreload {
    @Test
    fun insertsIntoFirstHeadAndPreservesAttributes() {
        val html = "<HEAD lang='zh'><title>书</title></HEAD><body></body>"
        val expected = "<HEAD lang='zh'><script></script><title>书</title></HEAD><body></body>"
        assertEquals(expected, WebViewPreload.insertScript(html, false, "<script></script>"))
    }

    @Test
    fun missingHeadRetainsTheOriginalFallbackForEachCaller() {
        for (html in listOf("", "<body>正文</body>", "<head")) {
            assertEquals(html, WebViewPreload.insertScript(html, false, "tag"))
            assertEquals("tag$html", WebViewPreload.insertScript(html, true, "tag"))
        }
    }
}
