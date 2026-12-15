package io.wanjuan.app.ui.association

import android.app.Activity
import io.wanjuan.app.R
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.utils.ACache
import io.wanjuan.app.utils.isAbsUrl
import io.wanjuan.app.utils.splitNotBlank

internal fun Activity.promptOnlineImport(historyKey: String, suggested: String? = null, submit: (String) -> Unit) {
    val history = ACache.get(cacheDir = false)
    val urls = history.getAsString(historyKey)?.splitNotBlank(",")?.toMutableList() ?: mutableListOf()
    if (suggested != null && suggested !in urls) urls.add(0, suggested)
    fun save() = history.put(historyKey, urls.joinToString(","))
    alert(titleResource = R.string.import_on_line) {
        val input = DialogEditTextBinding.inflate(layoutInflater)
        input.editView.apply {
            hint = "url"
            setFilterValues(urls)
            delCallBack = {
                urls.remove(it)
                save()
            }
        }
        customView { input.root }
        okButton {
            val value = input.editView.text?.toString() ?: return@okButton
            if (value.isAbsUrl() && value !in urls) {
                urls.add(0, value)
                save()
            }
            submit(value)
        }
        cancelButton()
    }
}
