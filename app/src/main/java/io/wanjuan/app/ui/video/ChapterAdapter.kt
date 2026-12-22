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
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.help.glide.ImageLoader
import io.wanjuan.app.utils.dpToPx
import androidx.core.view.isVisible
import com.bumptech.glide.Glide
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

        private val cover = itemView.findViewById<ImageView>(R.id.episode_cover)

        init {
            GlassStyle.pressFeedback(itemView)
            cover?.background = UiCorner.opaqueRounded(0xff26393e.toInt(), 8f.dpToPx())
            cover?.clipToOutline = true
        }

        fun bind(chapter: BookChapter, isSelected: Boolean) {
            tvChapterName.text = chapter.title
            tvChapterName.textSize = if (isVolume) 12f else 15f
            val context = itemView.context
            cover?.let {
                val url = chapter.imgUrl
                it.isVisible = !url.isNullOrBlank()
                if (it.isVisible) ImageLoader.load(context, url).centerCrop().into(it) else Glide.with(it).clear(it)
            }
            itemView.isSelected = isSelected
            itemView.background = if (isSelected) UiCorner.opaqueRounded(0x0c73e7c2, if (isVolume) 8f.dpToPx() else 0f) else null
            tvChapterName.setTextColor(if (isSelected) 0xff8ce2cf.toInt() else 0xfff7f7f2.toInt())
            if (!isVolume && isCached(chapter)) {
                ivCacheStatus?.setColorFilter(0xff8ce2cf.toInt())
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
