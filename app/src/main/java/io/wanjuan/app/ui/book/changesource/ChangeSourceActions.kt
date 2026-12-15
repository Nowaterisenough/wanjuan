package io.wanjuan.app.ui.book.changesource

import android.view.MenuItem
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.SearchBook
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.ui.book.source.manage.BookSourceActivity
import io.wanjuan.app.utils.startActivity
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Fragment.confirmSourceChange(book: SearchBook, delete: Boolean, confirm: () -> Unit) {
    val origin = book.origin
    viewLifecycleOwner.lifecycleScope.launch {
        val affected = withContext(IO) {
            appDb.bookDao.getBookSourceShelfStats().firstOrNull { it.origin == origin.trim() }?.shelfCount ?: 0
        }
        if (!isResumed || book.origin != origin) return@launch
        val title = if (delete) R.string.global_source_delete else R.string.global_source_disable
        val message = if (delete) R.string.confirm_global_delete else R.string.confirm_global_disable
        requireContext().alert(getString(title), getString(message, book.originName.ifBlank { origin }, affected)) {
            cancelButton()
            okButton { if (isAdded && book.origin == origin) confirm() }
        }
    }
}

internal fun Fragment.handleSourceMenu(
    item: MenuItem?,
    viewModel: ChangeBookSourceViewModel,
    onGroupChanged: () -> Unit = {}
) {
    when (item?.itemId) {
        R.id.menu_check_author -> {
            AppConfig.changeSourceCheckAuthor = !item.isChecked
            item.isChecked = !item.isChecked
            viewModel.refresh()
        }

        R.id.menu_load_info -> {
            AppConfig.changeSourceLoadInfo = !item.isChecked
            item.isChecked = !item.isChecked
        }

        R.id.menu_load_toc -> {
            AppConfig.changeSourceLoadToc = !item.isChecked
            item.isChecked = !item.isChecked
        }

        R.id.menu_load_word_count -> {
            AppConfig.changeSourceLoadWordCount = !item.isChecked
            item.isChecked = !item.isChecked
            viewModel.onLoadWordCountChecked(item.isChecked)
        }

        R.id.menu_start_stop -> viewModel.startOrStopSearch()
        R.id.menu_source_manage -> startActivity<BookSourceActivity>()
        else -> if (item?.groupId == R.id.source_group && !item.isChecked) {
            item.isChecked = true
            if (item.title.toString() == getString(R.string.all_source)) {
                AppConfig.searchGroup = ""
            } else {
                AppConfig.searchGroup = item.title.toString()
            }
            onGroupChanged()
            lifecycleScope.launch(IO) {
                viewModel.stopSearch()
                if (viewModel.refresh()) {
                    viewModel.startSearch()
                }
            }
        }
    }
}
