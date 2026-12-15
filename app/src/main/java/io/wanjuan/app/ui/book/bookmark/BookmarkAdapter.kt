package io.wanjuan.app.ui.book.bookmark

import android.content.Context
import android.view.ViewGroup
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.databinding.ItemBookmarkBinding
import io.wanjuan.app.utils.gone
import splitties.views.onClick
import splitties.views.onLongClick

class BookmarkAdapter(context: Context, val callback: Callback) :
    RecyclerAdapter<Bookmark, ItemBookmarkBinding>(context) {

    override fun getViewBinding(parent: ViewGroup): ItemBookmarkBinding {
        return ItemBookmarkBinding.inflate(inflater, parent, false)
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemBookmarkBinding,
        item: Bookmark,
        payloads: MutableList<Any>
    ) {
        binding.tvChapterName.text = item.chapterName
        binding.tvBookText.gone(item.bookText.isEmpty())
        binding.tvBookText.text = item.bookText
        binding.tvContent.gone(item.content.isEmpty())
        binding.tvContent.text = item.content
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemBookmarkBinding) {
        binding.root.onClick {
            getItemByLayoutPosition(holder.bindingAdapterPosition)?.let {
                callback.onItemClick(it, holder.bindingAdapterPosition)
            }
        }
        binding.root.onLongClick {
            getItemByLayoutPosition(holder.bindingAdapterPosition)?.let {
                callback.onItemLongClick(it, holder.bindingAdapterPosition)
            } ?: false
        }
    }

    fun getHeaderText(position: Int): String {
        val mark = getItem(position) ?: return ""
        return listOf(mark.bookName, mark.bookAuthor).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun isItemHeader(position: Int): Boolean {
        if (position == 0) return true
        val lastItem = getItem(position - 1)
        val curItem = getItem(position)
        return !(lastItem?.bookName == curItem?.bookName
                && lastItem?.bookAuthor == curItem?.bookAuthor)
    }

    interface Callback {

        fun onItemClick(bookmark: Bookmark, position: Int)
        fun onItemLongClick(bookmark: Bookmark, position: Int): Boolean

    }

}