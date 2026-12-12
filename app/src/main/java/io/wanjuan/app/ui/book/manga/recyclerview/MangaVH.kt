package io.wanjuan.app.ui.book.manga.recyclerview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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

    protected abstract fun retryImage(attempt: Int)

    fun clearImage() {
        requestId++
        recovery.clear()
        Glide.with(context).clear(mImage)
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

        var retries = retryAttempt ?: 0
        fun showLoading() {
            mFlProgress.isVisible = true
            mLoading.isVisible = true
            mRetry?.isGone = true
            mProgress.isVisible = true
            mProgress.translationY = 0f
            mProgress.setText(R.string.manga_image_connecting)
            if (isDoubleColumn) {
                applyDoubleColumnItemLayout(loading = true)
            }
            recovery.loading(imageUrl, retries, { mRetry?.isVisible = true }) { _, percentage, bytesRead, totalBytes ->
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
        showLoading()
        try {
            val request = BookCover.loadManga(
                context,
                imageUrl,
                sourceOrigin = ReadManga.book?.origin,
                transformation = transformation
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
                    return false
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
                    onImageReady?.invoke()
                    return false
                }
            }).into(mImage)
        } catch (e: Exception) {
            e.printOnDebug()
            if (currentRequest == requestId) showFailure(listOf(e))
        }

    }
}
