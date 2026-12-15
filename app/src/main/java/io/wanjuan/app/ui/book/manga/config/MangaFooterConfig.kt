package io.wanjuan.app.ui.book.manga.config

import android.content.Context
import androidx.annotation.Keep
import io.wanjuan.app.R
import io.wanjuan.app.ui.widget.ReaderInfoBarView

@Keep
data class MangaFooterConfig(
    var hideChapterLabel: Boolean = false,
    var hideChapter: Boolean = false,
    var hidePageNumberLabel: Boolean = false,
    var hidePageNumber: Boolean = false,
    var hideProgressRatioLabel: Boolean = false,
    var hideProgressRatio: Boolean = false,
    var footerOrientation: Int = ReaderInfoBarView.ALIGN_LEFT,//默认靠左
    var hideFooter: Boolean = false,
    var hideChapterName: Boolean = false,
) {
    fun formatLabel(context: Context, name: String, page: String, chapter: String, ratio: String): String =
        buildList {
            if (!hideChapterName && name.isNotBlank()) add(name)
            if (!hidePageNumber) add(if (hidePageNumberLabel) page else context.getString(R.string.manga_check_page_number) + page)
            if (!hideChapter) add(if (hideChapterLabel) chapter else context.getString(R.string.manga_check_chapter) + chapter)
            if (!hideProgressRatio) add(if (hideProgressRatioLabel) ratio else context.getString(R.string.manga_check_progress) + ratio)
        }.joinToString(" ")
}
