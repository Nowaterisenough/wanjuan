package io.wanjuan.app.ui.book.searchContent

import android.app.Application
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book

class SearchContentViewModel(application: Application) : BaseViewModel(application) {
    var bookUrl: String = ""
    var book: Book? = null
    val searchResultList: MutableList<SearchResult> = mutableListOf()

    fun initBook(bookUrl: String, success: () -> Unit) {
        this.bookUrl = bookUrl
        execute {
            book = appDb.bookDao.getBook(bookUrl)
        }.onSuccess {
            success.invoke()
        }
    }
}
