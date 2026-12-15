package io.wanjuan.app.ui.association

import android.os.Bundle
import androidx.fragment.app.viewModels
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.fromJsonObject

class ImportRssSourceDialog() : SourceImportDialog<RssSource>(R.string.import_rss_source) {

    constructor(source: String, finishOnDismiss: Boolean = false) : this() {
        arguments = Bundle().apply {
            putString("source", source)
            putBoolean("finishOnDismiss", finishOnDismiss)
        }
    }

    override val viewModel by viewModels<ImportRssSourceViewModel>()

    override fun groups() = appDb.rssSourceDao.allGroups()
    override fun parseSource(code: String) = GSON.fromJsonObject<RssSource>(code).getOrNull()
    override fun comment(item: RssSource) = item.sourceComment
    override fun updateTime(item: RssSource) = item.lastUpdateTime
    override fun savedTime(index: Int) = viewModel.checkSources[index]?.lastUpdateTime
}
