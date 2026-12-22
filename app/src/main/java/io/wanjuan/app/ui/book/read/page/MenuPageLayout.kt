package io.wanjuan.app.ui.book.read.page

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.LineHeightSpan
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.ui.book.read.page.entities.TextPage
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.utils.dpToPx

/** Lay out the visible text in the space between menu controls without repaginating the book. */
internal class MenuPageLayout(private val bounds: Rect, fade: Boolean) {
    private val mask = if (fade && !AppConfig.isEInkMode) Paint().apply {
        shader = LinearGradient(0f, -36.dpToPx().toFloat(), 0f, 0f, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    } else null
    private var page: TextPage? = null
    private var offset = 0
    private var title: StaticLayout? = null
    private var body: StaticLayout? = null

    fun invalidateLayout() {
        page = null
        title = null
        body = null
    }

    // Native EPUB, illustrated pages and spreads retain the book's original composition.
    fun drawFixedPage(canvas: Canvas, width: Int, height: Int, drawContent: () -> Unit) {
        if (width <= 0 || height <= 0) return
        val scale = minOf(bounds.width().toFloat() / width, bounds.height().toFloat() / height, 1f)
        val saved = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.exactCenterX() - width * scale / 2, bounds.top.toFloat())
        canvas.scale(scale, scale)
        drawContent()
        canvas.restoreToCount(saved)
    }

    fun draw(canvas: Canvas, current: TextPage, scrollOffset: Int): Boolean {
        // Never fall back to the unbounded reader underneath the toolbar on compact screens.
        if (bounds.width() <= 80.dpToPx() || bounds.height() < ChapterProvider.contentPaint.textSize) return true
        if (current.isNativeEpubPage() || current.isMsgPage || current.doublePage || current.lines.isEmpty()) return false
        if (current !== page || offset != scrollOffset) {
            if (current.lines.any { it.isImage || it.isHtml || !it.onlyTextColumn }) return false
            page = current
            offset = scrollOffset
            val heading = StringBuilder()
            val content = SpannableStringBuilder()
            for (line in current.lines) {
                if (line.lineBottom + offset <= 0) continue
                if (line.isTitle) heading.append(line.text) else {
                    content.append(line.text)
                    if (line.isParagraphEnd) {
                        val start = content.length
                        content.append('\n')
                        val gap = (ChapterProvider.contentPaint.textSize * ReadBookConfig.paragraphSpacing / 10).toInt()
                        if (gap > 0) content.setSpan(LineHeightSpan { _, _, _, _, _, metrics ->
                            metrics.descent += gap
                            metrics.bottom += gap
                        }, start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
            title = layout(heading, ChapterProvider.titlePaint, 1f, heading = true)
            body = layout(content.trimEnd(), ChapterProvider.contentPaint, ChapterProvider.lineSpacingExtra)
        }
        if (title == null && body == null) return false
        val save = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        val titleHeight = title?.let {
            val space = ReadBookConfig.titleTopSpacing.dpToPx()
            if (space + it.height > bounds.height()) return@let 0
            canvas.translate(0f, space.toFloat())
            it.draw(canvas)
            canvas.translate(0f, -space.toFloat())
            space + it.height + (ReadBookConfig.titleBottomSpacing + 5).dpToPx()
        } ?: 0
        body?.let {
            val space = bounds.height() - titleHeight
            if (space > 0) {
                val last = it.getLineForVertical(space)
                val bottom = if (it.getLineBaseline(last) + it.paint.descent() > space) it.getLineTop(last) else space
                canvas.translate(0f, titleHeight.toFloat())
                val clip = if (mask != null) space else bottom
                canvas.clipRect(0, 0, bounds.width(), clip)
                if (mask == null) {
                    it.draw(canvas)
                    it.drawReaderUnderlines(canvas)
                } else {
                    val layer = canvas.saveLayer(0f, 0f, bounds.width().toFloat(), space.toFloat(), null)
                    it.draw(canvas)
                    it.drawReaderUnderlines(canvas)
                    canvas.translate(0f, space.toFloat())
                    canvas.drawRect(0f, -36.dpToPx().toFloat(), bounds.width().toFloat(), 0f, mask)
                    canvas.restoreToCount(layer)
                }
            }
        }
        canvas.restoreToCount(save)
        return true
    }

    private fun layout(text: CharSequence, paint: TextPaint, spacing: Float, heading: Boolean = false): StaticLayout? {
        if (text.isBlank()) return null
        val lineHeight = paint.textSize * spacing.coerceAtLeast(1f)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, bounds.width())
            .setIncludePad(false)
            .setLineSpacing((lineHeight - paint.fontSpacing).coerceAtLeast(0f), 1f)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .apply {
                if (heading && ReadBookConfig.isMiddleTitle) setAlignment(Layout.Alignment.ALIGN_CENTER)
                if (!heading && Build.VERSION.SDK_INT >= 26 && ReadBookConfig.textFullJustify) {
                    setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                }
            }
            .build()
    }
}

/** StaticLayout previews bypass TextLine's underline drawing. Keep the rule inside the line box. */
internal fun Layout.drawReaderUnderlines(canvas: Canvas) {
    val mode = ReadBookConfig.underlineMode
    if (mode == 0) return
    val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = paint.color
        if (mode == 2) pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }
    for (line in 0 until lineCount) {
        val y = minOf(getLineBottom(line) - 1f, getLineBaseline(line) + paint.descent() + 1.dpToPx())
        canvas.drawLine(getLineLeft(line), y, getLineRight(line), y, rule)
    }
}
