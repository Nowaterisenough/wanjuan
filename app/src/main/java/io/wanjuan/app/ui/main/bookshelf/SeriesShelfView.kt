package io.wanjuan.app.ui.main.bookshelf

import io.wanjuan.app.utils.applyTint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.ui.widget.image.CoverImageView
import io.wanjuan.app.utils.dpToPx
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun View.clearShelfCovers() {
    if (this is SeriesShelfView) {
        clearCovers()
    } else {
        findViewById<CoverImageView>(R.id.iv_cover)?.clearCover()
    }
}

internal class SeriesShelfView(context: Context, grid: Boolean, compact: Boolean = false) : LinearLayout(context) {
    private val gutter = 2 * resources.getDimensionPixelSize(R.dimen.bookshelf_grid_cover_spacing)
    private val titleSpacing = resources.getDimensionPixelSize(R.dimen.bookshelf_grid_title_spacing)
    private val covers = SeriesCoverStack(context, gutter, grid, titleSpacing / 2)
    private val count = TextView(context)
    private val title = TextView(context)

    init {
        orientation = if (grid) VERTICAL else HORIZONTAL
        gravity = if (grid) Gravity.TOP else Gravity.CENTER_VERTICAL
        isFocusable = true
        setBackgroundResource(R.drawable.bg_item_focused_on_tv)
        val selectable = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)
        if (selectable.resourceId != 0) foreground = context.getDrawable(selectable.resourceId)
        val listWidth = if (compact) R.dimen.bookshelf_compact_cover_width else R.dimen.bookshelf_list_cover_width
        val stackWidth = if (grid) MATCH_PARENT else resources.getDimensionPixelSize(listWidth) + 2 * (gutter + covers.sideSpace)
        addView(covers, LayoutParams(stackWidth, WRAP_CONTENT))
        val caption = LinearLayout(context).apply {
            gravity = if (grid) Gravity.TOP else Gravity.CENTER_VERTICAL
            if (grid) setPadding(gutter / 2, 0, gutter / 2, 0)
        }
        title.apply {
            setTextColor(context.primaryTextColor)
            if (grid) {
                includeFontPadding = false
                setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimensionPixelSize(R.dimen.bookshelf_grid_title_size).toFloat())
            } else textSize = 16f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        caption.addView(title, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1f))
        count.apply {
            setTextColor(context.getColor(R.color.tv_text_summary))
            if (grid) includeFontPadding = false
            textSize = 11f
            isSingleLine = true
        }
        caption.addView(count, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = 6.dpToPx() })
        addView(caption, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            if (grid) {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = titleSpacing - titleSpacing / 2
            } else marginStart = 4.dpToPx()
        })
    }

    /** The rotated corners can use the grid decoration without changing the size of a book. */
    fun useGridSideMargins(offsets: Rect) {
        val margin = minOf(offsets.left, offsets.right)
        if (covers.sideSpace != margin) {
            covers.sideSpace = margin
            covers.requestLayout()
        }
        offsets.left -= margin
        offsets.right -= margin
    }

    fun clearCovers() = covers.bind(emptyList())

    fun bind(series: BookSeries, click: () -> Unit, longClick: () -> Unit) {
        covers.bind(series.books)
        title.text = series.key.title
        count.text = context.getString(R.string.series_count, series.books.size)
        contentDescription = context.getString(R.string.series_description, title.text, count.text)
        setOnClickListener { click() }
        setOnLongClickListener { longClick(); true }
    }
}

