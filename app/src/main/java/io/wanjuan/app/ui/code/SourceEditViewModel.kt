package io.wanjuan.app.ui.code

import android.app.Application
import android.content.Intent
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.help.RuleComplete
import io.wanjuan.app.help.http.CookieStore

abstract class SourceEditViewModel(application: Application) : BaseViewModel(application) {
    var autoComplete = false

    abstract fun initData(intent: Intent, onFinally: () -> Unit)

    fun clearCookie(url: String) {
        execute { CookieStore.removeCookie(url) }
    }

    fun ruleComplete(rule: String?, preRule: String? = null, type: Int = 1): String? =
        if (autoComplete) RuleComplete.autoComplete(rule, preRule, type) else rule
}
