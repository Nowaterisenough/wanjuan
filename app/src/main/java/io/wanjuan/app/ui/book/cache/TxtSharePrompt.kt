package io.wanjuan.app.ui.book.cache

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Context.confirmTxtShare(owner: LifecycleOwner, book: Book, share: () -> Unit) {
    owner.lifecycleScope.launch {
        val message = try {
            withContext(IO) {
                val chapters = appDb.bookChapterDao.getChapterList(book.bookUrl)
                val missing = chapters.count { !it.isVolume && !BookHelp.hasContent(book, it) }
                when {
                    chapters.isEmpty() -> getString(R.string.export_share_unloaded)
                    missing > 0 -> getString(R.string.export_share_missing, missing)
                    else -> getString(R.string.export_share_cached)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            toastOnUi(R.string.export_share_failed_count)
            return@launch
        }
        alert(getString(R.string.single_book_label, book.name), message) {
            cancelButton()
            okButton { share() }
        }
    }
}
