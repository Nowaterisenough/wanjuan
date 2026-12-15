package io.wanjuan.app.base.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import splitties.views.onLongClick
import java.util.Collections

/**
 * Created by Invincible on 2017/11/24.
 *
 * 通用的adapter 可添加header，footer，以及不同类型item
 */
@Suppress("unused", "MemberVisibilityCanBePrivate")
abstract class RecyclerAdapter<ITEM, VB : ViewBinding>(protected val context: Context) :
    RecyclerView.Adapter<ItemViewHolder>() {

    val inflater: LayoutInflater = LayoutInflater.from(context)

    private val headerItems = mutableListOf<(ViewGroup) -> ViewBinding>()
    private val footerItems = mutableListOf<(ViewGroup) -> ViewBinding>()

    private val items: MutableList<ITEM> = mutableListOf()

    private var itemClickListener: ((holder: ItemViewHolder, item: ITEM) -> Unit)? = null
    private var itemLongClickListener: ((holder: ItemViewHolder, item: ITEM) -> Boolean)? = null

    private val diffScope by lazy { MainScope() }
    private var diffJob: Job? = null
    private var pendingItems: List<ITEM>? = null
    private var isResumed = false

    private fun cancelDiff() {
        diffJob?.cancel()
        diffJob = null
        pendingItems = null
    }

    fun setOnItemClickListener(listener: (holder: ItemViewHolder, item: ITEM) -> Unit) {
        itemClickListener = listener
    }

    fun setOnItemLongClickListener(listener: (holder: ItemViewHolder, item: ITEM) -> Boolean) {
        itemLongClickListener = listener
    }

    fun bindToRecyclerView(recyclerView: RecyclerView) {
        recyclerView.adapter = this
    }

    @Synchronized
    fun addHeaderView(header: (ViewGroup) -> ViewBinding) {
        headerItems.add(header)
        notifyItemInserted(headerItems.lastIndex)
    }

    @Synchronized
    fun addFooterView(footer: (ViewGroup) -> ViewBinding) {
        footerItems.add(footer)
        notifyItemInserted(itemCount - 1)
    }

    @SuppressLint("NotifyDataSetChanged")
    @Synchronized
    fun setItems(items: List<ITEM>?) {
        cancelDiff()
        this.items.clear()
        if (items != null) this.items.addAll(items)
        notifyDataSetChanged()
        onCurrentListChanged()
    }

    @Synchronized
    fun setItems(
        items: List<ITEM>?,
        itemCallback: DiffUtil.ItemCallback<ITEM>,
        limitDiffTime: Boolean = false
    ) {
        if (!isResumed || this.items.isEmpty() || items.isNullOrEmpty()) {
            setItems(items)
            return
        }
        cancelDiff()
        val before = this.items.toList()
        val after = items.toList()
        pendingItems = after
        diffJob = diffScope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    if (limitDiffTime) withTimeoutOrNull(500L) {
                        calculateDiff(before, after, itemCallback)
                    } else calculateDiff(before, after, itemCallback)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("RecyclerAdapter", "List comparison failed", error)
                null
            }
            // Only the latest submitted list may replace the displayed snapshot.
            if (!isResumed || pendingItems !== after) return@launch
            diffJob = null
            pendingItems = null
            if (result == null) {
                setItems(after)
                return@launch
            }
            this@RecyclerAdapter.items.clear()
            this@RecyclerAdapter.items.addAll(after)
            result.dispatchUpdatesTo(dataUpdates)
            onCurrentListChanged()
        }
    }

    private suspend fun calculateDiff(
        before: List<ITEM>,
        after: List<ITEM>,
        callback: DiffUtil.ItemCallback<ITEM>
    ): DiffUtil.DiffResult {
        val context = kotlin.coroutines.coroutineContext
        return DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = before.size
            override fun getNewListSize() = after.size

            override fun areItemsTheSame(old: Int, new: Int): Boolean {
                context.ensureActive()
                val previous = before[old] ?: return after[new] == null
                return callback.areItemsTheSame(previous, after[new] ?: return false)
            }

            override fun areContentsTheSame(old: Int, new: Int): Boolean {
                context.ensureActive()
                val previous = before[old] ?: return after[new] == null
                return callback.areContentsTheSame(previous, after[new] ?: return false)
            }

            override fun getChangePayload(old: Int, new: Int): Any? {
                val previous = before[old] ?: return null
                return callback.getChangePayload(previous, after[new] ?: return null)
            }
        }, after.size < 2000)
    }

    // Headers and footers are outside the data diff. Only headers shift its positions.
    private val dataUpdates by lazy {
        object : ListUpdateCallback {
            override fun onInserted(position: Int, count: Int) =
                notifyItemRangeInserted(position + getHeaderCount(), count)

            override fun onRemoved(position: Int, count: Int) =
                notifyItemRangeRemoved(position + getHeaderCount(), count)

            override fun onMoved(fromPosition: Int, toPosition: Int) =
                notifyItemMoved(fromPosition + getHeaderCount(), toPosition + getHeaderCount())

            override fun onChanged(position: Int, count: Int, payload: Any?) =
                notifyItemRangeChanged(position + getHeaderCount(), count, payload)
        }
    }

    @Synchronized
    fun setItem(position: Int, item: ITEM) {
        cancelDiff()
        kotlin.runCatching {
            val oldSize = getActualItemCount()
            if (position in 0 until oldSize) {
                this.items[position] = item
                notifyItemChanged(position + getHeaderCount())
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun addItem(item: ITEM) {
        cancelDiff()
        kotlin.runCatching {
            val oldSize = getActualItemCount()
            if (this.items.add(item)) {
                notifyItemInserted(oldSize + getHeaderCount())
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun addItems(position: Int, newItems: List<ITEM>) {
        cancelDiff()
        kotlin.runCatching {
            if (this.items.addAll(position, newItems)) {
                notifyItemRangeInserted(position + getHeaderCount(), newItems.size)
            }
            onCurrentListChanged()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    @Synchronized
    fun addItems(newItems: List<ITEM>) {
        cancelDiff()
        kotlin.runCatching {
            val oldSize = getActualItemCount()
            if (this.items.addAll(newItems)) {
                if (oldSize == 0 && getHeaderCount() == 0) {
                    notifyDataSetChanged()
                } else {
                    notifyItemRangeInserted(oldSize + getHeaderCount(), newItems.size)
                }
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun removeItem(position: Int) {
        cancelDiff()
        kotlin.runCatching {
            if (position in this.items.indices) {
                this.items.removeAt(position)
                notifyItemRemoved(position + getHeaderCount())
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun removeItem(item: ITEM) {
        cancelDiff()
        kotlin.runCatching {
            val index = this.items.indexOf(item)
            if (index >= 0) {
                this.items.removeAt(index)
                notifyItemRemoved(index + getHeaderCount())
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun swapItem(oldPosition: Int, newPosition: Int) {
        cancelDiff()
        kotlin.runCatching {
            val size = getActualItemCount()
            if (oldPosition in 0 until size && newPosition in 0 until size) {
                val srcPosition = oldPosition + getHeaderCount()
                val targetPosition = newPosition + getHeaderCount()
                Collections.swap(this.items, oldPosition, newPosition)
                notifyItemMoved(srcPosition, targetPosition)
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun updateItem(item: ITEM) {
        cancelDiff()
        kotlin.runCatching {
            val index = this.items.indexOf(item)
            if (index >= 0) {
                this.items[index] = item
                notifyItemChanged(index + getHeaderCount())
            }
            onCurrentListChanged()
        }
    }

    @Synchronized
    fun updateItem(position: Int, payload: Any) {
        kotlin.runCatching {
            val size = getActualItemCount()
            if (position in 0 until size) {
                notifyItemChanged(position + getHeaderCount(), payload)
            }
        }
    }

    @Synchronized
    fun updateItems(fromPosition: Int, toPosition: Int, payloads: Any) {
        kotlin.runCatching {
            val size = getActualItemCount()
            if (fromPosition in 0 until size && toPosition in 0 until size) {
                notifyItemRangeChanged(
                    fromPosition + getHeaderCount(),
                    toPosition - fromPosition + 1,
                    payloads
                )
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    @Synchronized
    fun clearItems() {
        cancelDiff()
        kotlin.runCatching {
            this.items.clear()
            notifyDataSetChanged()
            onCurrentListChanged()
        }
    }

    fun isEmpty() = items.isEmpty()

    fun isNotEmpty() = items.isNotEmpty()

    /**
     * 除去header和footer
     */
    fun getActualItemCount() = items.size

    fun getHeaderCount() = headerItems.size

    fun getFooterCount() = footerItems.size

    fun getItem(position: Int): ITEM? = items.getOrNull(position)

    fun getItemByLayoutPosition(position: Int) = items.getOrNull(getActualPosition(position))

    fun getItems(): List<ITEM> = items.toList()

    protected open fun getItemViewType(item: ITEM, position: Int) = 0

    /**
     * grid 模式下使用
     */
    protected open fun getSpanSize(viewType: Int, position: Int) = 1

    final override fun getItemCount() = getActualItemCount() + getHeaderCount() + getFooterCount()

    final override fun getItemViewType(position: Int) = when {
        isHeader(position) -> TYPE_HEADER_VIEW + position
        isFooter(position) -> TYPE_FOOTER_VIEW + position - getActualItemCount() - getHeaderCount()
        else -> getItemByLayoutPosition(position)?.let {
            getItemViewType(it, getActualPosition(position))
        } ?: 0
    }

    open fun onCurrentListChanged() {

    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = when {
        viewType < TYPE_HEADER_VIEW + getHeaderCount() -> {
            ItemViewHolder(headerItems[viewType - TYPE_HEADER_VIEW](parent))
        }

        viewType >= TYPE_FOOTER_VIEW -> {
            ItemViewHolder(footerItems[viewType - TYPE_FOOTER_VIEW](parent))
        }

        else -> {
            ItemViewHolder(getViewBinding(parent))
        }
    }

    protected abstract fun getViewBinding(parent: ViewGroup): VB

    final override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        onBindViewHolder(holder, position, mutableListOf())
    }

    @Suppress("UNCHECKED_CAST")
    final override fun onBindViewHolder(
        holder: ItemViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (!isHeader(position) && !isFooter(position)) {
            registerListener(holder, (holder.binding as VB))
            registerItemListener(holder)
            getItemByLayoutPosition(position)?.let { item ->
                convert(holder, holder.binding, item, payloads)
            }
        }
    }

    private fun registerItemListener(holder: ItemViewHolder) {
        if (itemClickListener != null) {
            holder.itemView.setOnClickListener {
                getItemByLayoutPosition(holder.bindingAdapterPosition)?.let {
                    itemClickListener?.invoke(holder, it)
                }
            }
        }

        if (itemLongClickListener != null) {
            holder.itemView.onLongClick {
                getItemByLayoutPosition(holder.bindingAdapterPosition)?.let {
                    itemLongClickListener?.invoke(holder, it)
                }
            }
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        val manager = recyclerView.layoutManager
        if (manager is GridLayoutManager) {
            manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return getSpanSize(getItemViewType(position), position)
                }
            }
        }
    }

    fun upResumed(isResumed: Boolean) {
        this.isResumed = isResumed
        if (!isResumed) {
            diffJob?.cancel()
            diffJob = null
        } else if (diffJob == null) {
            // A paused collector may not emit the same list again.
            pendingItems?.let { setItems(it) }
        }
    }

    private fun isHeader(position: Int) = position < getHeaderCount()

    private fun isFooter(position: Int) = position >= getActualItemCount() + getHeaderCount()

    private fun getActualPosition(position: Int) = position - getHeaderCount()

    /**
     * 如果使用了事件回调,回调里不要直接使用item,会出现不更新的问题,
     * 使用getItem(holder.layoutPosition)来获取item
     */
    abstract fun convert(
        holder: ItemViewHolder,
        binding: VB,
        item: ITEM,
        payloads: MutableList<Any>
    )

    /**
     * 注册事件
     */
    abstract fun registerListener(holder: ItemViewHolder, binding: VB)

    companion object {
        private const val TYPE_HEADER_VIEW = Int.MIN_VALUE
        const val TYPE_FOOTER_VIEW = Int.MAX_VALUE - 999
    }

}
