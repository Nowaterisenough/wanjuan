package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import io.wanjuan.app.help.PaperInkHelper
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.ui.book.read.page.drawReaderUnderlines
import io.wanjuan.app.ui.book.read.page.readerParagraphBreak
import io.wanjuan.app.ui.font.ReaderFontLibrary
import io.wanjuan.app.utils.getMeanColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// A large theme collection should not decode every full-resolution source concurrently.
private val previewDecoders = Semaphore(2)

/** The two sides of a comparison always use one snapshot, even while pagination is running. */
internal data class ReaderExcerpt(val heading: String, val body: String) {
    companion object {
        fun current(): ReaderExcerpt {
            val chapter = ReadBook.curTextChapter
            val page = chapter?.getPage(ReadBook.durPageIndex)
            val prose = buildString {
                page?.lines?.forEach { line ->
                    if (!line.isTitle && !line.isImage && !line.isHtml && length < 300) {
                        append(line.text)
                        if (line.isParagraphEnd) append('\n')
                    }
                }
            }.trim().take(300)
            return ReaderExcerpt(chapter?.title.orEmpty().ifBlank { "山中" },
                prose.ifBlank { "山光悦鸟性，潭影空人心。万籁此都寂，但余钟磬音。" })
        }
    }
}

// Resolve omitted theme sections exactly like applySection, without writing through ReadBookConfig.
internal fun ReadMenuThemeSuite.previewOver(current: ReadMenuThemeSuite): ReadMenuThemeSuite {
    val paper = if (includeBackground == false) current else this
    val type = if (includeTypography == false) current else this
    return type.copy(
        backgroundColor = paper.backgroundColor, textColor = paper.textColor,
        textAccent = paper.textAccent ?: current.textAccent,
        bgType = paper.bgType, bgValue = paper.bgValue, bgAlpha = paper.bgAlpha,
        bgBrightness = paper.bgBrightness, bgSaturation = paper.bgSaturation,
        paperInkStrength = paper.paperInkStrength,
        fullJustify = type.fullJustify ?: current.fullJustify,
        underlineMode = type.underlineMode ?: current.underlineMode
    )
}

