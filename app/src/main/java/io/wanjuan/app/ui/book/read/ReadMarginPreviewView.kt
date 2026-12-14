package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import kotlin.math.min

/** A scaled page, with the edited line or title highlighted in the reading accent. */
class ReadMarginPreviewView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Mode { Body, Title, Header, Footer }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var mode = Mode.Body
    private val margins = floatArrayOf(0f, 0f, 0f, 0f)
    private var titleSize = 0
    private var titleMode = 0
    private var divider = false
    private var slots = emptyList<Boolean>()

    fun update(
        mode: Mode, top: Int, bottom: Int, left: Int, right: Int,
        titleSize: Int, titleMode: Int, divider: Boolean, slots: List<Boolean>
    ) {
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
        val ink = ColorUtils.setAlphaComponent(palette.textColor, 55)
        val left = 7f + margins[2] * .16f
        val right = 77f - margins[3] * .16f
        var y = 9f
        var end = 103f
        when (mode) {
            Mode.Body -> {
                y += margins[0] * .16f
                end -= margins[1] * .16f
                bar(left, y, right - left, end - y, ColorUtils.setAlphaComponent(accent, 16), 3f)
            }
            Mode.Title -> if (titleMode != 2) {
                val size = 4f + titleSize * .18f
                val length = 31f + titleSize * .78f
                y += margins[0] * .16f
                bar(if (titleMode == 0) left else (84f - length) / 2, y, length, size, accent)
                y += size + 8f + margins[1] * .16f
            }
            Mode.Header, Mode.Footer -> {
                val header = mode == Mode.Header
                val lineY = if (header) 8f + margins[0] * .15f else 101f - margins[1] * .15f
                val gap = 7f + (if (header) margins[1] else margins[0]) * .15f
                val ruleY = if (header) lineY + 3 + gap else lineY - gap
                if (divider) bar(left, ruleY, right - left, 1f, accent)
                val positions = listOf(left, (left + right) / 2 - 5f, right - 10f)
                slots.forEachIndexed { index, visible ->
                    if (visible) bar(positions[index], lineY, 10f, 3.5f, accent)
                }
                if (header) y = ruleY + 6 else end = ruleY - 5
            }
        }
        val body = mode == Mode.Body
        val x = if (body) left else 9f
        val length = if (body) right - left else 66f
        var line = 0
        while (y <= end - 2f) {
            val indent = if (line % 6 == 0) 8f else 0f
            val tail = if (line % 6 == 5 || y > end - 9f) length * .35f else 0f
            bar(x + indent, y, length - indent - tail, 2.2f, ink)
            y += 7.5f
            line++
        }
        canvas.restore()
    }
}
