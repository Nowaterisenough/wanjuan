package io.wanjuan.app.ui.main.bookshelf

import android.content.res.ColorStateList
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ViewShelfResumeBinding
import io.wanjuan.app.databinding.ItemBookshelfGridBinding
import io.wanjuan.app.help.book.simulatedTotalChapterNum
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.book.info.BookInfoActivity
import io.wanjuan.app.ui.widget.RoundedTagBarView
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.startActivityForBook

internal enum class ShelfFilter(val title: Int) {
    ALL(R.string.bookshelf_tag_all), READING(R.string.shelf_reading),
    UNREAD(R.string.shelf_unread), FINISHED(R.string.shelf_finished);

    fun accepts(book: Book) = this == ALL || book.shelfStatus == this
}

private val Book.shelfStatus: ShelfFilter
    get() = when {
        durChapterPos == 0 && durChapterIndex == 0 && durChapterTitle.isNullOrBlank() -> ShelfFilter.UNREAD
        totalChapterNum > 0 && durChapterIndex >= totalChapterNum - 1 -> ShelfFilter.FINISHED
        else -> ShelfFilter.READING
    }

internal fun ViewShelfResumeBinding.showShelf(
    owner: Fragment,
    books: List<Book>,
    selected: ShelfFilter,
    onFilter: (ShelfFilter) -> Unit
) {
    val context = root.context
    val book = books.asSequence().filter { it.shelfStatus != ShelfFilter.UNREAD }
        .maxByOrNull { it.durChapterTime } ?: books.firstOrNull()
    root.isVisible = book != null
    if (book == null) return
    readingState.isVisible = true
    readingState.useUnderlineStyle()
    readingState.submitItems(ShelfFilter.entries.map {
        RoundedTagBarView.Item(context.getString(it.title))
    }, selected.ordinal)
    readingState.setOnTagClickListener { index ->
        readingState.setSelectedIndex(index, smooth = true)
        onFilter(ShelfFilter.entries[index])
    }
    resumeContent.isVisible = context.resources.configuration.screenHeightDp >= 560
    if (!resumeContent.isVisible) return
    val started = book.shelfStatus != ShelfFilter.UNREAD
    resumeCover.load(book, fragment = owner)
    resumeCover.contentDescription = book.name
    resumeTitle.text = book.name
    resumeAuthor.text = book.author
    resumeAuthor.isVisible = book.author.isNotBlank()
    resumeChapter.text = if (started) book.durChapterTitle else null
    resumeChapter.isVisible = resumeChapter.text.isNotBlank()
    val total = book.simulatedTotalChapterNum()
    resumeProgress.isVisible = started && total > 1
    resumeProgress.max = total.coerceAtLeast(1)
    resumeProgress.progress = (book.durChapterIndex + 1).coerceIn(0, resumeProgress.max)
    resumeProgress.progressTintList = ColorStateList.valueOf(WindowStyle.accent(context))
    val fill = WindowStyle.selectionFill(context)
    resumeOpen.background = WindowStyle.filledBackground(fill, 24f.dpToPx())
    resumeOpen.setTextColor(WindowStyle.onFill(fill))
    resumeOpen.setText(if (started) R.string.continue_read else R.string.start_read)
    resumeOpen.setOnClickListener { owner.startActivityForBook(book) }
    for (view in listOf(resumeCover, resumeTitle)) {
        view.setOnClickListener {
            owner.startActivity<BookInfoActivity> {
                putExtra("name", book.name)
                putExtra("author", book.author)
            }
        }
    }
    if (AppConfig.isEInkMode) {
        resumeCover.rotationY = 0f
        resumeCover.rotation = 0f
        resumeCover.elevation = 0f
    } else if (resumeOpen.stateListAnimator == null) {
        GlassStyle.pressFeedback(resumeOpen)
        GlassStyle.pressFeedback(resumeCover)
    }
}

internal fun ItemBookshelfGridBinding.bindCaption(book: Book, show: Boolean) {
    gridMetadata.isVisible = show
    if (!show) return
    gridAuthor.isVisible = book.author.isNotBlank()
    gridAuthor.text = book.author
    val total = book.simulatedTotalChapterNum()
    val status = book.shelfStatus
    gridProgress.text = when {
        status == ShelfFilter.READING && total > 1 ->
            "${((book.durChapterIndex + 1L) * 100 / total).coerceIn(0, 100)}%"
        else -> root.context.getString(status.title)
    }
    if (root.stateListAnimator == null) GlassStyle.pressFeedback(root)
}
