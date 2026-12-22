package io.wanjuan.app.ui.book.explore

import io.wanjuan.app.lib.theme.GlassStyle
import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.viewbinding.ViewBinding
import io.wanjuan.app.R
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.data.entities.SearchBook
import io.wanjuan.app.databinding.ItemExploreBookGridBinding
import io.wanjuan.app.databinding.ItemExploreBookListBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.visible


class ExploreShowAdapter(context: Context, val callBack: CallBack) :
    RecyclerAdapter<SearchBook, ViewBinding>(context) {

    var layoutStyle: Int = 0
    var gridColumns: Int = 2

    override fun getViewBinding(parent: ViewGroup): ViewBinding {
        return when (layoutStyle) {
            1, 2 -> ItemExploreBookGridBinding.inflate(inflater, parent, false)
            else -> ItemExploreBookListBinding.inflate(inflater, parent, false)
        }
    }

    override fun getItemViewType(item: SearchBook, position: Int): Int {
        return layoutStyle
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ViewBinding,
        item: SearchBook,
        payloads: MutableList<Any>
    ) {
        when (binding) {
            is ItemExploreBookListBinding -> {
                if (payloads.isEmpty()) {
                    bindList(binding, item)
                } else {
                    for (i in payloads.indices) {
                        val bundle = payloads[i] as Bundle
                        bindListChange(binding, item, bundle)
                    }
                }
            }
            is ItemExploreBookGridBinding -> {
                bindGrid(binding, item)
            }
        }

    }

    private fun bindList(binding: ItemExploreBookListBinding, item: SearchBook) {
        binding.run {
            tvName.text = item.name
            bindPageCount(tvPageCount, item)
            tvAuthor.isVisible = item.author.isNotBlank()
            tvAuthor.text = item.author
            tvInBookshelf.isVisible = callBack.isInBookshelf(item)
            if (item.latestChapterTitle.isNullOrEmpty()) {
                tvLasted.gone()
            } else {
                tvLasted.text = context.getString(R.string.lasted_show, item.latestChapterTitle)
                tvLasted.visible()
            }
            tvIntroduce.text = item.trimIntro(context)
            tvIntroduce.isVisible = tvIntroduce.text.isNotBlank()
            val kinds = item.discoveryKindList()
            if (kinds.isEmpty()) {
                llKind.gone()
            } else {
                llKind.visible()
                llKind.setLabels(kinds)
            }
            ivCover.load(
                item,
                AppConfig.loadCoverOnlyWifi
            )
        }
    }

    private fun bindGrid(binding: ItemExploreBookGridBinding, item: SearchBook) {
        binding.run {
            val isCompact = gridColumns >= 3
            tvName.text = item.name
            bindPageCount(tvPageCount, item)
            tvAuthor.isVisible = item.author.isNotBlank()
            tvAuthor.text = item.author
            if (item.latestChapterTitle.isNullOrEmpty()) {
                tvLasted.gone()
            } else {
                tvLasted.text = context.getString(R.string.lasted_show, item.latestChapterTitle)
                tvLasted.visible()
            }
            val kinds = item.discoveryKindList()
            if (isCompact || kinds.isEmpty()) {
                llKind.gone()
            } else {
                llKind.visible()
                llKind.textSize = 11f
                llKind.setLabels(kinds.take(3))
            }
            if (isCompact) {
                tvIntroduce.gone()
            } else {
                tvIntroduce.text = item.trimIntro(context)
                tvIntroduce.isVisible = tvIntroduce.text.isNotBlank()
            }
            tvInBookshelf.isVisible = callBack.isInBookshelf(item)
            ivCover.load(
                item,
                AppConfig.loadCoverOnlyWifi
            )
        }
    }

    private fun bindPageCount(tvPageCount: TextView, item: SearchBook) {
        val text = item.discoveryPageCountText()
        tvPageCount.isVisible = text != null
        tvPageCount.text = text.orEmpty()
    }

    private fun SearchBook.discoveryKindList(): List<String> {
        val pageCount = discoveryPageCountText()
        return getKindList().filterNot { it == pageCount }
    }

    private fun SearchBook.discoveryPageCountText(): String? {
        if (type and BookType.image == 0) {
            return null
        }
        val text = wordCount?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return text.takeIf { pageCountRegex.containsMatchIn(it) }
    }

    private fun bindListChange(binding: ItemExploreBookListBinding, item: SearchBook, bundle: Bundle) {
        binding.run {
            bundle.keySet().forEach {
                when (it) {
                    "isInBookshelf" -> tvInBookshelf.isVisible =
                        callBack.isInBookshelf(item)
                }
            }
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ViewBinding) {
        GlassStyle.pressFeedback(holder.itemView)
        holder.itemView.setOnClickListener {
            getItem(holder.bindingAdapterPosition - getHeaderCount())?.let {
                callBack.showBookInfo(it)
            }
        }
    }

    interface CallBack {
        /**
         * 是否已经加入书架
         */
        fun isInBookshelf(book: SearchBook): Boolean

        fun showBookInfo(book: SearchBook)
    }

    companion object {
        private val pageCountRegex = Regex("""\d+\s*(?:P|p|页|頁|張|张)""")
    }
}
