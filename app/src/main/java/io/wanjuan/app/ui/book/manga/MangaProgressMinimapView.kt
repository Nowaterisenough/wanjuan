package io.wanjuan.app.ui.book.manga

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.ColorUtils
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import io.wanjuan.app.model.BookCover
import io.wanjuan.app.R
import io.wanjuan.app.ui.book.ProgressMinimapStyle
import io.wanjuan.app.ui.book.ProgressMinimapDragCalculator
import io.wanjuan.app.ui.book.manga.entities.MangaPage
import io.wanjuan.app.utils.dpToPx
import kotlin.math.roundToInt

class MangaProgressMinimapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onProgressChanging: ((progressRatio: Float) -> Unit)? = null
    var onProgressChanged: ((progressRatio: Float) -> Unit)? = null
    var onProgressDragFinished: (() -> Unit)? = null
    var onThumbnailReady: ((pageIndex: Int, imageUrl: String) -> Unit)? = null

    private val trackRect = RectF()
    private val thumbRect = RectF()
    private val pageRect = RectF()
    private val minimapStyle = ProgressMinimapStyle(context)
    private val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var pageCount: Int = 0
    private var progress: Int = 0
    private var scrollProgressRatio: Float? = null
    private var chapterIndex: Int? = null
    private var imageUrls: List<String> = emptyList()
    private var sourceOrigin: String? = null
    private var bookUrl: String? = null
    private val thumbnailRecoveryState = MangaThumbnailRecoveryState()
    private val thumbnailDrawables = mutableMapOf<Int, Drawable>()
    private val thumbnailTargets = mutableMapOf<Int, CustomTarget<Drawable>>()
    private val thumbnailLoadingIndexes = mutableSetOf<Int>()
    private val thumbnailCacheRecoveryKeys = mutableMapOf<Int, MangaThumbnailPageKey>()
    private var clearingThumbnailTargets = false
    private var thumbnailLoadingEnabled = true
    private var dragRatio: Float? = null
    private var pinnedProgressRatio: Float? = null
    private var dragThumbTouchOffset = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var dragStartY = 0f
    private var hasDragged = false
    private var isDragging = false
    private var maxAvailableHeightPx = Int.MAX_VALUE

    init {
        isClickable = true
        isFocusable = true
    }

    fun refreshPalette() {
        minimapStyle.refreshPalette()
        invalidate()
    }

    fun setMaxAvailableHeight(maxHeightPx: Int) {
        val safeMaxHeight = maxHeightPx.coerceAtLeast(0)
        if (maxAvailableHeightPx == safeMaxHeight) {
            return
        }
        maxAvailableHeightPx = safeMaxHeight
        requestLayout()
    }

    fun desiredHeightWithin(maxHeightPx: Int): Int {
        return desiredHeightForPageCount().coerceAtMost(maxHeightPx.coerceAtLeast(0))
    }

    fun pinProgressRatio(progressRatio: Float) {
        pinnedProgressRatio = progressRatio.coerceIn(0f, 1f)
        invalidate()
    }

    fun clearPinnedProgressRatio() {
        if (pinnedProgressRatio == null) {
            return
        }
        pinnedProgressRatio = null
        invalidate()
    }

    fun isDraggingProgress(): Boolean {
        return isDragging
    }

    fun shouldPreservePanelPosition(): Boolean {
        return isDragging || pinnedProgressRatio != null
    }

    fun resumeThumbnailLoading() {
        if (thumbnailLoadingEnabled) {
            return
        }
        thumbnailLoadingEnabled = true
        maybeLoadThumbnails()
    }

    fun pauseThumbnailLoading() {
        if (!thumbnailLoadingEnabled) {
            return
        }
        // Glide clears active targets again from its ON_STOP observer. Remove ours first so an
        // onLoadCleared callback cannot immediately enqueue another request while it is stopping.
        thumbnailLoadingEnabled = false
        clearThumbnailTargets()
    }

    fun updatePages(
        chapterIndex: Int,
        imageUrls: List<String>,
        sourceOrigin: String?,
        progress: Int,
        progressRatio: Float?,
        bookUrl: String?,
    ) {
        if (isDragging) {
            return
        }
        val safeImageUrls = imageUrls.filter { it.isNotBlank() }
        val pagesChanged = this.bookUrl != bookUrl || this.chapterIndex != chapterIndex ||
            this.imageUrls != safeImageUrls || this.sourceOrigin != sourceOrigin
        if (pagesChanged) {
            clearThumbnailTargets()
            this.chapterIndex = chapterIndex
            this.bookUrl = bookUrl
            this.imageUrls = safeImageUrls
            this.sourceOrigin = sourceOrigin
            pinnedProgressRatio = null
            thumbnailRecoveryState.updatePages(chapterIndex, safeImageUrls)
        }
        updateProgress(safeImageUrls.size, progress, progressRatio)
        // A previously hidden panel may have pending body images or cancelled thumbnail requests.
        maybeLoadThumbnails()
    }

    private fun matchingThumbnail(page: MangaPage, bookUrl: String?, sourceOrigin: String?): Drawable? {
        if (this.bookUrl != bookUrl || this.sourceOrigin != sourceOrigin ||
            chapterIndex != page.chapterIndex || imageUrls.getOrNull(page.index) != page.mImageUrl
        ) return null
        return thumbnailDrawables[page.index]?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }
    }

    internal fun estimatedPageHeight(
        page: MangaPage, bookUrl: String?, sourceOrigin: String?, width: Int
    ): Int? {
        if (width <= 0) return null
        val drawable = matchingThumbnail(page, bookUrl, sourceOrigin) ?: return null
        return (width.toFloat() * drawable.intrinsicHeight / drawable.intrinsicWidth).roundToInt().coerceAtLeast(1)
    }

    internal fun previewFor(page: MangaPage, bookUrl: String?, sourceOrigin: String?): Bitmap? {
        val drawable = matchingThumbnail(page, bookUrl, sourceOrigin) ?: return null
        val w = drawable.intrinsicWidth
        val h = drawable.intrinsicHeight
        // Glide owns the thumbnail, and the strip changes its bounds on every draw. A holder
        // may outlive both the strip's target and the current chapter, so copy only a small frame.
        val scale = minOf(1f, MAX_PREVIEW_EDGE_PX / maxOf(w, h))
        val bitmap = Bitmap.createBitmap(
            (w * scale).roundToInt().coerceAtLeast(1),
            (h * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val bounds = drawable.copyBounds()
        try {
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
        } finally {
            drawable.bounds = bounds
        }
        return bitmap
    }

    internal fun markBodyImageReady(key: MangaThumbnailPageKey) {
        thumbnailRecoveryState.markBodyImageReady(key)
        maybeLoadThumbnails()
    }

    fun updateProgress(pageCount: Int, progress: Int, progressRatio: Float?) {
        if (isDragging) {
            return
        }
        val safePageCount = pageCount.coerceAtLeast(0)
        val safeProgress = progress.coerceIn(0, (safePageCount - 1).coerceAtLeast(0))
        val safeProgressRatio = progressRatio?.coerceIn(0f, 1f)
            ?: pageProgressRatio(safePageCount, safeProgress)
        val pageCountChanged = this.pageCount != safePageCount
        val progressChanged = this.progress != safeProgress
        val progressRatioChanged = this.scrollProgressRatio != safeProgressRatio
        if (!isDragging && pinnedProgressRatio == null &&
            (pageCountChanged || progressChanged || progressRatioChanged)
        ) {
            pinnedProgressRatio = null
        }
        if (this.pageCount == safePageCount &&
            this.progress == safeProgress &&
            this.scrollProgressRatio == safeProgressRatio &&
            !isDragging
        ) {
            return
        }
        this.pageCount = safePageCount
        this.progress = safeProgress
        this.scrollProgressRatio = safeProgressRatio
        if (pageCountChanged) {
            requestLayout()
        }
        if (progressChanged) {
            prioritizeCurrentThumbnail()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        maybeLoadThumbnails()
    }

    override fun onDetachedFromWindow() {
        clearThumbnailTargets()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if ((width != oldWidth || height != oldHeight) && thumbnailTargets.isEmpty()) {
            maybeLoadThumbnails()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = resources.getDimensionPixelSize(R.dimen.reader_minimap_width)
        val maxHeight = maxHeightForMeasureSpec(heightMeasureSpec)
        val desiredHeight = desiredHeightForPageCount().coerceAtMost(maxHeight)
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pageCount <= 1) {
            return
        }
        updateTrackRect()
        drawTrack(canvas)
        drawPageStrip(canvas)
        drawThumb(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || pageCount <= 1) {
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                isDragging = true
                if (!beginDrag(event.y)) {
                    isPressed = false
                    isDragging = false
                    return false
                }
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                updateDragFromY(event.y)
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!hasDragged) {
                    finishDrag()
                    return true
                }
                commitDrag(event.y)
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                finishDrag()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun finishDrag(notifyFinished: Boolean = true) {
        parent.requestDisallowInterceptTouchEvent(false)
        isPressed = false
        isDragging = false
        dragRatio = null
        dragThumbTouchOffset = 0f
        dragStartY = 0f
        hasDragged = false
        invalidate()
        if (notifyFinished) {
            onProgressDragFinished?.invoke()
        }
    }

    private fun beginDrag(y: Float): Boolean {
        updateTrackRect()
        val thumbHeight = thumbHeight(trackRect.height())
        val travel = (trackRect.height() - thumbHeight).coerceAtLeast(0f)
        val initialRatio = dragRatio ?: pinnedProgressRatio ?: progressRatio()
        val thumbTop = trackRect.top + travel * initialRatio.coerceIn(0f, 1f)
        val touchInsideThumb = isTouchInsideThumb(y, thumbTop, thumbHeight)
        dragThumbTouchOffset = ProgressMinimapDragCalculator.dragTouchOffset(
            touchInsideThumb,
            y,
            thumbTop,
            thumbHeight
        )
        dragStartY = y
        hasDragged = !touchInsideThumb
        pinnedProgressRatio = null
        dragRatio = if (touchInsideThumb) initialRatio else ratioForY(y)
        invalidate()
        if (!touchInsideThumb) {
            onProgressChanging?.invoke(dragRatio ?: progressRatio())
        }
        return true
    }

    private fun isTouchInsideThumb(y: Float, thumbTop: Float, thumbHeight: Float): Boolean {
        return y >= thumbTop && y <= thumbTop + thumbHeight
    }

    private fun updateDragFromY(y: Float) {
        if (!hasDragged && kotlin.math.abs(y - dragStartY) < touchSlop) {
            return
        }
        hasDragged = true
        updateTrackRect()
        val ratio = ratioForY(y)
        dragRatio = ratio
        invalidate()
        onProgressChanging?.invoke(ratio)
    }

    private fun commitDrag(y: Float) {
        updateDragFromY(y)
        val ratio = dragRatio ?: progressRatio()
        progress = pageForRatio(ratio)
        pinnedProgressRatio = ratio
        finishDrag(notifyFinished = false)
        onProgressChanged?.invoke(ratio)
    }

    private fun ratioForY(y: Float): Float {
        val maxPage = (pageCount - 1).coerceAtLeast(0)
        if (maxPage == 0 || trackRect.height() <= 0f) {
            return 0f
        }
        val thumbHeight = thumbHeight(trackRect.height())
        val centerY = y - dragThumbTouchOffset + thumbHeight / 2f
        return ratioForThumbCenterY(centerY)
    }

    private fun ratioForThumbCenterY(centerY: Float): Float {
        val thumbHeight = thumbHeight(trackRect.height())
        return ProgressMinimapDragCalculator.ratioForTrackY(
            centerY,
            trackRect.top + thumbHeight / 2f,
            trackRect.bottom - thumbHeight / 2f
        )
    }

    private fun thumbCenterYForRatio(ratio: Float): Float {
        val thumbHeight = thumbHeight(trackRect.height())
        val travelTop = trackRect.top + thumbHeight / 2f
        val travelBottom = trackRect.bottom - thumbHeight / 2f
        return travelTop + (travelBottom - travelTop).coerceAtLeast(0f) * ratio.coerceIn(0f, 1f)
    }

    private fun pageForRatio(ratio: Float): Int {
        if (pageCount <= 0) {
            return 0
        }
        val scaledProgress = (ratio.coerceIn(0f, 1f) * pageCount).coerceIn(0f, pageCount.toFloat())
        return if (scaledProgress >= pageCount) {
            pageCount - 1
        } else {
            scaledProgress.toInt().coerceIn(0, pageCount - 1)
        }
    }

    private fun progressRatio(): Float {
        return scrollProgressRatio ?: pageProgressRatio(pageCount, progress)
    }

    private fun pageProgressRatio(pageCount: Int, progress: Int): Float {
        return if (pageCount <= 0) {
            0f
        } else {
            progress.coerceIn(0, pageCount - 1) / pageCount.toFloat()
        }
    }

    private fun updateTrackRect() {
        val horizontalInset = minimapStyle.horizontalInset
        trackRect.set(
            paddingLeft + horizontalInset,
            paddingTop.toFloat(),
            width - paddingRight - horizontalInset,
            height - paddingBottom.toFloat()
        )
    }

    private fun drawTrack(canvas: Canvas) {
        minimapStyle.drawTrack(canvas, trackRect)
    }

    private fun drawPageStrip(canvas: Canvas) {
        val contentInsetX = 3f.dpToPx()
        val contentInsetY = 7f.dpToPx()
        val left = trackRect.left + contentInsetX
        val right = trackRect.right - contentInsetX
        val top = trackRect.top + contentInsetY
        val bottom = trackRect.bottom - contentInsetY
        val availableHeight = (bottom - top).coerceAtLeast(1f)
        val pageHeight = availableHeight / pageCount.coerceAtLeast(1)
        val gap = if (pageHeight >= 4f.dpToPx()) 1f.dpToPx() else 0f

        canvas.save()
        canvas.clipRect(trackRect)
        for (index in 0 until pageCount) {
            val pageTop = top + pageHeight * index + gap / 2f
            val pageBottom = top + pageHeight * (index + 1) - gap / 2f
            pageRect.set(left, pageTop, right, pageBottom.coerceAtLeast(pageTop + 1f))
            if (thumbnailDrawables.containsKey(index)) {
                drawPageThumbnail(canvas, index)
            } else {
                drawPagePlaceholder(canvas, index)
            }
        }
        canvas.restore()
    }

    private fun drawPageThumbnail(canvas: Canvas, index: Int) {
        val drawable = thumbnailDrawables[index] ?: return
        val oldAlpha = drawable.alpha
        drawable.alpha = 232
        drawable.setBounds(
            pageRect.left.roundToInt(),
            pageRect.top.roundToInt(),
            pageRect.right.roundToInt(),
            pageRect.bottom.roundToInt()
        )
        drawable.draw(canvas)
        drawable.alpha = oldAlpha
    }

    private fun drawPagePlaceholder(canvas: Canvas, index: Int) {
        val alpha = when {
            index == progress -> 112
            index % 2 == 0 -> 68
            else -> 50
        }
        pagePaint.color = ColorUtils.setAlphaComponent(minimapStyle.palette.textColor, alpha)
        canvas.drawRect(pageRect, pagePaint)
    }

    private fun drawThumb(canvas: Canvas) {
        val thumbHeight = thumbHeight(trackRect.height())
        val ratio = dragRatio ?: pinnedProgressRatio ?: progressRatio()
        val centerY = thumbCenterYForRatio(ratio)
        val top = centerY - thumbHeight / 2f
        thumbRect.set(
            trackRect.left + 2f.dpToPx(),
            top,
            trackRect.right - 2f.dpToPx(),
            top + thumbHeight
        )
        minimapStyle.drawThumb(canvas, thumbRect, isPressed)
    }

    private fun thumbHeight(trackHeight: Float) = minimapStyle.thumbHeight(trackHeight, pageCount)

    private fun maybeLoadThumbnails() {
        if (!thumbnailLoadingEnabled ||
            !isAttachedToWindow ||
            windowVisibility != VISIBLE ||
            !isShown ||
            imageUrls.isEmpty()
        ) {
            return
        }
        loadCurrentThumbnailIfNeeded()
        loadCacheRecoveryCandidates()
        val remainingSlots = MAX_THUMBNAIL_REQUESTS - thumbnailLoadingIndexes.size
        if (remainingSlots <= 0) {
            return
        }
        imageUrls.indices.asSequence()
            .filter {
                !thumbnailTargets.containsKey(it) &&
                    !thumbnailDrawables.containsKey(it) &&
                    !thumbnailLoadingIndexes.contains(it) &&
                    thumbnailRecoveryState.keyAt(it)
                        ?.let(thumbnailRecoveryState::canLoadInBackground) == true
            }
            .sortedWith(compareBy<Int> { kotlin.math.abs(it - progress) }.thenBy { it })
            .take(remainingSlots)
            .forEach { index ->
                thumbnailRecoveryState.keyAt(index)?.let { key ->
                    loadThumbnail(key, cacheOnly = false)
                }
            }
    }

    private fun loadCurrentThumbnailIfNeeded() {
        val key = thumbnailRecoveryState.keyAt(progress) ?: return
        if (thumbnailLoadingIndexes.size >= MAX_THUMBNAIL_REQUESTS ||
            thumbnailTargets.containsKey(progress) ||
            thumbnailDrawables.containsKey(progress) ||
            !thumbnailRecoveryState.canLoadInBackground(key)
        ) {
            return
        }
        loadThumbnail(key, cacheOnly = false)
    }

    private fun loadCacheRecoveryCandidates() {
        thumbnailRecoveryState.cacheRecoveryCandidates(
            priorityPageIndex = progress,
        ).forEach { key ->
            when {
                thumbnailDrawables.containsKey(key.pageIndex) -> {
                    thumbnailRecoveryState.markThumbnailReady(key)
                }

                thumbnailLoadingIndexes.contains(key.pageIndex) -> {
                    cancelThumbnailTarget(key.pageIndex)
                    startCacheRecoveryIfSlotAvailable(key)
                }
            }
        }
        val remainingSlots = MAX_THUMBNAIL_REQUESTS - thumbnailLoadingIndexes.size
        thumbnailRecoveryState.cacheRecoveryCandidates(
            availableSlots = remainingSlots,
            priorityPageIndex = progress,
        ).forEach { key ->
            startCacheRecoveryIfSlotAvailable(key)
        }
    }

    private fun startCacheRecoveryIfSlotAvailable(key: MangaThumbnailPageKey) {
        if (thumbnailDrawables.containsKey(key.pageIndex)) {
            thumbnailRecoveryState.markThumbnailReady(key)
            return
        }
        if (thumbnailLoadingIndexes.size >= MAX_THUMBNAIL_REQUESTS) {
            return
        }
        if (thumbnailTargets.containsKey(key.pageIndex)) {
            cancelThumbnailTarget(key.pageIndex)
        }
        thumbnailRecoveryState.markCacheRecoveryStarted(key)
        loadThumbnail(key, cacheOnly = true)
    }

    private fun prioritizeCurrentThumbnail() {
        val currentKey = thumbnailRecoveryState.keyAt(progress)
        val currentNeedsCacheRecovery = currentKey != null &&
            thumbnailRecoveryState.cacheRecoveryCandidates(
                availableSlots = 1,
                priorityPageIndex = progress,
            ).firstOrNull() == currentKey
        if (
            !isAttachedToWindow ||
            !isShown ||
            currentKey == null ||
            (!thumbnailRecoveryState.canLoadInBackground(currentKey) &&
                !currentNeedsCacheRecovery) ||
            thumbnailTargets.containsKey(progress) ||
            thumbnailDrawables.containsKey(progress)
        ) {
            return
        }
        thumbnailLoadingIndexes.toList()
            .filter { index -> index != progress }
            .forEach { index -> cancelThumbnailTarget(index) }
        maybeLoadThumbnails()
    }

    private fun cancelThumbnailTarget(index: Int) {
        val target = thumbnailTargets.remove(index) ?: return
        thumbnailLoadingIndexes.remove(index)
        thumbnailCacheRecoveryKeys.remove(index)?.let {
            thumbnailRecoveryState.markCacheRecoveryCancelled(it)
        }
        val wasClearingThumbnailTargets = clearingThumbnailTargets
        clearingThumbnailTargets = true
        try {
            runCatching {
                Glide.with(context).clear(target)
            }
        } finally {
            clearingThumbnailTargets = wasClearingThumbnailTargets
        }
    }

    private fun loadThumbnail(key: MangaThumbnailPageKey, cacheOnly: Boolean) {
        val index = key.pageIndex
        val url = key.imageUrl
        if (!thumbnailLoadingIndexes.add(index)) {
            return
        }
        val target = object : CustomTarget<Drawable>(
            thumbnailRequestWidth(),
            thumbnailRequestHeight()
        ) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                if (thumbnailTargets[index] !== this ||
                    !thumbnailRecoveryState.isCurrent(key)
                ) {
                    return
                }
                thumbnailCacheRecoveryKeys.remove(index)
                thumbnailDrawables[index] = resource.mutate()
                thumbnailRecoveryState.markThumbnailReady(key)
                thumbnailLoadingIndexes.remove(index)
                invalidate()
                onThumbnailReady?.invoke(index, url)
                maybeLoadThumbnails()
            }

            override fun onLoadFailed(errorDrawable: Drawable?) {
                if (thumbnailTargets[index] !== this ||
                    !thumbnailRecoveryState.isCurrent(key)
                ) {
                    return
                }
                thumbnailTargets.remove(index)
                thumbnailCacheRecoveryKeys.remove(index)
                thumbnailDrawables.remove(index)
                thumbnailLoadingIndexes.remove(index)
                thumbnailRecoveryState.markThumbnailFailed(key)
                runCatching {
                    Glide.with(context).clear(this)
                }
                invalidate()
                maybeLoadThumbnails()
            }

            override fun onLoadCleared(placeholder: Drawable?) {
                if (thumbnailTargets[index] !== this) {
                    return
                }
                thumbnailTargets.remove(index)
                thumbnailCacheRecoveryKeys.remove(index)?.let {
                    thumbnailRecoveryState.markCacheRecoveryCancelled(it)
                }
                thumbnailDrawables.remove(index)
                thumbnailLoadingIndexes.remove(index)
                invalidate()
                if (!clearingThumbnailTargets && thumbnailLoadingEnabled) {
                    // Glide may invoke onLoadCleared synchronously while pausing its lifecycle.
                    // Never start a replacement request from the same callback stack.
                    post {
                        maybeLoadThumbnails()
                    }
                }
            }
        }
        thumbnailTargets[index] = target
        if (cacheOnly) {
            thumbnailCacheRecoveryKeys[index] = key
        } else {
            thumbnailCacheRecoveryKeys.remove(index)
        }
        val request = BookCover.loadManga(
            context,
            url,
            sourceOrigin = sourceOrigin
        ).override(
            thumbnailRequestWidth(),
            thumbnailRequestHeight()
        ).onlyRetrieveFromCache(cacheOnly)
        if (cacheOnly) {
            request.priority(Priority.HIGH).into(target)
        } else {
            request.priority(Priority.LOW).into(target)
        }
    }

    private fun clearThumbnailTargets() {
        val targets = thumbnailTargets.values.toList()
        val cacheRecoveryKeys = thumbnailCacheRecoveryKeys.values.toList()
        thumbnailTargets.clear()
        thumbnailCacheRecoveryKeys.clear()
        thumbnailDrawables.clear()
        thumbnailLoadingIndexes.clear()
        cacheRecoveryKeys.forEach(thumbnailRecoveryState::markCacheRecoveryCancelled)
        clearingThumbnailTargets = true
        try {
            targets.forEach { target ->
                runCatching {
                    Glide.with(context).clear(target)
                }
            }
        } finally {
            clearingThumbnailTargets = false
        }
    }

    private fun thumbnailRequestWidth(): Int {
        return (width.takeIf { it > 0 } ?: 44f.dpToPx().roundToInt()).coerceAtLeast(32)
    }

    private fun thumbnailRequestHeight(): Int {
        val baseHeight = height.takeIf { it > 0 } ?: desiredHeightForPageCount()
        return (baseHeight / pageCount.coerceAtLeast(1)).coerceIn(48f.dpToPx().roundToInt(), 240f.dpToPx().roundToInt())
    }

    private fun desiredHeightForPageCount(): Int {
        val baseHeight = MINIMAP_BASE_HEIGHT_DP.dpToPx()
        val pageHeight = MINIMAP_PAGE_HEIGHT_DP.dpToPx()
        val minHeight = MINIMAP_MIN_HEIGHT_DP.dpToPx()
        val maxHeight = MINIMAP_MAX_HEIGHT_DP.dpToPx()
        return (baseHeight + pageHeight * pageCount.coerceAtLeast(1))
            .roundToInt()
            .coerceIn(minHeight.roundToInt(), maxHeight.roundToInt())
    }

    private fun maxHeightForMeasureSpec(heightMeasureSpec: Int): Int {
        val configuredMaxHeight = MINIMAP_MAX_HEIGHT_DP.dpToPx()
            .roundToInt()
            .coerceAtMost(maxAvailableHeightPx)
        return when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.AT_MOST,
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
                .takeIf { it > 0 }
                ?.coerceAtMost(configuredMaxHeight)
                ?: configuredMaxHeight

            else -> configuredMaxHeight
        }
    }

    private companion object {
        const val MAX_PREVIEW_EDGE_PX = 512f
        const val MINIMAP_MIN_HEIGHT_DP = 360f
        const val MINIMAP_MAX_HEIGHT_DP = 620f
        const val MINIMAP_BASE_HEIGHT_DP = 180f
        const val MINIMAP_PAGE_HEIGHT_DP = 18f
        private const val MAX_THUMBNAIL_REQUESTS = 3
    }
}
