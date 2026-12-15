package io.wanjuan.app.ui.book.read

import android.view.Menu
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.BookSource

/** The source name popup also needs login availability to decide whether to offer payment. */
internal fun Menu.bindSourceAction(source: BookSource?): Boolean {
    val canLogin = !source?.loginUrl.isNullOrBlank()
    findItem(R.id.menu_login)?.apply {
        isVisible = source != null
        setIcon(if (canLogin) R.drawable.ic_lucide_user else R.drawable.ic_lucide_link_2)
        setTitle(if (canLogin) R.string.login else R.string.open_in_app_webview)
    }
    return canLogin
}
