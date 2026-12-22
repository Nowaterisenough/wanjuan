package io.wanjuan.app.ui.video

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.visible

class ChapterAdapter(
    private var chapters: List<BookChapter>,
    private var selectedPosition: Int = -1,
    private val isVolume: Boolean = false,
    private val isCached: (BookChapter) -> Boolean = { false },
    private val onChapterClick: (BookChapter, Int) -> Unit
) : RecyclerView.Adapter<ChapterAdapter.ChapterViewHolder>() {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ChapterViewHolder {
        val resourceId = if (isVolume) {
            R.layout.item_video_chapter_volume
        } else {
            R.layout.item_video_chapter
        }
        val view = LayoutInflater.from(parent.context)
            .inflate(resourceId, parent, false)
        return ChapterViewHolder(view)
    }

    override fun onBindViewHolder(holder: ChapterViewHolder, position: Int) {
        if (position >= 0 && position < chapters.size) {
            holder.bind(chapters[position], position == selectedPosition)
        }
    }

    override fun getItemCount(): Int = chapters.size

    fun updateSelectedPosition(newPosition: Int) {
        if (newPosition < 0 || newPosition >= chapters.size) {
            return
        }
        val oldPosition = selectedPosition
        selectedPosition = newPosition
        if (oldPosition >= 0 && oldPosition < chapters.size) {
            notifyItemChanged(oldPosition)
        }
        notifyItemChanged(newPosition)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun updateData(newToc: List<BookChapter>?) {
        this.chapters = newToc ?: return
        notifyDataSetChanged() //全量更新
    }

    inner class ChapterViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvChapterName: TextView = itemView.findViewById(R.id.tvChapterName)
        private val ivCacheStatus: ImageView? = itemView.findViewById(R.id.ivCacheStatus)

        fun bind(chapter: BookChapter, isSelected: Boolean) {
            tvChapterName.text = chapter.title
            tvChapterName.textSize = if (isVolume) 12f else if (isSelected) 14.5f else 13.5f
            val context = itemView.context
            val fill = WindowStyle.selectionFill(context)
            itemView.isSelected = isSelected
            itemView.background = if (isSelected) WindowStyle.filledBackground(fill, UiCorner.actionRadius(context)) else null
            tvChapterName.setTextColor(if (isSelected) WindowStyle.onFill(fill) else context.primaryTextColor)
            if (!isVolume && isCached(chapter)) {
                ivCacheStatus?.setColorFilter(if (isSelected) WindowStyle.onFill(fill) else context.accentColor)
                ivCacheStatus?.visible()
            } else {
                ivCacheStatus?.gone()
            }
            itemView.setOnClickListener {
                val previousPosition = selectedPosition
                selectedPosition = bindingAdapterPosition
                if (previousPosition >= 0) {
                    notifyItemChanged(previousPosition) //更新之前的
                }
                if (selectedPosition >= 0) {
                    notifyItemChanged(selectedPosition) //更新当前选中的
                }
                onChapterClick(chapter, selectedPosition)
            }
        }
    }
}
