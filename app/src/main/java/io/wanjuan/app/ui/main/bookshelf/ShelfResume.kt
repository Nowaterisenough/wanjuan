package io.wanjuan.app.ui.main.bookshelf

import android.content.res.ColorStateList
import android.util.TypedValue
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.updateLayoutParams
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.model.savedPosition
import io.wanjuan.app.utils.cnCompare
import kotlin.math.roundToInt
import io.wanjuan.app.databinding.ViewShelfResumeBinding
import io.wanjuan.app.databinding.ItemBookshelfGridBinding
import io.wanjuan.app.help.book.simulatedTotalChapterNum
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.widget.RoundedTagBarView
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.startActivityForBook

internal enum class ShelfFilter(val title: Int) {
    ALL(R.string.bookshelf_tag_all), READING(R.string.shelf_reading),
    UNREAD(R.string.shelf_unread), FINISHED(R.string.shelf_finished);

    fun accepts(book: Book) = this == ALL || book.shelfStatus == this
}

internal val Book.shelfStatus: ShelfFilter
    get() = when {
        durChapterPos == 0 && durChapterIndex == 0 && durChapterTitle.isNullOrBlank() -> ShelfFilter.UNREAD
        savedPosition?.finished == true -> ShelfFilter.FINISHED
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
        val title = context.getString(it.title)
        RoundedTagBarView.Item(if (it == ShelfFilter.ALL) "$title ${books.size}" else title)
    }, selected.ordinal)
    readingState.setOnTagClickListener { index ->
        readingState.setSelectedIndex(index, smooth = true)
        onFilter(ShelfFilter.entries[index])
    }
    resumeContent.isVisible = context.resources.configuration.screenHeightDp >= 560
    if (!resumeContent.isVisible) return
    val started = book.shelfStatus != ShelfFilter.UNREAD
    val width = context.resources.configuration.screenWidthDp
    val compact = width < 365 || context.resources.configuration.fontScale > 1.12f
    val coverWidth = (width * .31f).toInt().coerceIn(84, 139)
    resumeCover.updateLayoutParams { this.width = coverWidth.dpToPx(); height = (coverWidth * 1.5f).dpToPx().toInt() }
    resumeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (book.name.length > 6) 23f else (width * .077f).coerceIn(25f,34f))
    resumeCover.load(book, fragment = owner)
    resumeCover.contentDescription = book.name
    resumeTitle.text = book.name
    resumeAuthor.text = book.author
    resumeAuthor.isVisible = book.author.isNotBlank()
    resumeChapter.text = if (started) book.durChapterTitle else null
    resumeChapter.isVisible = resumeChapter.text.isNotBlank()
    val total = book.simulatedTotalChapterNum()
    resumeProgress.isVisible = started && (total > 1 || book.savedPosition != null)
    resumePercent.isVisible = resumeProgress.isVisible
    resumePercent.text = book.shelfPercent()
    resumeProgress.max = 10_000
    resumeProgress.progress = (book.shelfFraction * resumeProgress.max).roundToInt()
    resumeProgress.progressTintList = ColorStateList.valueOf(WindowStyle.accent(context))
    val fill = WindowStyle.selectionFill(context)
    resumeOpen.background = WindowStyle.filledBackground(fill, 24f.dpToPx())
    resumeOpen.setTextColor(WindowStyle.onFill(fill))
    resumeOpen.setText(book.shelfAction)
    val glyph = AppCompatResources.getDrawable(context, R.drawable.ic_lucide_book_open_text)?.mutate()?.apply {
        setTint(WindowStyle.onFill(fill))
        setBounds(0, 0, 19.dpToPx(), 19.dpToPx())
    }
    val inset = if (compact) 9.dpToPx() else 16.dpToPx()
    resumeOpen.setPadding(inset, 0, inset, 0)
    resumeOpen.setCompoundDrawablesRelative(if (compact) null else glyph, null, null, null)
    GlassStyle.control(resumeToc)
    resumeToc.setOnClickListener { owner.openShelfSheet(book, chaptersOnly = true) }
    resumeOpen.setOnClickListener {
        owner.startActivityForBook(book) {
            if (book.shelfStatus == ShelfFilter.FINISHED) {
                putExtra("index", 0)
                putExtra("chapterPos", 0)
            }
        }
    }
    for (view in listOf(resumeCover, resumeTitle)) {
        view.setOnClickListener { owner.openShelfSheet(book) }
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
    gridProgress.text = book.progressLabel(root.context)
    if (root.stateListAnimator == null) GlassStyle.pressFeedback(root)
}

internal val Book.shelfAction: Int get() = when (shelfStatus) {
    ShelfFilter.FINISHED -> R.string.shelf_restart
    ShelfFilter.UNREAD -> R.string.start_read
    else -> R.string.continue_read
}

private val Book.shelfFraction: Double get() =
    (savedPosition?.fraction ?: (durChapterIndex.toDouble() / simulatedTotalChapterNum().coerceAtLeast(1)))
        .coerceIn(0.0, 1.0)

private fun Book.shelfPercent(): String {
    val percent = if (shelfStatus == ShelfFilter.FINISHED) 100 else (shelfFraction * 100).toInt().coerceAtMost(99)
    return (if (savedPosition?.estimated != false) "≈" else "") + "$percent%"
}

internal fun Book.progressLabel(context: android.content.Context): String {
    val status = shelfStatus
    return if (status == ShelfFilter.READING && (savedPosition != null || simulatedTotalChapterNum() > 1))
        shelfPercent() else context.getString(status.title)
}

internal fun List<Book>.sortedForShelf(mode: Int): List<Book> = when (mode) {
    1 -> sortedByDescending { it.latestChapterTime }
    2 -> sortedWith { a, b -> a.name.cnCompare(b.name) }
    3 -> sortedBy { it.order }
    4 -> sortedByDescending { maxOf(it.latestChapterTime, it.durChapterTime) }
    5 -> sortedWith { a, b -> a.author.cnCompare(b.author) }
    6 -> sortedByDescending { it.shelfFraction }
    7 -> {
        val order = appDb.bookDao.insertionOrder().withIndex().associate { it.value to it.index }
        sortedBy { order[it.bookUrl] ?: Int.MAX_VALUE }
    }
    else -> sortedByDescending { it.durChapterTime }
}
