package io.wanjuan.app.ui.book.read.page

import android.graphics.Canvas
import android.graphics.Color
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

    fun draw(canvas: Canvas, current: TextPage, scrollOffset: Int): Boolean {
        if (current.isNativeEpubPage() || current.isMsgPage || current.doublePage || current.lines.isEmpty()) return false
        if (current !== page || offset != scrollOffset) {
            if (current.lines.any { it.isImage || it.isHtml || !it.onlyTextColumn }) return false
            page = current
            offset = scrollOffset
            val heading = StringBuilder()
            val content = StringBuilder()
            for (line in current.lines) {
                if (line.lineBottom + offset <= 0) continue
                if (line.isTitle) heading.append(line.text) else {
                    content.append(line.text)
                    if (line.isParagraphEnd) content.appendLine()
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
            it.draw(canvas)
            it.height + (ReadBookConfig.titleBottomSpacing + 10).dpToPx()
        } ?: 0
        body?.let {
            val space = bounds.height() - titleHeight
            if (space > 0) {
                val last = it.getLineForVertical(space)
                val bottom = if (it.getLineBottom(last) > space) it.getLineTop(last) else space
                canvas.translate(0f, titleHeight.toFloat())
                val clip = if (mask != null) space else bottom
                canvas.clipRect(0, 0, bounds.width(), clip)
                if (mask == null) it.draw(canvas) else {
                    val layer = canvas.saveLayer(0f, 0f, bounds.width().toFloat(), space.toFloat(), null)
                    it.draw(canvas)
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
