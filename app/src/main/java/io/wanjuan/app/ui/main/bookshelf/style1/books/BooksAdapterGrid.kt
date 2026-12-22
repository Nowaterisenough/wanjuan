package io.wanjuan.app.ui.main.bookshelf.style1.books

import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import androidx.viewbinding.ViewBinding
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ItemBookshelfGrid2Binding
import io.wanjuan.app.databinding.ItemBookshelfGridBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.main.bookshelf.bindCaption
import io.wanjuan.app.ui.main.bookshelf.updateShelfRefresh
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.visible
import splitties.views.onLongClick

class BooksAdapterGrid(context: Context, private val callBack: CallBack) :
    BaseBooksAdapter<ViewBinding>(context, callBack, grid = true) {
    private val showBookname = AppConfig.showBookname
    override fun getViewBinding(parent: ViewGroup): ViewBinding {
        return when (showBookname) {
            2 -> ItemBookshelfGrid2Binding.inflate(inflater, parent, false)
            else -> ItemBookshelfGridBinding.inflate(inflater, parent, false)
        }
    }

    override fun bindBook(
        holder: ItemViewHolder,
        binding: ViewBinding,
        item: Book,
        payloads: MutableList<Any>
    ) {
        when (binding) {
            is ItemBookshelfGridBinding -> binding.run {
                bindCaption(item, showBookname == 0)
                if (payloads.isEmpty()) {
                    if (showBookname == 0) {
                        tvName.visible()
                        tvName.text = item.name
                    } else {
                        tvName.gone()
                    }
                    ivCover.loadThumb(item, false)
                    updateShelfRefresh(item, callBack)
                } else {
                    for (i in payloads.indices) {
                        val bundle = payloads[i] as Bundle
                        bundle.keySet().forEach {
                            when (it) {
                                "name" -> tvName.text = item.name
                                "cover" -> ivCover.loadThumb(
                                    item,
                                    false
                                )

                                "refresh" -> updateShelfRefresh(item, callBack)
                            }
                        }
                    }
                }
            }
            is ItemBookshelfGrid2Binding -> binding.run {
                if (payloads.isEmpty()) {
                    tvName.text = item.name
                    ivCover.loadThumb(item, false)
                    updateShelfRefresh(item, callBack)
                } else {
                    for (i in payloads.indices) {
                        val bundle = payloads[i] as Bundle
                        bundle.keySet().forEach {
                            when (it) {
                                "name" -> tvName.text = item.name
                                "cover" -> ivCover.loadThumb(
                                    item,
                                    false
                                )

                                "refresh" -> updateShelfRefresh(item, callBack)
                            }
                        }
                    }
                }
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
