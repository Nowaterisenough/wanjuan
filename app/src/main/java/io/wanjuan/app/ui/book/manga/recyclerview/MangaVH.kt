package io.wanjuan.app.ui.book.manga.recyclerview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Transformation
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.bitmap.BitmapResource
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import io.wanjuan.app.R
import io.wanjuan.app.exception.SourceAccessException
import io.wanjuan.app.model.BookCover
import io.wanjuan.app.model.ReadManga
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.isAbsUrl
import io.wanjuan.app.utils.printOnDebug

abstract class MangaVH<VB : ViewBinding>(val binding: VB, private val context: Context) :
    RecyclerView.ViewHolder(binding.root) {

    protected lateinit var mLoading: ProgressBar
    protected lateinit var mImage: AppCompatImageView
    protected lateinit var mProgress: TextView
    protected lateinit var mFlProgress: FrameLayout
    protected var mRetry: Button? = null

    private val minHeight = context.resources.displayMetrics.heightPixels * 2 / 3
    private val recovery = MangaImageRecovery(itemView, ::retryImage)
    private var requestId = 0L
    private var pendingPreview: (() -> Unit)? = null
    private var previewDrawable: BitmapDrawable? = null
    protected var loadFailed = false
        private set

    fun showAvailablePreview() {
        if (mImage.drawable == null) {
            val current = previewDrawable
            if (current != null) mImage.setImageDrawable(current) else pendingPreview?.invoke()
        }
    }

    protected abstract fun retryImage(attempt: Int)

    fun clearImage() {
        requestId++
        pendingPreview = null
        previewDrawable = null
        loadFailed = false
        recovery.clear()
        Glide.with(context).clear(mImage)
        mImage.setImageDrawable(null)
    }

    fun initComponent(
        loading: ProgressBar,
        image: AppCompatImageView,
        progress: TextView,
        button: Button? = null,
        flProgress: FrameLayout,
    ) {
        mLoading = loading
        mImage = image
        mRetry = button
        mProgress = progress
        mFlProgress = flProgress
    }

    @SuppressLint("CheckResult")
    fun loadImageWithRetry(
        imageUrl: String,
        isHorizontal: Boolean,
        isDoubleColumn: Boolean,
        isLastImage: Boolean,
        transformation: Transformation<Bitmap>?,
        retryAttempt: Int?,
        preview: () -> Bitmap?,
        onImageReady: (() -> Unit)? = null,
    ) {
        fun applyDoubleColumnItemLayout(loading: Boolean) {
            itemView.updateLayoutParams<ViewGroup.LayoutParams> {
                height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
            itemView.minimumHeight = if (loading) 96.dpToPx() else 0
            mImage.updateLayoutParams<FrameLayout.LayoutParams> {
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                gravity = Gravity.NO_GRAVITY
            }
            mImage.scaleType = ImageView.ScaleType.FIT_CENTER
        }

        fun applyImageLayout() {
            if (isDoubleColumn) {
                applyDoubleColumnItemLayout(loading = false)
            } else if (!isHorizontal) {
                itemView.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                }
                mImage.updateLayoutParams<FrameLayout.LayoutParams> {
                    gravity = Gravity.NO_GRAVITY
                }
                if (isLastImage) {
                    mImage.updateLayoutParams<FrameLayout.LayoutParams> {
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                    itemView.minimumHeight = minHeight
                } else {
                    mImage.updateLayoutParams<FrameLayout.LayoutParams> {
                        height = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    itemView.minimumHeight = 0
                }
                mImage.scaleType = ImageView.ScaleType.FIT_XY
            } else {
                itemView.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                itemView.minimumHeight = 0
                mImage.updateLayoutParams<FrameLayout.LayoutParams> {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                    gravity = Gravity.CENTER
                }
                mImage.scaleType = ImageView.ScaleType.FIT_CENTER
            }
        }

        var retries = retryAttempt ?: 0
        fun showLoading() {
            loadFailed = false
            mFlProgress.isVisible = previewDrawable == null
            mLoading.isVisible = true
            mRetry?.isGone = true
            mProgress.isVisible = true
            mProgress.translationY = 0f
            mProgress.setText(R.string.manga_image_connecting)
            if (isDoubleColumn && previewDrawable == null) {
                applyDoubleColumnItemLayout(loading = true)
            }
            recovery.loading(imageUrl, retries, {
                mFlProgress.isVisible = true
                mRetry?.isVisible = true
                if (previewDrawable != null) {
                    mLoading.isGone = true
                    mProgress.isGone = true
                }
            }) { _, percentage, bytesRead, totalBytes ->
                if (previewDrawable != null) {
                    // Glide clears the target on stop and restarts it on resume.
                    showAvailablePreview()
                    return@loading
                }
                when {
                    bytesRead == 0L && totalBytes == 0L ->
                        mProgress.setText(R.string.manga_image_connecting)
                    totalBytes <= 0L ->
                        mProgress.setText(R.string.is_loading)
                    else -> {
                        @SuppressLint("SetTextI18n")
                        mProgress.text = "$percentage%"
                    }
                }
            }
        }

        fun showFailure(causes: List<Throwable>, target: Target<Drawable>? = null) {
            loadFailed = true
            pendingPreview = null
            // Glide can restart the same request on resume or reconnect. Count its failures
            // against the same retry budget and leave an active transfer alone.
            recovery.failed(imageUrl, retries++, causes) {
                if (target?.request?.isRunning == true) showLoading() else retryImage(retries)
            }
            mFlProgress.isVisible = true
            mLoading.isGone = true
            mRetry?.isVisible = true
            val accessError = causes.filterIsInstance<SourceAccessException>().firstOrNull()
            mProgress.isVisible = accessError != null
            mProgress.text = accessError?.message
            mProgress.gravity = Gravity.CENTER
            mProgress.translationY = if (accessError != null) 56 * context.resources.displayMetrics.density else 0f
            if (previewDrawable != null) return
            if (isDoubleColumn) {
                applyDoubleColumnItemLayout(loading = true)
            } else {
                itemView.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
            }
        }

        // Glide otherwise reuses an equivalent running request, including its old listener.
        clearImage()
        val currentRequest = requestId
        // Only fill the gap if the full-size request didn't complete synchronously from memory.
        pendingPreview = {
            preview()?.let { bitmap ->
                val frame = if (transformation == null) bitmap else {
                    val input = requireNotNull(BitmapResource.obtain(bitmap, Glide.get(context).bitmapPool))
                    val output = transformation.transform(context, input, bitmap.width, bitmap.height)
                    if (output !== input) input.recycle()
                    output.get()
                }
                previewDrawable = BitmapDrawable(context.resources, frame)
                mImage.setImageDrawable(previewDrawable)
                pendingPreview = null
                mFlProgress.isGone = true
                applyImageLayout()
            }
        }
        showLoading()
        try {
            val request = BookCover.loadManga(
                context,
                imageUrl,
                sourceOrigin = ReadManga.book?.origin,
                transformation = transformation,
                useMemoryCache = retryAttempt == null,
            )
            if (retryAttempt != null && imageUrl.isAbsUrl()) {
                // A successful HTTP response can contain corrupt bytes. Skip the raw cache
                // on retry and cache only the successfully decoded page.
                request.diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            }
            request.priority(Priority.IMMEDIATE).addListener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean,
                ): Boolean {
                    if (currentRequest != requestId) return true
                    showFailure(e?.rootCauses.orEmpty(), target)
                    return previewDrawable != null
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>?,
                    dataSource: DataSource,
                    isFirstResource: Boolean,
                ): Boolean {
                    if (currentRequest != requestId) return true
                    recovery.clear()
                    mFlProgress.isGone = true
                    pendingPreview = null
                    previewDrawable = null
                    loadFailed = false
                    applyImageLayout()
                    onImageReady?.invoke()
                    return false
                }
            }).into(mImage)
            showAvailablePreview()
        } catch (e: Exception) {
            e.printOnDebug()
            if (currentRequest == requestId) showFailure(listOf(e))
        }

    }
}
