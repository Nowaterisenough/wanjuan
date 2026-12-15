package io.wanjuan.app.ui.book

import android.content.Context
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.book.isLocal
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.utils.dpToPx

private fun Context.bookLabel(books: List<Book>) =
    if (books.size == 1) getString(R.string.single_book_label, books.first().name)
    else getString(R.string.selected_books_label, books.size)

internal fun Context.confirmShelfRemoval(books: List<Book>, remove: (Boolean) -> Unit): AlertDialog? {
    if (books.isEmpty()) return null
    val localCount = books.count { it.isLocal }
    return alert(getString(R.string.shelf_remove_title), getString(R.string.shelf_remove_confirm, bookLabel(books))) {
        val deleteFiles = if (localCount > 0) CheckBox(this@confirmShelfRemoval).apply {
            text = getString(R.string.shelf_local_files, localCount)
            isSaveEnabled = false
            isChecked = false
        } else null
        if (deleteFiles != null) {
            customView { LinearLayout(this@confirmShelfRemoval).apply {
                setPadding(16.dpToPx(), 0, 16.dpToPx(), 0)
                addView(deleteFiles)
            } }
        }
        okButton { remove(deleteFiles?.isChecked == true) }
        cancelButton()
    }
}

internal fun Context.confirmBookCacheClear(books: List<Book>, clear: () -> Unit): AlertDialog? {
    if (books.isEmpty()) return null
    return alert(getString(R.string.clear_cache), getString(R.string.book_cache_confirm, bookLabel(books))) {
        okButton { clear() }
        cancelButton()
    }
}
