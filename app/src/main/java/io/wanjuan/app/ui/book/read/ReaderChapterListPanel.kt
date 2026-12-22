package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import com.bumptech.glide.Glide
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.model.BookCover
import io.wanjuan.app.model.ReadManga
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.utils.hideSoftInput

class ReaderChapterListPanel(
    context: Context,
    private val currentChapter: Int,
    close: () -> Unit,
    private val select: (BookChapter) -> Unit
) : LinearLayout(context) {
    var manga: Book? = null
    private data class Artwork(val first: String?, val pages: Int?)
    private val artwork = mutableMapOf<String, Artwork>()
    private val colors = ReaderSheetStyle.resolve(context)
    private val numberedChapter = Regex("""^第.{1,12}[章回话卷集]""")
    private var chapters = emptyList<BookChapter>()
    private var displayed = emptyList<BookChapter>()
    private val filter = EditText(context)
    private val status = label("正在加载章节", Ui.TEXT_CAPTION)
    private val adapter = ChapterAdapter()
    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = this@ReaderChapterListPanel.adapter
        itemAnimator = null
    }

    init {
        orientation = VERTICAL
        background = GlassStyle.surface(context, 28, colors.surface)
        clipToOutline = true
        isClickable = true
        setPadding(dp(Ui.INSET), dp(Ui.GAP), dp(Ui.INSET), dp(Ui.GAP))
        addView(android.view.View(context).apply { background = Ui.rounded(context, colors.stroke) },
            LayoutParams(dp(24), dp(3)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(context.getString(R.string.manga_rail_chapters), Ui.TEXT_TITLE).apply { setTypeface(typeface, Typeface.BOLD) },
                LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
            addView(label("定位当前", Ui.TEXT_CAPTION).apply {
                gravity = Gravity.CENTER
                setTextColor(colors.accentTextColor)
                setOnClickListener { locateCurrent() }
            }, LayoutParams(dp(74), dp(Ui.CONTROL_NORMAL)))
            addView(Ui.icon(context, R.drawable.ic_close_x, "关闭面板", colors.secondaryTextColor).apply {
                setOnClickListener { close() }
            }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        })
        filter.apply {
            hint = "查找章节名称或序号"
            textSize = Ui.TEXT_BODY.toFloat()
            isSingleLine = true
            setTextColor(colors.textColor)
            setHintTextColor(colors.secondaryTextColor)
            background = Ui.rounded(context, colors.panel, Ui.RADIUS_CONTROL, colors.stroke)
            setPadding(dp(13), 0, dp(13), 0)
            doAfterTextChanged { render() }
        }
        addView(filter, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
        addView(status, LayoutParams(-1, dp(Ui.CONTROL_COMPACT)))
        addView(list, LayoutParams(-1, 0, 1f))
    }

    fun submitChapters(values: List<BookChapter>) {
        chapters = values
        render()
        locateCurrent()
    }

    fun showLoadError() {
        status.text = "目录加载失败，请关闭后重试"
    }

    private fun render() {
        val query = filter.text.toString().trim()
        displayed = chapters.filter { query.isEmpty() || it.title.contains(query, true) || (it.index + 1).toString() == query }
        status.text = if (displayed.isEmpty()) "没有匹配的章节" else "${displayed.size} 章"
        adapter.notifyDataSetChanged()
    }

    private fun locateCurrent() {
        filter.setText("")
        val index = displayed.indexOfFirst { it.index == currentChapter }
        if (index >= 0) {
            // Keep the previous episode accessible even after the thumbnail finishes loading.
            val first = if (manga?.isImage == true && index > 0) index - 1 else index
            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(first, 0)
        }
    }

    fun closeKeyboard() {
        filter.hideSoftInput()
        filter.clearFocus()
    }

    private fun dp(value: Int) = Ui.dp(context, value)
    private fun label(value: String, size: Int = Ui.TEXT_BODY) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(if (size == Ui.TEXT_CAPTION) colors.secondaryTextColor else colors.textColor)
    }

    private inner class ChapterAdapter : RecyclerView.Adapter<ChapterHolder>() {
        override fun getItemCount() = displayed.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChapterHolder {
            val root = LinearLayout(context).apply {
                orientation = HORIZONTAL
                minimumHeight = dp(Ui.CONTROL_NORMAL)
                setPadding(dp(10), dp(Ui.GAP), dp(10), dp(Ui.GAP))
                layoutParams = RecyclerView.LayoutParams(-1, -2)
                isFocusable = true
            }
            val title = label("")
            val detail = label("正在阅读", Ui.TEXT_CAPTION).apply { setTextColor(colors.selectedTextColor) }
            root.gravity = Gravity.CENTER_VERTICAL
            val cover = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = Ui.rounded(context, colors.panel, 8)
                clipToOutline = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            root.addView(cover, LayoutParams(dp(44), dp(58)).apply { marginEnd = dp(12) })
            root.addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(title)
                addView(detail, LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }, LayoutParams(0, -2, 1f))
            return ChapterHolder(root, title, detail, cover)
        }

        override fun onBindViewHolder(holder: ChapterHolder, position: Int) {
            val chapter = displayed[position]
            val selected = chapter.index == currentChapter
            holder.title.text = if (numberedChapter.containsMatchIn(chapter.title)) chapter.title
                else "${chapter.index + 1}  ${chapter.title}"
            holder.title.setTextColor(if (selected) colors.selectedTextColor else colors.textColor)
            holder.job?.cancel()
            holder.detail.isVisible = selected
            holder.detail.text = "正在阅读"
            holder.cover.isVisible = false
            val book = manga
            holder.root.minimumHeight = dp(if (book?.isImage == true && !chapter.isVolume) 74 else Ui.CONTROL_NORMAL)
            if (book?.isImage == true && !chapter.isVolume) {
                fun render(art: Artwork) {
                    holder.cover.isVisible = !art.first.isNullOrBlank()
                    if (holder.cover.isVisible) BookCover.loadManga(context, art.first, sourceOrigin = book.origin)
                        .override(dp(88), dp(116)).centerCrop().into(holder.cover)
                    holder.detail.text = listOfNotNull(if (selected) "正在阅读" else null,
                        art.pages?.let { "$it 页" }).joinToString(" · ")
                    holder.detail.setTextColor(if (selected) colors.selectedTextColor else colors.secondaryTextColor)
                    holder.detail.isVisible = holder.detail.text.isNotBlank()
                }
                val loaded = listOfNotNull(ReadManga.curMangaChapter, ReadManga.prevMangaChapter, ReadManga.nextMangaChapter)
                    .firstOrNull { it.chapter.bookUrl == book.bookUrl && it.chapter.index == chapter.index }
                val known = loaded?.let { Artwork(it.imageUrls.firstOrNull(), it.imageCount) } ?: artwork[chapter.url]
                val count = chapter.wordCount?.takeIf { it.endsWith("页") }?.removeSuffix("页")?.trim()?.toIntOrNull()
                render(known ?: Artwork(chapter.imgUrl, count))
                if (known == null && count == null) {
                    holder.job = this@ReaderChapterListPanel.findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                        val result = withContext(IO) {
                            var first = chapter.imgUrl
                            var size = 0
                            val cached = runCatching { BookHelp.getContent(book, chapter) }.getOrNull()
                            if (!cached.isNullOrEmpty()) BookHelp.flowImages(chapter, cached).distinctUntilChanged().collect {
                                if (size++ == 0) first = it
                            }
                            Artwork(first, size.takeIf { it > 0 })
                        }
                        artwork[chapter.url] = result
                        if (isAttachedToWindow && displayed.getOrNull(holder.bindingAdapterPosition) === chapter) render(result)
                    }
                }
            }
            holder.root.isSelected = selected
            holder.title.setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
            holder.root.background = if (selected) Ui.rounded(context, colors.panelStrong) else null
            holder.root.setOnClickListener { if (!chapter.isVolume) select(chapter) }
        }
        override fun onViewRecycled(holder: ChapterHolder) {
            holder.job?.cancel()
            if (holder.cover.drawable != null) Glide.with(holder.cover.context.applicationContext).clear(holder.cover)
        }
    }

    private class ChapterHolder(val root: LinearLayout, val title: TextView, val detail: TextView,
        val cover: ImageView) : RecyclerView.ViewHolder(root) {
        var job: Job? = null
    }
}