internal class ReaderSampleView(
    context: Context,
    private val scope: CoroutineScope,
    private val excerpt: ReaderExcerpt,
    private val mode: Mode,
    initial: ReadMenuThemeSuite
) : View(context) {
    enum class Mode { Theme, Font, Paper }

    private var style = initial
    private var paper: Drawable? = null
    private var base = style.backgroundColor
    private var face: Typeface? = null
    private var job: Job? = null
    private var heading: StaticLayout? = null
    private var body: StaticLayout? = null
    private var leftInset = 0f
    private var topInset = 0f
    private var bodyTop = 0f
    private val density = resources.displayMetrics.density
    var onAvailability: ((Boolean) -> Unit)? = null

    init {
        background = ReaderUiStyle.rounded(context, base, 14)
        clipToOutline = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun bind(value: ReadMenuThemeSuite) {
        val old = style
        style = value
        if (old.bgValue != value.bgValue || old.bgType != value.bgType ||
            old.bgBrightness != value.bgBrightness || old.bgSaturation != value.bgSaturation ||
            old.textFont != value.textFont || old.systemTypeface != value.systemTypeface) {
            reload()
        } else {
            layoutText()
            invalidate()
        }
    }

    fun setEffects(alpha: Int, ink: Int, underline: Int) {
        style = style.copy(bgAlpha = alpha, paperInkStrength = ink, underlineMode = underline)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = reload()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (width > 0) reload()
    }

    override fun onDetachedFromWindow() {
        job?.cancel()
        super.onDetachedFromWindow()
    }

    private fun reload() {
        job?.cancel()
        if (!isAttachedToWindow || width <= 0 || height <= 0) return
        val snapshot = style
        val w = width
        val h = height
        face = null
        paper = null
        base = snapshot.backgroundColor
        layoutText()
        invalidate()
        job = scope.launch {
            val (font, drawable, mean) = previewDecoders.withPermit {
                withContext(Dispatchers.IO) { loadResources(snapshot, w, h) }
            }
            face = font
            base = mean
            paper = drawable.apply { setBounds(0, 0, w, h) }
            layoutText()
            invalidate()
            onAvailability?.invoke(font != null)
        }
    }

    private fun loadResources(snapshot: ReadMenuThemeSuite, w: Int, h: Int): Triple<Typeface?, Drawable, Int> {
        val path = snapshot.textFont.orEmpty()
        val typeface = if (path.isNotBlank()) runCatching {
            ReaderFontLibrary.typeface(context, path)
        }.getOrNull() else when (snapshot.systemTypeface) {
            1 -> Typeface.SERIF
            2 -> Typeface.MONOSPACE
            else -> Typeface.DEFAULT
        }
        val config = ReadBookConfig.Config(bgBrightness = snapshot.bgBrightness,
            bgSaturation = snapshot.bgSaturation)
        config.setCurBg(snapshot.bgType, snapshot.bgValue)
        val image = config.curBgDrawable(w, h)
        val color = when (image) {
            is BitmapDrawable -> image.bitmap.getMeanColor()
            is ColorDrawable -> image.color
            else -> snapshot.backgroundColor
        }
        return Triple(typeface, image, color)
    }

    private fun layoutText() {
        if (width <= 0) return
        val theme = mode == Mode.Theme
        val unit = if (theme) minOf(density, width / 344f) else density
        leftInset = unit * if (theme) style.paddingLeft.coerceIn(6, 100) else 13
        val right = unit * if (theme) style.paddingRight.coerceIn(6, 100) else 13
        val usable = (width - leftInset - right).toInt().coerceAtLeast(1)
        fun typeset(value: CharSequence, title: Boolean): StaticLayout {
            val size = if (title) style.textSize + style.titleSize else style.textSize
            val weight = BuiltInReadFonts.targetWeight(style.textWeight).coerceAtLeast(if (title) 700 else 300)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = this@ReaderSampleView.style.textColor
                textSize = unit * if (theme) size.coerceIn(5, 70) else size.coerceIn(15, 21)
                typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(face, weight, false)
                    else Typeface.create(face, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
                letterSpacing = this@ReaderSampleView.style.letterSpacing
            }
            val leading = (style.lineHeightPercent ?: style.lineSpacingExtra * 10) / 100f
            return StaticLayout.Builder.obtain(value, 0, value.length, paint, usable)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setLineSpacing(if (title) 0f else (paint.textSize * leading - paint.fontSpacing).coerceAtLeast(0f), 1f)
                .apply {
                    if (title && style.titleMode != 0) setAlignment(Layout.Alignment.ALIGN_CENTER)
                    if (!title && Build.VERSION.SDK_INT >= 26 && style.fullJustify == true) {
                        setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                    }
                }.build()
        }
        heading = if (theme && style.titleMode != 2) typeset(excerpt.heading, true) else null
        topInset = unit * if (theme) style.paddingTop + (if (heading == null) 0 else style.titleTopSpacing) else 12
        bodyTop = topInset + (heading?.let { it.height + unit * (style.titleBottomSpacing + 5) } ?: 0f)
        val indent = if (theme) style.paragraphIndent ?: "　　" else ""
        val text = SpannableStringBuilder()
        excerpt.body.lines().forEach { line ->
            if (text.isNotEmpty()) text.readerParagraphBreak(unit * style.textSize, style.paragraphSpacing)
            text.append(indent).append(line.trim())
        }
        body = typeset(text, false)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(base)
        paper?.apply {
            alpha = (style.bgAlpha.coerceIn(0, 100) * 255) / 100
            draw(canvas)
        }
        fun drawBlock(layout: StaticLayout, y: Float, title: Boolean) {
            val available = height - y - 4 * density
            if (available <= 0) return
            val last = layout.getLineForVertical(available.toInt())
            val bottom = if (layout.getLineBaseline(last) + layout.paint.descent() > available)
                layout.getLineTop(last).toFloat() else available
            val mark = canvas.save()
            canvas.translate(leftInset, y)
            canvas.clipRect(0f, 0f, layout.width.toFloat(), bottom)
            PaperInkHelper.drawTextBlock(canvas, layout.paint, style.paperInkStrength) { layout.draw(canvas) }
            if (!title) layout.drawReaderUnderlines(canvas, style.underlineMode ?: 0)
            canvas.restoreToCount(mark)
        }
        heading?.let { drawBlock(it, topInset, true) }
        body?.let { drawBlock(it, bodyTop, false) }
    }
}
