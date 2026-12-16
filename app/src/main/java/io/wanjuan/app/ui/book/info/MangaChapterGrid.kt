package io.wanjuan.app.ui.book.info

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.lib.theme.Selector
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.uiTypeface
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

internal class MangaChapterGrid(context: Context, private val open: (BookChapter) -> Unit) :
    RecyclerView(context) {
    private val grid = GridLayoutManager(context, 3)
    private var entries = emptyList<BookChapter>()
    private var current = -1
    private var cellWidth = 0

    init {
        layoutManager = grid
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (entries[position].isVolume) grid.spanCount else 1
        }
        isNestedScrollingEnabled = false
        itemAnimator = null
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateColumns() }
    }

    fun bind(chapters: List<BookChapter>, selected: Int) {
        entries = chapters
        current = selected
        val longest = entries.maxOfOrNull { if (it.isVolume) 0 else it.title.length } ?: 0
        val minWidth = when {
            longest > 9 -> 144
            longest > 5 -> 106
            else -> 80
        }
        cellWidth = (minWidth.dpToPx() * resources.configuration.fontScale).toInt().coerceAtLeast(1)
        updateColumns()
        adapter = ChapterAdapter()
        val position = entries.indexOfFirst { it.index == selected && !it.isVolume }
        if (position >= grid.spanCount) grid.scrollToPositionWithOffset(position, 52.dpToPx())
    }

    private fun updateColumns() {
        if (width > 0 && cellWidth > 0) grid.spanCount = (width / cellWidth).coerceIn(1, 6)
    }

    private class Cell(val label: TextView) : ViewHolder(label)

    private inner class ChapterAdapter : Adapter<Cell>() {
        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Cell(TextView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                val gap = 4.dpToPx()
                setMargins(gap, gap, gap, gap)
            }
            minHeight = 46.dpToPx()
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(7.dpToPx(), 6.dpToPx(), 7.dpToPx(), 6.dpToPx())
        })

        override fun onBindViewHolder(holder: Cell, position: Int) = with(holder.label) {
            val chapter = entries[position]
            val active = !chapter.isVolume && chapter.index == current
            text = chapter.title.ifBlank { context.getString(R.string.manga_chapter_number, position + 1) }
            contentDescription = text
            isSelected = active
            gravity = if (chapter.isVolume) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
            setTypeface(context.uiTypeface(), if (chapter.isVolume || active) Typeface.BOLD else Typeface.NORMAL)
            val accent = context.accentColor
            val ink = if (ColorUtils.isColorLight(accent)) Color.BLACK else Color.WHITE
            setTextColor(if (active) ink else context.primaryTextColor)
            val fill = if (active) accent else context.getCompatColor(R.color.background_menu)
            background = if (chapter.isVolume) null else Selector.shapeBuild()
                .setCornerRadius(UiCorner.actionRadius(context).toInt())
                .setDefaultBgColor(fill)
                .setPressedBgColor(ColorUtils.darkenColor(fill))
                .create()
            setOnClickListener(if (chapter.isVolume) null else OnClickListener { open(chapter) })
            isClickable = !chapter.isVolume
            isFocusable = !chapter.isVolume
        }
    }
}
