package io.wanjuan.app.ui.book.changesource

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import io.wanjuan.app.R
import io.wanjuan.app.base.adapter.DiffRecyclerAdapter
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.data.entities.SearchBook
import io.wanjuan.app.databinding.ItemChangeSourceBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.ModernActionPopup
import io.wanjuan.app.utils.getCompatColor
import splitties.views.onLongClick

class ChangeSourceAdapter(
    context: Context,
    private val callBack: CallBack
) : DiffRecyclerAdapter<SearchBook, ItemChangeSourceBinding>(context) {

    private var modernMenuPopup: PopupWindow? = null

    override val diffItemCallback = object : DiffUtil.ItemCallback<SearchBook>() {
        override fun areItemsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
            return oldItem.bookUrl == newItem.bookUrl
        }

        override fun areContentsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
            return oldItem.originName == newItem.originName
                    && oldItem.author == newItem.author
                    && oldItem.getDisplayLastChapterTitle() == newItem.getDisplayLastChapterTitle()
                    && oldItem.chapterWordCountText == newItem.chapterWordCountText
                    && oldItem.respondTime == newItem.respondTime
        }

    }

    override fun getViewBinding(parent: ViewGroup): ItemChangeSourceBinding {
        return ItemChangeSourceBinding.inflate(inflater, parent, false)
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemChangeSourceBinding,
        item: SearchBook,
        payloads: MutableList<Any>
    ) {
        with(binding) {
            if (payloads.isEmpty()) {
                tvOrigin.text = item.originName
                tvAuthor.text = item.author
                tvLast.text = item.getDisplayLastChapterTitle()
                tvCurrentChapterWordCount.text = item.chapterWordCountText
                tvRespondTime.text = context.getString(R.string.respondTime, item.respondTime)
            } else {
                for (payload in payloads) {
                    if (payload !is Bundle) continue
                    if (payload.containsKey("name")) tvOrigin.text = item.originName
                    if (payload.containsKey("latest")) tvLast.text = item.getDisplayLastChapterTitle()
                }
            }
            ivChecked.visibility = if (callBack.oldBookUrl == item.bookUrl) View.VISIBLE else View.INVISIBLE
            showScore(callBack.getBookScore(item))
            val showDetails = AppConfig.changeSourceLoadWordCount
            tvCurrentChapterWordCount.isVisible = showDetails && !item.chapterWordCountText.isNullOrBlank()
            tvRespondTime.isVisible = showDetails && item.respondTime >= 0
        }
    }

    private fun ItemChangeSourceBinding.showScore(score: Int) {
        ivGood.isVisible = score >= 0
        ivBad.isVisible = score <= 0
        val good = if (score > 0) R.color.md_red_A200 else R.color.md_red_100
        val bad = if (score < 0) R.color.md_blue_A200 else R.color.md_blue_100
        DrawableCompat.setTint(ivGood.drawable, context.getCompatColor(good))
        DrawableCompat.setTint(ivBad.drawable, context.getCompatColor(bad))
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemChangeSourceBinding) {
        fun setScore(score: Int) {
            val book = getItem(holder.bindingAdapterPosition) ?: return
            binding.showScore(score)
            callBack.setBookScore(book, score)
        }
        binding.ivGood.setOnClickListener { setScore(if (binding.ivBad.isVisible) 1 else 0) }
        binding.ivBad.setOnClickListener { setScore(if (binding.ivGood.isVisible) -1 else 0) }
        holder.itemView.setOnClickListener {
            getItem(holder.bindingAdapterPosition)?.let(callBack::onSourceSelected)
        }
        holder.itemView.onLongClick {
            getItem(holder.bindingAdapterPosition)?.let { showMenu(holder.itemView, it) }
        }
    }

    private fun showMenu(view: View, book: SearchBook) {
        modernMenuPopup = ModernActionPopup.showFromMenu(view, R.menu.change_source_item, modernMenuPopup) {
            when (it.itemId) {
                R.id.menu_top_source -> callBack.topSource(book)
                R.id.menu_bottom_source -> callBack.bottomSource(book)
                R.id.menu_edit_source -> callBack.editSource(book)
                R.id.menu_disable_source -> callBack.disableSource(book)
                R.id.menu_delete_source -> callBack.deleteSource(book)
            }
            true
        }
    }

    interface CallBack {
        val oldBookUrl: String?
        fun onSourceSelected(searchBook: SearchBook)
        fun topSource(searchBook: SearchBook)
        fun bottomSource(searchBook: SearchBook)
        fun editSource(searchBook: SearchBook)
        fun disableSource(searchBook: SearchBook)
        fun deleteSource(searchBook: SearchBook)
        fun setBookScore(searchBook: SearchBook, score: Int)
        fun getBookScore(searchBook: SearchBook): Int
    }
}
