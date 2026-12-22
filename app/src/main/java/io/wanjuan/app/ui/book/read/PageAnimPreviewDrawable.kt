package io.wanjuan.app.ui.book.read

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import io.wanjuan.app.constant.PageAnim
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.utils.ColorUtils
import kotlin.math.min

internal class PageAnimPreviewDrawable(
    private val pageColor: Int,
    private val inkColor: Int,
    private val menuTextColor: Int,
    private val accentColor: Int,
    private val anim: Int?,
    private val selected: Boolean,
    private val selectedStrokeWidth: Float,
    private val defaultStrokeWidth: Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) {
            return
        }
        val radius = min(b.width(), b.height()) * 0.16f
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.adjustAlpha(menuTextColor, 0.045f)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (selected) selectedStrokeWidth else defaultStrokeWidth
        paint.color = if (selected) accentColor else ColorUtils.adjustAlpha(menuTextColor, 0.14f)
        canvas.drawRoundRect(rect, radius, radius, paint)

        when (anim) {
            null -> drawDefault(canvas, b)
            PageAnim.coverPageAnim -> drawCover(canvas, b)
            PageAnim.linkedCoverPageAnim -> drawLinkedCover(canvas, b)
            PageAnim.slidePageAnim -> drawSlide(canvas, b)
            PageAnim.fadePageAnim -> drawFade(canvas, b)
            PageAnim.simulationPageAnim -> drawSimulation(canvas, b)
            PageAnim.scrollPageAnim -> drawScroll(canvas, b)
            PageAnim.noAnim -> drawNone(canvas, b)
            else -> drawCover(canvas, b)
        }
    }

    private fun drawDefault(canvas: Canvas, b: android.graphics.Rect) {
        val page = pageRect(b, 0.25f, 0.18f, 0.78f, 0.82f)
        drawPage(canvas, page, selected)
        drawLines(canvas, page, 3)
        drawAccentDot(canvas, b.centerX().toFloat(), b.bottom - b.height() * 0.22f)
    }

    private fun drawCover(canvas: Canvas, b: android.graphics.Rect) {
        val back = pageRect(b, 0.18f, 0.20f, 0.70f, 0.82f)
        val front = pageRect(b, 0.34f, 0.16f, 0.86f, 0.78f)
        drawPage(canvas, back, false)
        drawPage(canvas, front, selected)
        drawLines(canvas, front, 3)
    }

    private fun drawLinkedCover(canvas: Canvas, b: android.graphics.Rect) {
        val left = pageRect(b, 0.14f, 0.18f, 0.56f, 0.82f)
        val right = pageRect(b, 0.44f, 0.18f, 0.86f, 0.82f)
        drawPage(canvas, left, false)
        drawPage(canvas, right, selected)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.72f)
        canvas.drawLine(right.left, right.top + 3f, right.left, right.bottom - 3f, paint)
        drawLines(canvas, right, 2)
    }

    private fun drawFade(canvas: Canvas, b: android.graphics.Rect) {
        val first = pageRect(b, 0.20f, 0.15f, 0.67f, 0.78f)
        val second = pageRect(b, 0.35f, 0.24f, 0.82f, 0.87f)
        drawPage(canvas, first, false)
        drawLines(canvas, first, 2)
        val layer = canvas.saveLayerAlpha(null, 190)
        drawPage(canvas, second, true)
        drawLines(canvas, second, 3)
        canvas.restoreToCount(layer)
    }

    private fun drawSlide(canvas: Canvas, b: android.graphics.Rect) {
        val first = pageRect(b, 0.10f, 0.22f, 0.48f, 0.80f)
        val second = pageRect(b, 0.54f, 0.18f, 0.92f, 0.76f)
        drawPage(canvas, first, false)
        drawPage(canvas, second, selected)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.82f)
        val y = b.centerY().toFloat()
        canvas.drawLine(first.right + 4f, y, second.left - 6f, y, paint)
        canvas.drawLine(second.left - 10f, y - 5f, second.left - 5f, y, paint)
        canvas.drawLine(second.left - 10f, y + 5f, second.left - 5f, y, paint)
    }

    private fun drawSimulation(canvas: Canvas, b: android.graphics.Rect) {
        val page = pageRect(b, 0.20f, 0.16f, 0.82f, 0.82f)
        drawPage(canvas, page, selected)
        drawLines(canvas, page, 2)
        path.reset()
        path.moveTo(page.right - page.width() * 0.30f, page.top)
        path.quadTo(page.right - 2f, page.top + 4f, page.right, page.top + page.height() * 0.34f)
        path.lineTo(page.right, page.top)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.32f)
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.68f)
        canvas.drawPath(path, paint)
    }

    private fun drawScroll(canvas: Canvas, b: android.graphics.Rect) {
        val strip = pageRect(b, 0.26f, 0.12f, 0.74f, 0.88f)
        drawPage(canvas, strip, selected)
        drawLines(canvas, strip, 4)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.82f)
        val x = strip.right + b.width() * 0.09f
        canvas.drawLine(x, strip.top + 6f, x, strip.bottom - 6f, paint)
        canvas.drawLine(x - 5f, strip.bottom - 12f, x, strip.bottom - 6f, paint)
        canvas.drawLine(x + 5f, strip.bottom - 12f, x, strip.bottom - 6f, paint)
    }

    private fun drawNone(canvas: Canvas, b: android.graphics.Rect) {
        val page = pageRect(b, 0.22f, 0.18f, 0.78f, 0.82f)
        drawPage(canvas, page, selected)
        drawLines(canvas, page, 3)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.78f)
        val left = page.left + page.width() * 0.28f
        val right = page.right - page.width() * 0.28f
        val y = page.bottom - page.height() * 0.18f
        canvas.drawLine(left, y, right, y, paint)
    }

    private fun pageRect(
        b: android.graphics.Rect,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): RectF {
        return RectF(
            b.left + b.width() * left,
            b.top + b.height() * top,
            b.left + b.width() * right,
            b.top + b.height() * bottom
        )
    }

    private fun drawPage(canvas: Canvas, page: RectF, highlighted: Boolean) {
        paint.style = Paint.Style.FILL
        paint.color = pageColor
        canvas.drawRoundRect(page, 7f, 7f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (highlighted) selectedStrokeWidth else defaultStrokeWidth
        paint.color = if (highlighted) {
            ColorUtils.adjustAlpha(accentColor, 0.78f)
        } else {
            ColorUtils.adjustAlpha(menuTextColor, 0.22f)
        }
        canvas.drawRoundRect(page, 7f, 7f, paint)
    }

    private fun drawLines(canvas: Canvas, page: RectF, count: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = ColorUtils.adjustAlpha(inkColor, 0.52f)
        val left = page.left + page.width() * 0.18f
        val right = page.right - page.width() * 0.18f
        val firstY = page.top + page.height() * 0.32f
        val gap = page.height() * 0.14f
        repeat(count) { index ->
            val y = firstY + gap * index
            canvas.drawLine(left, y, right - if (index == count - 1) page.width() * 0.16f else 0f, y, paint)
        }
    }

    private fun drawAccentDot(canvas: Canvas, x: Float, y: Float) {
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.adjustAlpha(accentColor, 0.86f)
        canvas.drawCircle(x, y, 3.5f, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
