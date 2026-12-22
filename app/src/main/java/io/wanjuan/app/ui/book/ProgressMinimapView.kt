package io.wanjuan.app.ui.book

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.wanjuan.app.utils.dpToPx
import kotlin.math.abs

/** The track and touch lifecycle are shared. Each reader maps ratios to its own content. */
abstract class ProgressMinimapView(
    context: Context,
    attrs: AttributeSet?,
    defStyleAttr: Int,
    textReader: Boolean
) : View(context, attrs, defStyleAttr) {
    var onPreviewStart: (() -> Unit)? = null
    var onPreviewCancel: (() -> Unit)? = null
    var onProgressChanging: ((progressRatio: Float) -> Unit)? = null
    var onProgressChanged: ((progressRatio: Float) -> Unit)? = null

    protected val minimapStyle = ProgressMinimapStyle(context, textReader)
    protected val trackRect = RectF()
    protected var pageCount = 0
    protected var progress = 0
    protected var pinnedProgressRatio: Float? = null
    protected var isDragging = false
        private set
    protected var dragThumbTouchOffset = 0f
        private set

    private val thumbRect = RectF()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var dragRatio: Float? = null
    private var dragStartY = 0f
    private var hasDragged = false

    init {
        isClickable = true
        isFocusable = true
    }

    protected abstract fun drawContent(canvas: Canvas)
    protected abstract fun progressRatio(): Float
    protected abstract fun ratioForY(y: Float): Float
    protected abstract fun pageForRatio(ratio: Float): Int
    protected open fun onDragWithoutCommit() = Unit
    protected open fun onDragPreview(ratio: Float?) = Unit

    fun pinProgressRatio(progressRatio: Float) {
        pinnedProgressRatio = progressRatio.coerceIn(0f, 1f)
        invalidate()
    }

    fun clearPinnedProgressRatio() {
        if (pinnedProgressRatio == null) return
        pinnedProgressRatio = null
        invalidate()
    }

    fun shouldPreservePanelPosition() = isDragging || pinnedProgressRatio != null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pageCount <= 1) return
        updateTrackRect()
        minimapStyle.drawTrack(canvas, trackRect)
        drawContent(canvas)
        updateThumbRect()
        minimapStyle.drawThumb(canvas, thumbRect, isPressed)
    }

    private fun updateTrackRect() {
        val inset = minimapStyle.horizontalInset
        trackRect.set(
            paddingLeft + inset, paddingTop.toFloat(),
            width - paddingRight - inset, height - paddingBottom.toFloat()
        )
    }

    protected fun thumbHeight(trackHeight: Float) = minimapStyle.thumbHeight(trackHeight, pageCount)

    private fun displayRatio() = dragRatio ?: pinnedProgressRatio ?: progressRatio()

    private fun updateThumbRect() {
        val height = thumbHeight(trackRect.height())
        val travel = (trackRect.height() - height).coerceAtLeast(0f)
        val top = trackRect.top + travel * displayRatio().coerceIn(0f, 1f)
        thumbRect.set(trackRect.left + 2f.dpToPx(), top, trackRect.right - 2f.dpToPx(), top + height)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || pageCount <= 1) {
            if (isDragging) finishDrag(commit = false)
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A track press can synchronously scroll the reader and update its progress.
                isDragging = true
                isPressed = true
                parent?.requestDisallowInterceptTouchEvent(true)
                beginDrag(event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && (hasDragged || abs(event.y - dragStartY) >= touchSlop)) {
                    preview(event.y)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging) return false
                if (hasDragged) {
                    preview(event.y)
                    finishDrag(commit = true)
                    performClick()
                } else {
                    finishDrag(commit = false)
                }
            }
            MotionEvent.ACTION_CANCEL -> if (isDragging) finishDrag(commit = false)
            else -> return super.onTouchEvent(event)
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun beginDrag(y: Float) {
        updateTrackRect()
        updateThumbRect()
        val inside = y >= thumbRect.top && y <= thumbRect.bottom
        dragThumbTouchOffset = ProgressMinimapDragCalculator.dragTouchOffset(
            inside, y, thumbRect.top, thumbRect.height()
        )
        dragStartY = y
        hasDragged = false
        dragRatio = displayRatio()
        pinnedProgressRatio = null
        if (inside) invalidate() else preview(y)
    }

    private fun preview(y: Float) {
        if (!hasDragged) onPreviewStart?.invoke()
        hasDragged = true
        updateTrackRect()
        val ratio = ratioForY(y)
        dragRatio = ratio
        invalidate()
        onDragPreview(ratio)
        onProgressChanging?.invoke(ratio)
    }

    private fun finishDrag(commit: Boolean) {
        val ratio = dragRatio
        if (commit && ratio != null) {
            progress = pageForRatio(ratio)
            pinnedProgressRatio = ratio
        }
        parent?.requestDisallowInterceptTouchEvent(false)
        isPressed = false
        isDragging = false
        dragRatio = null
        onDragPreview(null)
        if (!commit && hasDragged) onPreviewCancel?.invoke()
        invalidate()
        if (commit && ratio != null) onProgressChanged?.invoke(ratio) else onDragWithoutCommit()
    }
}
