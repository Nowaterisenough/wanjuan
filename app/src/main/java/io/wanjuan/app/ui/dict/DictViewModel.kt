package io.wanjuan.app.ui.dict

import android.app.Application
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.DictRule
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class DictViewModel(application: Application) : BaseViewModel(application) {

    suspend fun enabledRules() = withContext(IO) { appDb.dictRuleDao.enabled }

    suspend fun search(rule: DictRule, word: String) = withContext(IO) { rule.search(word) }

    fun onButtonClick(
        dictRule: DictRule,
        name: String,
        click: String
    ) {
        if (click.isBlank()) {
            return
        }
        execute {
            dictRule.buttonClick(name, click)
        }.onError {
            AppLog.put("$name click error\n${it.localizedMessage}", it)
        }
    }

}