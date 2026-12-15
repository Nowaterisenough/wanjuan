package io.wanjuan.app.ui.book.searchContent

import android.text.Spanned
import androidx.core.text.HtmlCompat
import io.wanjuan.app.help.config.AppConfig

data class SearchResult(
    val resultCount: Int = 0,
    val resultCountWithinChapter: Int = 0,
    val resultText: String = "",
    val chapterTitle: String = "",
    val query: String = "",
    val pageSize: Int = 0,
    val chapterIndex: Int = 0,
    val pageIndex: Int = 0,
    val queryIndexInResult: Int = 0,
    val queryIndexInChapter: Int = 0,
    val isRegex: Boolean = false,
    val matchLength: Int = query.length,
    val original: Boolean = false,
    val range: ContentSearchRange = ContentSearchRange.ALL
) {
    fun getHtmlCompat(textColor: String, accentColor: String): Spanned {
        val start = queryIndexInResult.coerceIn(0, resultText.length)
        val end = (start + matchLength).coerceAtMost(resultText.length)
        val eink = AppConfig.isEInkMode
        fun styled(value: String, highlight: Boolean): String {
            val text = android.text.TextUtils.htmlEncode(value)
            if (eink) return if (highlight) "<u>$text</u>" else text
            val color = if (highlight) accentColor else textColor
            return "<font color=#$color>$text</font>"
        }
        val html = buildString {
            if (query.isNotEmpty()) {
                append(styled(chapterTitle, true))
                append("<br>")
            }
            append(styled(resultText.take(start), false))
            append(styled(resultText.substring(start, end), true))
            append(styled(resultText.substring(end), false))
        }
        return HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
    }
}
