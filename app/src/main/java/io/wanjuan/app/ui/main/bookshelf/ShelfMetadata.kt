package io.wanjuan.app.ui.main.bookshelf

import androidx.core.view.isVisible
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ItemBookshelfListBinding
import io.wanjuan.app.help.book.simulatedTotalChapterNum

/** Both shelf styles use this row, including when binding a partial update. */
internal fun ItemBookshelfListBinding.updateShelfMetadata(book: Book) {
    val hasAuthor = book.author.isNotBlank()
    rowAuthor.isVisible = hasAuthor || tvLastUpdateTime.text.isNotBlank()
    ivAuthor.isVisible = hasAuthor
    rowRead.isVisible = !book.durChapterTitle.isNullOrBlank()
    rowLast.isVisible = !book.latestChapterTitle.isNullOrBlank()
    val chapters = book.simulatedTotalChapterNum()
    chapterProgress.isVisible = chapters > 1 && rowRead.isVisible
    if (chapterProgress.isVisible) {
        chapterProgress.max = chapters
        chapterProgress.progress = (book.durChapterIndex + 1).coerceIn(0, chapters)
    }
}
