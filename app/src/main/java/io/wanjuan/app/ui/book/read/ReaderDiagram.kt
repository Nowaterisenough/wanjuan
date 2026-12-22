package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle.dp

internal val underlineLabels = listOf("关闭", "实线", "虚线")

/** Tiny typesetting samples. The accent marks the dimension changed by the adjacent control. */
internal enum class Diagram {
    Weight, Tracking, Leading, Indent, ParagraphGap, HorizontalInsets, VerticalInsets,
    TitleSize, TitleGap, Start, Justify, TitleStart, TitleCenter, TitleCustom, TitleHidden,
    Header, Footer, Underline, Pages, Landscape, Tablet, ChineseBreak, Bottom, SpecialStyle, Navigation, Cutout, SafeArea
}

internal class ReaderDiagram(
    context: Context,
    private val kind: Diagram,
    fraction: Float = 0f,
    selected: Boolean = true,
    width: Int = 30
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val palette = ReaderSheetStyle.textReader(context)
    private var opacity = 255
    private val accent = if (selected) palette.accentTextColor else palette.secondaryTextColor
    private val ink = if (AppConfig.isEInkMode) palette.textColor
        else ColorUtils.setAlphaComponent(palette.textColor, if (selected) 130 else 98)
    private val w = dp(context, width)
    private val h = dp(context, width * 2 / 3)
    var fraction = fraction
        set(value) {
            field = value
            invalidateSelf()
        }

    init { setBounds(0, 0, w, h) }

    override fun getIntrinsicWidth() = w
    override fun getIntrinsicHeight() = h
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun setAlpha(alpha: Int) {
        opacity = alpha
        invalidateSelf()
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) = with(canvas) {
        val saved = save()
        translate(bounds.left.toFloat(), bounds.top.toFloat())
        scale(bounds.width() / 36f, bounds.height() / 24f)
        val p = fraction.coerceIn(0f, 1f)
        fun bar(x: Float, y: Float, end: Float, color: Int = ink, height: Float = 2.2f) {
            paint.color = color
            paint.alpha = paint.alpha * opacity / 255
            drawRoundRect(x, y - height / 2, end, y + height / 2, 1f, 1f, paint)
        }
        fun type(text: String, x: Float, y: Float, size: Float, color: Int = accent) {
            paint.textSize = size
            paint.color = color
            paint.alpha = paint.alpha * opacity / 255
            drawText(text, x, y, paint)
        }
        when (kind) {
            Diagram.Weight -> {
                paint.style = Paint.Style.FILL_AND_STROKE
                paint.strokeWidth = p * 1.5f
                type("字", 7f, 19.5f, 21f)
                paint.style = Paint.Style.FILL
            }
            Diagram.Tracking -> {
                val gap = 1f + p * 4
                type("山", 5 - gap, 17f, 13f, ink)
                type("水", 18 + gap, 17f, 13f, ink)
                bar(17f, 6f, 19f, accent, 13f)
            }
            Diagram.Leading -> {
                val gap = 4f + 5.5f * p
                bar(3f, 12f - gap, 33f)
                bar(3f, 12f, 33f, accent)
                bar(3f, 12f + gap, 33f)
            }
            Diagram.Indent -> {
                val x = 3 + 22 * p
                if (x > 4f) bar(2f, 4f, x - 1, accent)
                bar(x, 4f, 34f)
                bar(2f, 12f, 34f)
                bar(2f, 20f, 25f)
            }
            Diagram.ParagraphGap -> {
                val gap = 2.5f + p * 3.5f
                bar(2f, 7f - gap, 34f)
                bar(2f, 12f - gap, 21f)
                bar(8f, 12f + gap, 34f)
                bar(2f, 17f + gap, 34f)
                bar(29f, 12f, 31f, accent, gap * 2 - 1)
            }
            Diagram.HorizontalInsets -> {
                val x = 2f + p * 8
                bar(x, 12f, x + 2, accent, 22f)
                bar(32 - x, 12f, 34 - x, accent, 22f)
                repeat(3) { bar(x + 5, 6f + it * 6, 29 - x) }
            }
            Diagram.VerticalInsets -> {
                val y = 2f + p * 4
                bar(2f, y, 34f, accent)
                bar(2f, 24 - y, 34f, accent)
                bar(6f, 9f + p, 30f)
                bar(6f, 15f - p, 30f)
            }
            Diagram.TitleSize, Diagram.TitleGap -> {
                val size = if (kind == Diagram.TitleSize) 3f + 6 * p else 4f
                val y = if (kind == Diagram.TitleGap) 9f + 7 * p else 15f
                bar(2f, 1 + size / 2, 12 + 2 * size, accent, size)
                bar(2f, y, 34f)
                bar(2f, y + 5f, 24f)
            }
            Diagram.Start, Diagram.Justify -> {
                bar(2f, 3f, 34f, accent)
                bar(2f, 9f, if (kind == Diagram.Start) 26f else 34f, accent)
                bar(2f, 15f, if (kind == Diagram.Start) 31f else 34f, accent)
                bar(2f, 21f, 20f)
            }
            Diagram.TitleStart, Diagram.TitleCenter, Diagram.TitleCustom, Diagram.TitleHidden -> {
                when (kind) {
                    Diagram.TitleStart -> bar(2f, 4f, 19f, accent, 4f)
                    Diagram.TitleCenter -> bar(9f, 4f, 27f, accent, 4f)
                    Diagram.TitleCustom -> {
                        bar(2f, 4f, 7f, accent, 1.4f)
                        bar(11f, 4f, 25f, accent, 5f)
                        bar(29f, 4f, 34f, accent, 1.4f)
                    }
                    else -> bar(2f, 4f, 34f)
                }
                bar(2f, 12f, 34f)
                bar(2f, 19f, 25f)
            }
            Diagram.Header, Diagram.Footer -> {
                if (kind == Diagram.Footer) { translate(0f, 24f); scale(1f, -1f) }
                when {
                    p == 0f -> repeat(5) { bar(2f + it * 7, 3f, 6f + it * 7, accent) }
                    p < 1f -> bar(2f, 3f, 34f, accent, 3f)
                }
                repeat(3) { bar(2f, 10f + it * 5, 34f) }
            }
            Diagram.Underline -> {
                type("正文", 4f, 15f, 14f, ink)
                if (p == 1f) repeat(5) { bar(4f + it * 6, 20f, 8f + it * 6, accent, 1.5f) }
                else if (p > 0f) bar(4f, 20f, 32f, accent, 1.5f)
            }
            Diagram.Pages -> {
                val spread = p > 0f
                if (spread) bar(17.3f, 12f, 18.7f, accent, 22f)
                repeat(4) {
                    val y = 4.5f + it * 5
                    bar(2f, y, if (spread) 14f else 34f, if (it == 0) accent else ink)
                    if (spread) bar(22f, y, 34f, if (it == 0) accent else ink)
                }
            }
            Diagram.Landscape, Diagram.Tablet -> {
                val inset = if (kind == Diagram.Landscape) 4f else 1f
                paint.color = accent
                paint.alpha = paint.alpha * opacity / 255
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.6f
                drawRoundRect(2f, inset, 34f, 24 - inset, 3f, 3f, paint)
                paint.style = Paint.Style.FILL
                bar(17.2f, 12f, 18.8f, accent, 20 - 2 * inset)
                repeat(3) {
                    bar(6f, 8f + it * 4, 14f)
                    bar(22f, 8f + it * 4, 30f)
                }
            }
            Diagram.ChineseBreak -> {
                type("山水", 2f, 12f, 12f, ink)
                type("。", if (p > 0f) 26f else 2f, if (p > 0f) 12f else 22f, 14f)
                bar(if (p > 0f) 2f else 12f, 20f, 32f)
            }
            Diagram.Bottom -> {
                repeat(3) { bar(2f, 3f + it * (4f + p * 3), 34f) }
                bar(2f, 22f, 34f, accent)
            }
            Diagram.SpecialStyle -> {
                bar(2f, 4f, 34f)
                if (p > 0f) bar(2f, 15f, 5f, accent, 13f)
                bar(2f + 7 * p, 12f, 34f)
                bar(2f + 7 * p, 19f, 25f)
            }
            Diagram.Navigation -> {
                repeat(3) { bar(3f, 4f + it * (5 + 3 * p), 33f) }
                if (p == 0f) bar(10f, 21f, 26f, accent, 3f)
            }
            Diagram.Cutout, Diagram.SafeArea -> {
                bar(13f, 3f, 23f, accent, 6f)
                if ((kind == Diagram.Cutout) == (p > 0f)) {
                    bar(2f, 4f, 10f)
                    bar(26f, 4f, 34f)
                }
                bar(2f, 12f, 34f)
                bar(2f, 19f, 26f)
            }
        }
        restoreToCount(saved)
    }
}

internal fun LinearLayout.illustrate(kinds: List<Diagram>, selected: Int) {
    kinds.forEachIndexed { i, kind ->
        val sample = ReaderDiagram(context, kind, i.toFloat() / kinds.lastIndex.coerceAtLeast(1), i == selected, 33)
        (getChildAt(i) as TextView).apply {
            compoundDrawablePadding = dp(context, 3)
            minHeight = dp(context, 53)
            setCompoundDrawablesRelative(null, sample, null, null)
        }
    }
}
