package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.ui.book.ProgressMinimapView
import io.wanjuan.app.ui.book.ProgressMinimapDragCalculator
import io.wanjuan.app.utils.dpToPx
import kotlin.math.roundToInt

class ChapterProgressMinimapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ProgressMinimapView(context, attrs, defStyleAttr, textReader = true) {

    private val contentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 3.2f.dpToPx()
        color = ColorUtils.setAlphaComponent(Color.WHITE, 88)
        letterSpacing = 0f
    }

    private var chapterText: String = ""
    private var contentLayout: StaticLayout? = null
    private var contentLayoutWidth = -1

    init {
        refreshPalette()
    }

    fun refreshPalette() {
        minimapStyle.refreshPalette()
        contentPaint.color = ColorUtils.setAlphaComponent(minimapStyle.palette.textColor, 140)
        invalidate()
    }

    fun updateChapter(content: String, pageCount: Int, progress: Int) {
        val safeContent = content.ifBlank { " " }
        if (chapterText != safeContent) {
            chapterText = safeContent
            contentLayout = null
            pinnedProgressRatio = null
        }
        updateProgress(pageCount, progress)
    }

    fun updateProgress(pageCount: Int, progress: Int) {
        val safePageCount = pageCount.coerceAtLeast(0)
        val safeProgress = progress.coerceIn(0, (safePageCount - 1).coerceAtLeast(0))
        if (this.pageCount == safePageCount && this.progress == safeProgress && !isDragging) {
            return
        }
        this.pageCount = safePageCount
        this.progress = safeProgress
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width != oldWidth || height != oldHeight) {
            contentLayout = null
        }
    }

    override fun ratioForY(y: Float): Float {
        val maxPage = (pageCount - 1).coerceAtLeast(0)
        if (maxPage == 0 || trackRect.height() <= 0f) {
            return 0f
        }
        val thumbHeight = thumbHeight(trackRect.height())
        return ProgressMinimapDragCalculator.ratioForY(
            y,
            dragThumbTouchOffset,
            trackRect.top,
            trackRect.bottom,
            thumbHeight
        )
    }

    override fun pageForRatio(ratio: Float): Int {
        val maxPage = (pageCount - 1).coerceAtLeast(0)
        return (ratio * maxPage).toInt().coerceIn(0, maxPage)
    }

    override fun progressRatio(): Float {
        return if (pageCount <= 1) 0f else progress / (pageCount - 1).toFloat()
    }

    override fun drawContent(canvas: Canvas) {
        val contentInsetX = 3f.dpToPx()
        val contentInsetY = 7f.dpToPx()
        val textWidth = (trackRect.width() - contentInsetX * 2).roundToInt().coerceAtLeast(1)
        val layout = chapterContentLayout(textWidth)
        val availableHeight = (trackRect.height() - contentInsetY * 2).coerceAtLeast(1f)
        val scaleY = (availableHeight / layout.height.coerceAtLeast(1)).coerceAtMost(1f)

        canvas.save()
        canvas.clipRect(trackRect)
        canvas.translate(trackRect.left + contentInsetX, trackRect.top + contentInsetY)
        canvas.scale(1f, scaleY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun chapterContentLayout(textWidth: Int): StaticLayout {
        val current = contentLayout
        if (current != null && contentLayoutWidth == textWidth) {
            return current
        }
        return StaticLayout.Builder.obtain(chapterText, 0, chapterText.length, contentPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.78f)
            .build()
            .also {
                contentLayout = it
                contentLayoutWidth = textWidth
            }
    }
}
