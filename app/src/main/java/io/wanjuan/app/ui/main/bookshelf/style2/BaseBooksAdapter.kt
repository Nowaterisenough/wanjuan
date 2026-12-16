package io.wanjuan.app.ui.main.bookshelf.style2

import android.content.Context
import android.os.Parcelable
import android.view.LayoutInflater
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.help.book.isUpError
import io.wanjuan.app.ui.main.bookshelf.BookSeries
import io.wanjuan.app.ui.main.bookshelf.SeriesShelfView
import io.wanjuan.app.ui.main.bookshelf.ShelfRefreshState
import io.wanjuan.app.ui.main.bookshelf.ShelfSeries
import io.wanjuan.app.ui.main.bookshelf.clearShelfCovers

abstract class BaseBooksAdapter<VH : RecyclerView.ViewHolder>(
    val context: Context,
    val callBack: CallBack
) : RecyclerView.Adapter<VH>() {
    private val layoutStates = mutableMapOf<Long, Parcelable?>()
    private var currentGroupId: Long? = null
    private var bookPositions: Map<String, Int>? = null
    private var layoutManager: RecyclerView.LayoutManager? = null
    protected val inflater: LayoutInflater = LayoutInflater.from(context)

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        layoutManager = recyclerView.layoutManager
    }

    private val diffItemCallback = object : DiffUtil.ItemCallback<Any>() {

        override fun areItemsTheSame(oldItem: Any, newItem: Any): Boolean {
            return when {
                oldItem is BookSeries && newItem is BookSeries -> oldItem.key == newItem.key
                oldItem is Book && newItem is Book -> {
                    oldItem.bookUrl == newItem.bookUrl && oldItem.origin == newItem.origin
                            && oldItem.name == newItem.name && oldItem.author == newItem.author
                }

                oldItem is BookGroup && newItem is BookGroup -> {
                    oldItem.groupId == newItem.groupId
                }

                else -> false
            }
        }

        override fun areContentsTheSame(oldItem: Any, newItem: Any): Boolean {
            return when {
                oldItem is BookSeries && newItem is BookSeries -> oldItem.sameCardAs(newItem)
                oldItem is Book && newItem is Book -> {
                    oldItem.durChapterTime == newItem.durChapterTime &&
                            oldItem.name == newItem.name &&
                            oldItem.author == newItem.author &&
                            oldItem.durChapterTitle == newItem.durChapterTitle &&
                            oldItem.latestChapterTitle == newItem.latestChapterTitle &&
                            oldItem.lastCheckCount == newItem.lastCheckCount &&
                            oldItem.isUpError == newItem.isUpError &&
                            oldItem.getDisplayCover() == newItem.getDisplayCover() &&
                            oldItem.getUnreadChapterNum() == newItem.getUnreadChapterNum()
                }

                oldItem is BookGroup && newItem is BookGroup -> {
                    oldItem.groupName == newItem.groupName &&
                            oldItem.cover == newItem.cover &&
                            oldItem.enableRefresh == newItem.enableRefresh &&
                            oldItem.onlyUpdateRead == newItem.onlyUpdateRead
                }

                else -> false
            }
        }

        override fun getChangePayload(oldItem: Any, newItem: Any): Any? {
            val bundle = bundleOf()
            when {
                oldItem is Book && newItem is Book -> {
                    if (oldItem.name != newItem.name) {
                        bundle.putString("name", newItem.name)
                    }
                    if (oldItem.author != newItem.author) {
                        bundle.putString("author", newItem.author)
                    }
                    if (oldItem.durChapterTitle != newItem.durChapterTitle) {
                        bundle.putString("dur", newItem.durChapterTitle)
                    }
                    if (oldItem.latestChapterTitle != newItem.latestChapterTitle) {
                        bundle.putString("last", newItem.latestChapterTitle)
                    }
                    if (oldItem.getDisplayCover() != newItem.getDisplayCover()) {
                        bundle.putString("cover", newItem.getDisplayCover())
                    }
                    if (oldItem.lastCheckCount != newItem.lastCheckCount
                        || oldItem.durChapterTime != newItem.durChapterTime
                        || oldItem.getUnreadChapterNum() != newItem.getUnreadChapterNum()
                        || oldItem.isUpError != newItem.isUpError
                    ) {
                        bundle.putBoolean("refresh", true)
                    }
                }

                oldItem is BookGroup && newItem is BookGroup -> {
                    if (oldItem.groupName != newItem.groupName) {
                        bundle.putString("groupName", newItem.groupName)
                    }
                    if (oldItem.cover != newItem.cover) {
                        bundle.putString("cover", newItem.cover)
                    }
                    if (oldItem.enableRefresh != newItem.enableRefresh || oldItem.onlyUpdateRead != newItem.onlyUpdateRead) {
                        bundle.putBoolean("unviewable", true)
                    }
                }
            }
            if (bundle.isEmpty) return null
            return bundle
        }
    }

    override fun onViewRecycled(holder: VH) {
        super.onViewRecycled(holder)
        holder.itemView.clearShelfCovers()
    }

    private val asyncListDiffer by lazy {
        AsyncListDiffer(this, diffItemCallback).apply {
            addListListener { _, _ ->
                bookPositions = null
                currentGroupId?.let {
                    layoutManager?.onRestoreInstanceState(layoutStates[it])
                    layoutStates[it] = null
                }
            }
        }
    }

    fun updateItems(groupId: Long) {
        currentGroupId?.let {
            layoutStates[it] = layoutManager?.onSaveInstanceState()
        }
        currentGroupId = groupId
        asyncListDiffer.submitList(callBack.getItems())
    }

    fun notification(bookUrl: String) {
        val positions = bookPositions ?: ShelfSeries.bookPositions(getItems()).also { bookPositions = it }
        val position = positions[bookUrl] ?: return
        notifyItemChanged(position, bundleOf(Pair("refresh", null)))
    }

    fun getItems() = asyncListDiffer.currentList

    fun getItem(position: Int) = getItems().getOrNull(position)

    protected fun bindSeries(holder: VH, series: BookSeries) {
        (holder.itemView as SeriesShelfView).bind(series, {
            (getItem(holder.bindingAdapterPosition) as? BookSeries)?.let(callBack::onItemClick)
        }, {
            (getItem(holder.bindingAdapterPosition) as? BookSeries)?.let(callBack::onItemLongClick)
        })
    }

    override fun getItemCount(): Int {
        return getItems().size
    }

    override fun getItemViewType(position: Int): Int {
        if (getItem(position) is BookSeries) return 2
        if (getItem(position) is BookGroup) {
            return 1
        }
        return 0
    }

    final override fun onBindViewHolder(holder: VH, position: Int) {}


    interface CallBack : ShelfRefreshState {
        fun onItemClick(item: Any)
        fun onItemLongClick(item: Any)
        fun getItems(): List<Any>
    }
}
