package io.wanjuan.app.ui.book.bookmark

import io.wanjuan.app.R
import android.app.Application
import android.net.Uri
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.utils.toastOnUi

class AllBookmarkViewModel(application: Application) : BaseViewModel(application) {
    fun exportBookmark(treeUri: Uri, markdown: Boolean) {
        execute {
            BookmarkExport.save(treeUri, appDb.bookmarkDao.all, markdown)
        }.onError {
            AppLog.put("导出失败\n${it.localizedMessage}", it, true)
        }.onSuccess {
            context.toastOnUi(R.string.export_success)
        }
    }
}
