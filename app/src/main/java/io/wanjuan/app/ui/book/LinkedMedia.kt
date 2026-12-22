package io.wanjuan.app.ui.book

import android.view.Menu
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.book.isNotShelf
import io.wanjuan.app.help.book.isVideo
import io.wanjuan.app.ui.widget.SourceSelectDialog
import io.wanjuan.app.utils.startActivityForBook
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Link only a pair chosen by the user. Each side keeps its own chapter and position. */
internal object LinkedMedia {
    private fun links(activity: FragmentActivity) = activity.getSharedPreferences("linked_media", 0)

    fun update(activity: FragmentActivity, menu: Menu, book: Book?) {
        val target = book?.let { links(activity).getString(it.bookUrl, null) }
        menu.findItem(R.id.menu_linked_media)?.apply {
            isVisible = book != null
            title = if (target == null) {
                if (book?.isVideo == true) "关联漫画" else "关联视频"
            } else if (book?.isVideo == true) "看漫画" else "看视频"
        }
        menu.findItem(R.id.menu_edit_media_link)?.isVisible = target != null
    }

    fun open(activity: FragmentActivity, book: Book?, edit: Boolean) {
        book ?: return
        val prefs = links(activity)
        val key = book.bookUrl
        val target = prefs.getString(key, null)
        fun unlink() {
            val changes = prefs.edit().remove(key)
            if (target != null && prefs.getString(target, null) == key) changes.remove(target)
            changes.apply()
            activity.invalidateOptionsMenu()
        }
        activity.lifecycleScope.launch {
            val options = withContext(IO) {
                appDb.bookDao.all.filter {
                    !it.isNotShelf && it.bookUrl != key && (if (book.isVideo) it.isImage else it.isVideo)
                }
            }
            val linked = options.firstOrNull { it.bookUrl == target }
            if (!edit && linked != null) {
                activity.startActivityForBook(linked)
                return@launch
            }
            if (options.isEmpty()) {
                if (target != null) unlink()
                activity.toastOnUi(if (book.isVideo) "请先将漫画加入书架" else "请先将视频加入书架")
                return@launch
            }
            SourceSelectDialog.show(
                context = activity, title = if (book.isVideo) "关联漫画" else "关联视频",
                items = options, selectedKey = target, displayName = { it.name },
                detail = { listOf(it.author, it.originName).filter(String::isNotBlank).joinToString(" · ") },
                searchTexts = { listOf(it.name, it.author) }, itemKey = { it.bookUrl },
                searchHint = "书名或作者",
                footerAction = if (target != null) "解除关联" to ::unlink else null
            ) { choice ->
                unlink()
                val old = prefs.getString(choice.bookUrl, null)
                val changes = prefs.edit()
                if (old != null && prefs.getString(old, null) == choice.bookUrl) changes.remove(old)
                changes.putString(key, choice.bookUrl).putString(choice.bookUrl, key).apply()
                activity.invalidateOptionsMenu()
                activity.startActivityForBook(choice)
            }
        }
    }
}
