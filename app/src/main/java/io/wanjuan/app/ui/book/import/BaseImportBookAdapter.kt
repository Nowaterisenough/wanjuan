package io.wanjuan.app.ui.book.import

import android.content.Context
import android.view.ViewGroup
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.databinding.ItemImportBookBinding

abstract class BaseImportBookAdapter<T>(
    context: Context,
    private val updateCount: () -> Unit
) : RecyclerAdapter<T, ItemImportBookBinding>(context) {
    val selected = hashSetOf<T>()
    var checkableCount = 0
        private set

    protected abstract fun canImport(item: T): Boolean

    override fun getViewBinding(parent: ViewGroup) =
        ItemImportBookBinding.inflate(inflater, parent, false)

    override fun onCurrentListChanged() {
        checkableCount = getItems().count(::canImport)
        updateCount()
    }

    private fun toggle(item: T) {
        if (!selected.add(item)) selected.remove(item)
    }

    protected fun toggleSelection(item: T, position: Int) {
        toggle(item)
        notifyItemChanged(position, true)
        updateCount()
    }

    fun selectAll(selectAll: Boolean) {
        if (selectAll) getItems().filterTo(selected, ::canImport) else selected.clear()
        refreshSelection()
    }

    fun revertSelection() {
        getItems().forEach { if (canImport(it)) toggle(it) }
        refreshSelection()
    }

    private fun refreshSelection() {
        notifyItemRangeChanged(0, itemCount, true)
        updateCount()
    }

    fun removeSelection() {
        for (index in getItems().indices.reversed()) {
            if (getItem(index) in selected) removeItem(index)
        }
    }
}
