package io.wanjuan.app.ui.book.read.config

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.isVisible
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.config.AdvancedTitleConfig
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.ui.book.read.page.TitleAnimationAssets
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.utils.dpToPx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A draft composition belongs only to this dialog. Scrubbing never changes the reading position. */
internal class TitleAnimationPreview(context: Context, private val scope: CoroutineScope) : LinearLayout(context) {
    private val assets = TitleAnimationAssets()
    private val palette = ReaderSheetStyle.textReader(context)
    private val caption = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = ChapterProvider.titlePaint.typeface
        letterSpacing = ReadBookConfig.letterSpacing
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(palette.textColor)
        val inset = 10.dpToPx()
        setPadding(inset, inset, inset, inset)
    }
    private val movie = LottieAnimationView(context).apply {
        isVisible = false
        repeatCount = LottieDrawable.INFINITE
        assets.attach(this)
        setSafeMode(true)
        contentDescription = "标题动画预览"
    }
    private val controls = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isVisible = false
    }
    private val play = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(palette.accentTextColor)
        textSize = 14f
    }
    private val timeline = SeekBar(context).apply {
        max = 1000
        contentDescription = "标题动画进度"
        ReaderUiStyle.styleSlider(this)
    }
    private var job: Job? = null
    private var playing = !AppConfig.isEInkMode
    var valid = true
        private set

    init {
        orientation = VERTICAL
        val frame = FrameLayout(context).apply {
            clipToOutline = true
            background = ReaderUiStyle.rounded(context, palette.panel, 14)
            addView(caption, FrameLayout.LayoutParams(-1, -2))
            addView(movie, FrameLayout.LayoutParams(-1, 134.dpToPx(), Gravity.CENTER))
        }
        addView(frame, LayoutParams(-1, -2))
        controls.addView(play, LayoutParams(52.dpToPx(), 44.dpToPx()))
        controls.addView(timeline, LayoutParams(0, 44.dpToPx(), 1f))
        addView(controls)
        movie.addAnimatorUpdateListener {
            if (playing && !timeline.isPressed) {
                val frame = (movie.progress * timeline.max).toInt()
                if (kotlin.math.abs(frame - timeline.progress) >= 4) timeline.progress = frame
            }
        }
        play.setOnClickListener { setPlaying(!playing) }
        timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, n: Int, fromUser: Boolean) {
                if (!fromUser) return
                setPlaying(false)
                movie.progress = n.toFloat() / bar.max
            }
            override fun onStartTrackingTouch(bar: SeekBar) = setPlaying(false)
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    private fun setPlaying(value: Boolean) {
        playing = value
        play.text = if (value) "暂停" else "播放"
        if (!value) movie.pauseAnimation() else {
            if (movie.progress >= .999f) movie.progress = 0f
            movie.resumeAnimation()
        }
    }

    fun resize(size: Int, heightFactor: Int) {
        caption.textSize = size.toFloat()
        val scale = (size.toFloat() / ReadBookConfig.textSize.coerceAtLeast(1)).coerceIn(.6f, 2.5f)
        // Leave a safe inset for artwork near the composition's top and bottom edges.
        val zoom = (scale * .83f).coerceAtMost(1.28f)
        movie.scaleX = zoom
        movie.scaleY = zoom
        movie.layoutParams = movie.layoutParams.apply { height = (heightFactor.coerceIn(30, 60) * 2.5f).toInt().dpToPx() }
    }

    fun render(json: String, book: Book?, parts: AdvancedTitleConfig.Parts) {
        job?.cancel()
        movie.cancelAnimation()
        valid = json.isBlank()
        caption.text = listOf(parts.s1, parts.s2).filter(String::isNotBlank).joinToString("\n")
        if (valid || !movie.isVisible) {
            caption.isVisible = true
            movie.isVisible = false
            controls.isVisible = false
        }
        if (valid) return
        job = scope.launch {
            delay(130)
            val composition = withContext(Dispatchers.Default) {
                runCatching {
                    val source = AdvancedTitleConfig.renderTemplate(json, book, parts)
                    if (!AdvancedTitleConfig.hasRenderableLayers(source)) return@runCatching null
                    LottieCompositionFactory.fromJsonStringSync(assets.styledJson(source), null).value
                }.getOrNull()
            }
            if (composition == null || composition.bounds.isEmpty || composition.duration <= 0f) {
                controls.isVisible = false
                movie.isVisible = false
                caption.isVisible = true
                caption.text = context.getString(R.string.advanced_title_invalid_json)
                return@launch
            }
            movie.setComposition(composition)
            movie.progress = if (AppConfig.isEInkMode) .5f else 0f
            timeline.progress = (movie.progress * timeline.max).toInt()
            caption.isVisible = false
            controls.isVisible = true
            movie.isVisible = true
            valid = true
            setPlaying(playing)
        }
    }

    fun release() {
        job?.cancel()
        movie.cancelAnimation()
        movie.removeAllUpdateListeners()
        assets.clear()
    }
}