/** Keep the first volume legible and reveal the next two covers on either side. */
private class SeriesCoverStack(context: Context, private val gutter: Int, private val grid: Boolean,
                               private val titleSpace: Int) : ViewGroup(context) {
    var sideSpace = if (grid) 0 else 3.dpToPx()
    private val covers = List(BookSeries.COVER_COUNT) { CoverImageView(context) }
    private val lift = floatArrayOf(0f, 0.13f, 0.05f)
    private val centers = FloatArray(covers.size)
    private var stackTop = 0f
    private var stackBottom = 0f
    private val edgeInset = 1.dpToPx()
    private var visibleCount = 0

    init {
        for (index in covers.indices.reversed()) {
            val cover = covers[index]
            cover.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if (index == 0) cover.elevation = 2f * resources.displayMetrics.density
            cover.foreground = GradientDrawable().apply {
                setColor(if (index == 0) Color.TRANSPARENT else 0x18000000)
                setStroke(1.dpToPx(), 0x20000000)
                cornerRadius = 12f // Matches the outline of CoverImageView.
            }
            addView(cover)
        }
    }

    fun bind(books: List<Book>) {
        visibleCount = minOf(books.size, covers.size)
        covers.forEachIndexed { index, cover ->
            cover.isVisible = index < visibleCount
            if (cover.isVisible) cover.loadThumb(books[index], false) else cover.clearCover()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val singleWidth = (width - 2 * (gutter + sideSpace)).coerceAtLeast(0)
        val coverWidth = if (grid) (singleWidth * 0.94f).roundToInt() else singleWidth
        val coverWidthSpec = MeasureSpec.makeMeasureSpec(coverWidth, MeasureSpec.EXACTLY)
        for (index in 0 until visibleCount) covers[index].measure(coverWidthSpec, heightMeasureSpec)

        val h = covers.first().measuredHeight.toDouble()
        val w = coverWidth.toDouble()
        val room = (width - 2 * edgeInset).coerceAtLeast(coverWidth)
        // Solve w*cos(angle) + h*sin(angle) = room for the largest tilt that fits this cell.
        val diagonal = hypot(w, h)
        val maxAngle = if (diagonal > 0) {
            Math.toDegrees(atan2(h, w) - acos((room / diagonal).coerceIn(0.0, 1.0))).toFloat()
        } else 0f
        // Borrow part of the caption gap while keeping its baseline at the ordinary book's height.
        val gridSlotHeight = singleWidth * 4 / 3 + gutter + titleSpace
        val heightLimit = if (grid && diagonal > 0) {
            Math.toDegrees(atan2(w, h) - acos((gridSlotHeight / diagonal).coerceIn(0.0, 1.0))).toFloat()
        } else 24f
        val tilt = minOf(maxAngle, heightLimit).coerceIn(0f, 24f)
        stackTop = 0f
        stackBottom = 0f
        for (index in 0 until visibleCount) {
            val cover = covers[index]
            cover.rotation = when (index) {
                1 -> -tilt
                2 -> tilt * 2f / 3f
                else -> 0f
            }
            val radians = Math.toRadians(abs(cover.rotation).toDouble())
            val halfHeight = ((h * cos(radians) + w * sin(radians)) / 2).toFloat()
            val center = -coverWidth * lift[index]
            if (grid) {
                val maxCenter = (gridSlotHeight - halfHeight).coerceAtLeast(halfHeight)
                centers[index] = (gridSlotHeight - h.toFloat() / 2f + center).coerceIn(halfHeight, maxCenter)
                continue
            }
            centers[index] = center
            stackTop = minOf(stackTop, center - halfHeight)
            stackBottom = maxOf(stackBottom, center + halfHeight)
        }
        val height = if (grid) gridSlotHeight else maxOf(singleWidth * 4 / 3 + 2 * gutter, ceil(stackBottom - stackTop).toInt() + gutter)
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val originY = if (grid) 0f else (height - stackTop - stackBottom) / 2f
        for (index in 0 until visibleCount) {
            val cover = covers[index]
            val w = cover.measuredWidth
            val h = cover.measuredHeight
            val left = (width - w) / 2
            val top = (originY + centers[index] - h / 2f).roundToInt()
            cover.layout(left, top, left + w, top + h)
        }
    }
}

internal fun Context.showSeries(series: BookSeries, select: (Book) -> Unit) {
    val names = series.books.map { book ->
        listOf(book.name, book.author).filter(String::isNotBlank).joinToString("  ·  ")
    }.toTypedArray()
    AlertDialog.Builder(this).setTitle(series.key.title).setItems(names) { _, index -> select(series.books[index]) }
        .setNegativeButton(android.R.string.cancel, null).show().applyTint()
}
