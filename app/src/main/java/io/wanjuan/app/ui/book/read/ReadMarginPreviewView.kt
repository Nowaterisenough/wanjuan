package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import kotlin.math.min

/** A scaled page, with the edited line or title highlighted in the reading accent. */
class ReadMarginPreviewView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Mode { Body, Title, Header, Footer }
    internal enum class Edge { Top, Bottom, Left, Right, Size }

    private var focus: Edge? = null
    private val clearFocus = Runnable { focus = null; invalidate() }

    internal fun highlight(edge: Edge) {
        focus = edge
        removeCallbacks(clearFocus)
        postDelayed(clearFocus, 650L)
        invalidate()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var mode = Mode.Body
    private val margins = floatArrayOf(0f, 0f, 0f, 0f)
    private var titleSize = 0
    private var titleMode = 0
    private var divider = false
    private var slots = emptyList<Int>()

    fun update(
        mode: Mode, top: Int, bottom: Int, left: Int, right: Int,
        titleSize: Int, titleMode: Int, divider: Boolean, slots: List<Int>
    ) {
        if (mode != this.mode) focus = null
        this.mode = mode
        margins[0] = top.toFloat()
        margins[1] = bottom.toFloat()
        margins[2] = left.toFloat()
        margins[3] = right.toFloat()
        this.titleSize = titleSize
        this.titleMode = titleMode
        this.divider = divider
        this.slots = slots
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = min(width.toFloat(), height * .75f)
        if (w <= 0f) return
        val scale = w / 84f
        canvas.save()
        canvas.translate((width - w) / 2, (height - scale * 112f) / 2)
        canvas.scale(scale, scale)
        val palette = ReaderSheetStyle.textReader(context)
        fun bar(x: Float, y: Float, length: Float, h: Float, color: Int, radius: Float = h / 2) {
            paint.color = color
            rect.set(x, y, x + length, y + h)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
        bar(0f, 0f, 84f, 112f, palette.stroke, 7f)
        bar(1f, 1f, 82f, 110f, palette.surface, 6f)
        val accent = palette.accentTextColor
        val ink = ColorUtils.setAlphaComponent(palette.textColor, 81)
        val left = 7f + margins[2].coerceIn(0f, 100f) * .16f
        val right = 77f - margins[3].coerceIn(0f, 100f) * .16f
        var y = 9f
        var end = 103f
        var topGuide = y
        var bottomGuide = end
        when (mode) {
            Mode.Body -> {
                y += margins[0] * .16f
                end -= margins[1] * .16f
                topGuide = y
                bottomGuide = end
                bar(left, y, right - left, end - y, ColorUtils.setAlphaComponent(accent, 17), 3f)
                val guide = ColorUtils.setAlphaComponent(accent, 192)
                bar(left - 2, y, 1.6f, end - y, guide)
                bar(right + .4f, y, 1.6f, end - y, guide)
                bar(left, y - 2.4f, right - left, 1.5f, guide)
                bar(left, end + .9f, right - left, 1.5f, guide)
            }
            Mode.Title -> if (titleMode != 2) {
                val size = (4f + (titleSize + ReadBookConfig.textSize - 20) * .18f).coerceIn(3f, 12f)
                val length = (size * 6).coerceIn(18f, right - left)
                y += margins[0] * .16f
                val start = if (titleMode == 0) left else (left + right - length) / 2
                topGuide = y
                if (titleMode == 0 || titleMode == 1) {
                    bar(start, y, length, size, accent)
                } else {
                    bar(start, y + size / 2, length, 1f, accent)
                    bar(start + length / 5, y, length * .6f, size, accent)
                }
                if (focus == Edge.Size) bar(start - 2, y - 2, length + 4, size + 4,
                    ColorUtils.setAlphaComponent(accent, 50), 2f)
                y += size + 8f + margins[1] * .16f
                bottomGuide = y - 3
            }
            Mode.Header, Mode.Footer -> {
                val header = mode == Mode.Header
                val lineY = if (header) 8f + margins[0] * .15f else 101f - margins[1] * .15f
                val gap = 7f + (if (header) margins[1] else margins[0]) * .15f
                val ruleY = if (header) lineY + 3 + gap else lineY - gap
                val enabled = if (header) ReadTipConfig.headerVisible else ReadTipConfig.footerVisible
                topGuide = if (header) lineY - 4 else ruleY
                bottomGuide = if (header) ruleY else lineY + 6
                if (enabled) {
                    bar(left - 3, lineY - 4, right - left + 6, 12f,
                        ColorUtils.setAlphaComponent(accent, 28), 3f)
                    if (divider) bar(left, ruleY, right - left, 1f, accent)
                    val detailed = w >= resources.displayMetrics.density * 65
                    slots.forEachIndexed { index, type ->
                        if (type == ReadTipConfig.none) return@forEachIndexed
                        val center = when (index) {
                            0 -> left + 6
                            1 -> (left + right) / 2
                            else -> right - 6
                        }
                        if (detailed) drawTip(canvas, type, center, lineY + 2f, (right - left) / 3, accent)
                        else bar(center - 5, lineY, 10f, 5f, accent)
                    }
                    if (header) y = ruleY + 6 else end = ruleY - 5
                } else {
                    repeat(5) { bar(11f + it * 13, if (header) 5f else 106f, 9f, 1.5f, ink) }
                }
            }
        }
        val body = mode == Mode.Body
        val x = if (body) left else 9f
        val length = if (body) right - left else 66f
        val paragraphIndent = (ReadBookConfig.paragraphIndentSize * 3f).coerceAtMost(length * .45f)
        val leading = (ReadBookConfig.lineHeightPercent * .04f).coerceIn(4f, 14f)
        val spacing = (ReadBookConfig.paragraphSpacing * .5f).coerceAtMost(16f)
        val justify = ReadBookConfig.textFullJustify
        var line = 0
        while (y <= end - 2f) {
            val indent = if (line % 6 == 0) paragraphIndent else 0f
            val tail = if (line % 6 == 5 || y > end - 9f) length * .35f else if (justify) 0f else (line % 3) * 3f
            bar(x + indent, y, length - indent - tail, 2.2f, ink)
            y += leading + if (line % 6 == 5) spacing else 0f
            line++
        }
        val marker = (topGuide + bottomGuide) / 2
        when (focus) {
            Edge.Top -> bar(left, topGuide - 1, right - left, 3f, accent)
            Edge.Bottom -> bar(left, bottomGuide - 1, right - left, 3f, accent)
            Edge.Left -> bar(left - 2f, marker - 9, 3f, 18f, accent)
            Edge.Right -> bar(right - 1f, marker - 9, 3f, 18f, accent)
            else -> Unit
        }
        canvas.restore()
    }

    private fun drawTip(canvas: Canvas, type: Int, x: Float, y: Float, width: Float, color: Int) {
        val sample = tipSample(type)
        paint.color = color
        if (type == ReadTipConfig.battery) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRoundRect(x - 5, y - 3, x + 4, y + 3, 1f, 1f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawRect(x - 4, y - 2, x + 2, y + 2, paint)
            canvas.drawRect(x + 5, y - 1, x + 6, y + 1, paint)
        } else {
            paint.textSize = 7.5f
            val measured = paint.measureText(sample)
            if (measured > width) paint.textSize *= width / measured
            canvas.drawText(sample, x - paint.measureText(sample) / 2, y - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }
}

internal fun tipSample(type: Int) = when (type) {
    ReadTipConfig.bookName -> "书名"
    ReadTipConfig.chapterTitle -> "章节"
    ReadTipConfig.time -> "9:41"
    ReadTipConfig.batteryPercentage -> "80%"
    ReadTipConfig.page -> "3/8"
    ReadTipConfig.totalProgress -> "32%"
    ReadTipConfig.totalProgress1 -> "5/16"
    ReadTipConfig.pageAndTotal -> "3/8 32%"
    ReadTipConfig.timeBattery -> "9:41 ▰"
    ReadTipConfig.timeBatteryPercentage -> "9:41 80%"
    else -> ""
}
