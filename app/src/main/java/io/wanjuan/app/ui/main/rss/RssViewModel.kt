package io.wanjuan.app.ui.main.rss

import android.app.Application
import com.script.rhino.runScriptWithContext
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.help.source.SourceHelp
import io.wanjuan.app.utils.toastOnUi

class RssViewModel(application: Application) : BaseViewModel(application) {

    fun topSource(vararg sources: RssSource) {
        execute { SourceHelp.moveRssSources(sources, toTop = true) }
    }

    fun bottomSource(vararg sources: RssSource) {
        execute { SourceHelp.moveRssSources(sources, toTop = false) }
    }

    fun del(vararg rssSource: RssSource) {
        execute { SourceHelp.deleteRssSources(rssSource.toList()) }
    }

    fun disable(rssSource: RssSource) {
        execute {
            rssSource.enabled = false
            appDb.rssSourceDao.update(rssSource)
        }
    }

    fun getSingleUrl(rssSource: RssSource, onSuccess: (url: String) -> Unit) {
        execute {
            var sortUrl = rssSource.sortUrl
            if (!sortUrl.isNullOrBlank()) {
                if (sortUrl.startsWith("<js>", false)
                    || sortUrl.startsWith("@js:", false)
                ) {
                    val jsStr = if (sortUrl.startsWith("@")) {
                        sortUrl.substring(4)
                    } else {
                        sortUrl.substring(4, sortUrl.lastIndexOf("<"))
                    }
                    val result = runScriptWithContext {
                        rssSource.evalJS(jsStr)?.toString()
                    }
                    if (!result.isNullOrBlank()) {
                        sortUrl = result
                    }
                }
                if (sortUrl.contains("::")) {
                    return@execute sortUrl.split("::")[1]
                } else {
                    return@execute sortUrl
                }
            }
            rssSource.sourceUrl
        }.timeout(10000)
            .onSuccess {
                onSuccess.invoke(it)
            }.onError {
                context.toastOnUi(it.localizedMessage)
            }
    }

    fun  launchRssWithHtml(rssSource: RssSource, noStartHtml: () -> Unit, isStartHtml: (html: String) -> Unit) {
        execute {
            val startHtml = rssSource.startHtml ?: return@execute null
            return@execute when {
                startHtml.startsWith("@js:") -> runScriptWithContext {
                    rssSource.evalJS(startHtml.substring(4)).toString()
                }

                startHtml.startsWith("<js>") -> runScriptWithContext {
                    rssSource.evalJS(startHtml.substring(4, startHtml.lastIndexOf("<"))).toString()
                }

                else -> startHtml
            }
        }.timeout(10000)
            .onSuccess {
                if (it.isNullOrBlank()) {
                    noStartHtml.invoke()
                } else {
                    isStartHtml.invoke(it)
                }
            }.onError {
                context.toastOnUi(it.localizedMessage)
            }
    }


}