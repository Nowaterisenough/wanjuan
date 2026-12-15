package io.wanjuan.app.ui.book.search

import io.wanjuan.app.data.dao.BookSourceDao
import androidx.lifecycle.MutableLiveData
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.source.BookSourcePrioritySorter
import io.wanjuan.app.utils.splitNotBlank
import splitties.init.appCtx

/**
 * 搜索范围
 */
@Suppress("unused")
data class SearchScope(private var scope: String) {

    constructor(groups: List<String>) : this(groups.joinToString(","))

    constructor(source: BookSource) : this(
        "${source.bookSourceName.replace(":", "")}::${source.bookSourceUrl}"
    )

    constructor(source: BookSourcePart) : this(
        "${source.bookSourceName.replace(":", "")}::${source.bookSourceUrl}"
    )

    override fun toString(): String {
        return scope
    }

    val stateLiveData = MutableLiveData(scope)
    private var allowedDisabledUrl: String? = null
    val sourceUrl get() = scope.substringAfter("::", "").takeIf { it.isNotBlank() }

    fun update(scope: String, postValue: Boolean = true, save: Boolean = true, allowDisabled: Boolean = false) {
        this.scope = scope
        allowedDisabledUrl = if (allowDisabled) sourceUrl else null
        if (save && !isSource()) AppConfig.searchScope = scope
        if (postValue) stateLiveData.postValue(scope)
    }

    fun isSource(): Boolean {
        return scope.contains("::")
    }

    val display: String
        get() {
            if (scope.contains("::")) {
                return scope.substringBefore("::")
            }
            if (scope.isEmpty()) {
                return appCtx.getString(R.string.all_source)
            }
            return scope
        }

    /**
     * 搜索范围显示
     */
    val displayNames: List<String>
        get() {
            val list = arrayListOf<String>()
            if (scope.contains("::")) {
                list.add(scope.substringBefore("::"))
            } else {
                scope.splitNotBlank(",").forEach {
                    list.add(it)
                }
            }
            return list
        }

    fun remove(group: String) {
        if (isSource()) return
        val remaining = displayNames.filterNot { it == group }
        if (remaining.isNotEmpty()) update(remaining.joinToString(","))
    }

    fun getBookSourceParts(dao: BookSourceDao = appDb.bookSourceDao): List<BookSourcePart> {
        val list = linkedSetOf<BookSourcePart>()
        when {
            isAll() -> list.addAll(dao.allEnabledPart)
            isSource() -> sourceUrl?.let { url ->
                dao.getBookSourcePart(url)?.takeIf { it.enabled || allowedDisabledUrl == url }?.let(list::add)
            }
            else -> {
                val selected = displayNames.toSet()
                dao.allEnabledPart.filterTo(list) { it.belongsToAny(selected) }
            }
        }
        return BookSourcePrioritySorter.sortByPriority(list.toList())
    }

    fun getSingleBookSourcePart(): BookSourcePart? {
        if (!isSource()) {
            return null
        }
        return appDb.bookSourceDao.getBookSourcePart(scope.substringAfter("::"))
    }

    fun isAll(): Boolean {
        return scope.isEmpty()
    }
}
