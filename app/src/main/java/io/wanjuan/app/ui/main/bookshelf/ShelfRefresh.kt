package io.wanjuan.app.ui.main.bookshelf

import android.view.View
import android.widget.TextView
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ItemBookshelfGrid2Binding
import io.wanjuan.app.databinding.ItemBookshelfGridBinding
import io.wanjuan.app.databinding.ItemBookshelfList2Binding
import io.wanjuan.app.databinding.ItemBookshelfListBinding
import io.wanjuan.app.help.book.isLocal
import io.wanjuan.app.help.book.isUpError
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.anima.RotateLoading
import io.wanjuan.app.ui.widget.text.BadgeView
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.toTimeAgo
import io.wanjuan.app.utils.visible

interface ShelfRefreshState {
    fun isUpdate(bookUrl: String): Boolean
    fun isWaitingUpdate(bookUrl: String): Boolean
}

internal fun ItemBookshelfGridBinding.updateShelfRefresh(book: Book, state: ShelfRefreshState) =
    state.bindRefresh(book, vwCoverPendingOverlay, rlLoading, bvUnread, grid = true)

internal fun ItemBookshelfGrid2Binding.updateShelfRefresh(book: Book, state: ShelfRefreshState) =
    state.bindRefresh(book, vwCoverPendingOverlay, rlLoading, bvUnread, grid = true)

internal fun ItemBookshelfListBinding.updateShelfRefresh(book: Book, state: ShelfRefreshState) =
    state.bindRefresh(book, vwCoverPendingOverlay, rlLoading, bvUnread, grid = false)

internal fun ItemBookshelfList2Binding.updateShelfRefresh(book: Book, state: ShelfRefreshState) =
    state.bindRefresh(book, vwCoverPendingOverlay, rlLoading, bvUnread, grid = false)

private fun ShelfRefreshState.bindRefresh(
    book: Book, overlay: View, loading: RotateLoading, badge: BadgeView, grid: Boolean
) {
    val online = !book.isLocal
    val updating = online && isUpdate(book.bookUrl)
    overlay.visible(updating || (online && isWaitingUpdate(book.bookUrl)))
    if (updating) {
        badge.invisible()
        loading.visible()
        return
    }
    if (grid) loading.inVisible() else loading.gone()
    when {
        book.isUpError -> badge.setUpdateError()
        AppConfig.showUnread -> {
            badge.setHighlight(book.lastCheckCount > 0)
            badge.setBadgeCount(book.getUnreadChapterNum())
        }
        else -> badge.invisible()
    }
}

internal fun TextView.updateShelfTime(book: Book) {
    val time = if (AppConfig.showLastUpdateTime && !book.isLocal) book.latestChapterTime.toTimeAgo() else ""
    if (text != time) text = time
}
