package io.wanjuan.app.ui.source

import android.content.Context
import androidx.core.os.bundleOf
import androidx.viewbinding.ViewBinding
import io.wanjuan.app.base.adapter.RecyclerAdapter

abstract class SourceSelectionAdapter<T, VB : ViewBinding>(
    context: Context,
    private val updateCount: () -> Unit
) : RecyclerAdapter<T, VB>(context) {
    protected val selected = linkedSetOf<T>()
    val selection: List<T> get() = getItems().filter { it in selected }

    fun selectAll() {
        selected.addAll(getItems())
        notifySelection(0, getActualItemCount())
    }

    fun revertSelection() {
        getItems().forEach { if (!selected.add(it)) selected.remove(it) }
        notifySelection(0, getActualItemCount())
    }

    fun checkSelectedInterval() {
        val items = getItems()
        val first = items.indexOfFirst { it in selected }
        if (first < 0) return
        val last = items.indexOfLast { it in selected }
        selected.addAll(items.subList(first, last + 1))
        notifySelection(first, last - first + 1)
    }

    private fun notifySelection(first: Int, count: Int) {
        if (count > 0) notifyItemRangeChanged(first + getHeaderCount(), count, bundleOf("selected" to null))
        updateCount()
    }
}
