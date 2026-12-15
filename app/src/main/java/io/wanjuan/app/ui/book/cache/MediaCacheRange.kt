package io.wanjuan.app.ui.book.cache

import android.content.DialogInterface
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.DialogDownloadChoiceBinding
import io.wanjuan.app.help.book.addType
import io.wanjuan.app.help.book.removeType
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun mediaChapterRange(first: String, last: String, total: Int): IntRange? {
    val start = first.ifBlank { "1" }.toIntOrNull() ?: return null
    val end = last.ifBlank { total.toString() }.toIntOrNull() ?: return null
    if (start < 1 || start > end || (total > 0 && end > total)) return null
    return (start - 1)..(end - 1)
}

internal fun AppCompatActivity.showMediaCacheRange(
    book: Book,
    fallbackCount: Int,
    cache: CacheManageViewModel,
    video: Boolean
) {
    val total = book.totalChapterNum.takeIf { it > 0 } ?: fallbackCount
    val input = DialogDownloadChoiceBinding.inflate(layoutInflater).apply {
        editStart.setText((book.durChapterIndex + 1).coerceIn(1, total.coerceAtLeast(1)).toString())
        editEnd.setText(total.coerceAtLeast(1).toString())
    }
    val dialog = alert(titleResource = R.string.offline_cache) {
        customView { input.root }
        positiveButton(R.string.ok)
        cancelButton()
    }
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        val range = mediaChapterRange(input.editStart.text.toString(), input.editEnd.text.toString(), total)
        if (range == null) {
            input.editEnd.error = getString(R.string.media_range_error)
            return@setOnClickListener
        }
        dialog.dismiss()
        lifecycleScope.launch {
            try {
                val chapters = withContext(IO) {
                    appDb.bookChapterDao.getChapterList(book.bookUrl, range.first, range.last)
                }
                if (chapters.isEmpty()) {
                    toastOnUi(R.string.chapter_list_empty)
                    return@launch
                }
                val target = if (video) book.copy().apply {
                    removeType(BookType.text, BookType.audio, BookType.image)
                    addType(BookType.video)
                } else book
                val count = cache.cacheMediaChapters(target, chapters)
                if (count > 0) toastOnUi(getString(R.string.cache_manage_audio_cache_started, count))
                else toastOnUi(R.string.cache_manage_batch_empty)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                toastOnUi(getString(R.string.cache_manage_cache_failed, error.localizedMessage))
            }
        }
    }
}
