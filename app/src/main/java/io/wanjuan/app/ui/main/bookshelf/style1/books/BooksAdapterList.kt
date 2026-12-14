package io.wanjuan.app.ui.main.bookshelf.style1.books

import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.viewbinding.ViewBinding
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ItemBookshelfList2Binding
import io.wanjuan.app.databinding.ItemBookshelfListBinding
import io.wanjuan.app.ui.main.bookshelf.updateShelfMetadata
import io.wanjuan.app.ui.main.bookshelf.updateShelfRefresh
import io.wanjuan.app.ui.main.bookshelf.updateShelfTime
import io.wanjuan.app.ui.widget.image.BookshelfCoverImageView
import splitties.views.onLongClick

class BooksAdapterList(
    context: Context,
    private val fragment: Fragment,
    private val callBack: CallBack,
    private val lifecycle: Lifecycle,
    private val compact: Boolean = false
) : BaseBooksAdapter<ViewBinding>(context, callBack, compact = compact) {

    override fun getViewBinding(parent: ViewGroup): ViewBinding =
        if (compact) ItemBookshelfList2Binding.inflate(inflater, parent, false)
        else ItemBookshelfListBinding.inflate(inflater, parent, false)

    override fun bindBook(
        holder: ItemViewHolder,
        binding: ViewBinding,
        item: Book,
        payloads: MutableList<Any>
    ) {
        fun changed(key: String): Boolean =
            payloads.isEmpty() || payloads.any { it is Bundle && it.containsKey(key) }

        fun bindFields(
            name: TextView, author: TextView, read: TextView, last: TextView,
            cover: BookshelfCoverImageView, updateTime: TextView
        ) {
            if (changed("name")) name.text = item.name
            if (changed("author")) author.text = item.author
            if (changed("dur")) read.text = item.durChapterTitle
            if (changed("last")) last.text = item.latestChapterTitle
            if (changed("cover")) cover.loadThumb(item, false, fragment, lifecycle)
            if (changed("lastUpdateTime")) updateTime.updateShelfTime(item)
        }

        when (binding) {
            is ItemBookshelfListBinding -> with(binding) {
                bindFields(tvName, tvAuthor, tvRead, tvLast, ivCover, tvLastUpdateTime)
                if (changed("refresh")) updateShelfRefresh(item, callBack)
                updateShelfMetadata(item)
            }
            is ItemBookshelfList2Binding -> with(binding) {
                bindFields(tvName, tvAuthor, tvRead, tvLast, ivCover, tvLastUpdateTime)
                if (changed("refresh")) updateShelfRefresh(item, callBack)
            }
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ViewBinding) {
        holder.itemView.apply {
            setOnClickListener {
                (getItem(holder.bindingAdapterPosition) as? Book)?.let {
                    callBack.open(it)
                }
            }

            onLongClick {
                (getItem(holder.bindingAdapterPosition) as? Book)?.let {
                    callBack.openBookInfo(it)
                }
            }
        }
    }
}
