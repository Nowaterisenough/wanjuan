package io.wanjuan.app.ui.association

import android.os.Bundle
import androidx.fragment.app.viewModels
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.fromJsonObject

class ImportBookSourceDialog() : SourceImportDialog<BookSource>(R.string.import_book_source, allowStatusSelection = true) {

    constructor(source: String, finishOnDismiss: Boolean = false) : this() {
        arguments = Bundle().apply {
            putString("source", source)
            putBoolean("finishOnDismiss", finishOnDismiss)
        }
    }

    override val viewModel by viewModels<ImportBookSourceViewModel>()

    override fun groups() = appDb.bookSourceDao.allGroups()
    override fun parseSource(code: String) = GSON.fromJsonObject<BookSource>(code).getOrNull()
    override fun comment(item: BookSource) = item.bookSourceComment
    override fun updateTime(item: BookSource) = item.lastUpdateTime
    override fun savedTime(index: Int) = viewModel.checkSources[index]?.lastUpdateTime
}
