package io.wanjuan.app.ui.book

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.utils.dpToPx

/** Shared chrome for text and image chapter previews; each view owns its progress mapping. */
class ProgressMinimapStyle(private val context: Context, private val textReader: Boolean = false) {
    companion object {
        private val surfaceRadius = 8f.dpToPx()

        fun surfaceDrawable(fillColor: Int, strokeColor: Int) = GradientDrawable().apply {
            cornerRadius = surfaceRadius
            setColor(fillColor)
            setStroke(1.dpToPx(), strokeColor)
        }
    }

    private fun colors() = if (textReader) ReaderSheetStyle.textReader(context) else ReaderSheetStyle.manga(context)

    var palette = colors()
        private set
    val horizontalInset = if (textReader) 3f.dpToPx() else 4f.dpToPx()
    fun thumbHeight(trackHeight: Float, pageCount: Int): Float {
        if (pageCount <= 0 || trackHeight <= 0f) return trackHeight.coerceAtLeast(0f)
        return (trackHeight / pageCount)
            .coerceAtLeast(context.resources.getDimension(R.dimen.reader_minimap_thumb_min_height))
            .coerceAtMost(trackHeight)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun refreshPalette() {
        palette = colors()
    }

    fun drawTrack(canvas: Canvas, bounds: RectF) {
        fill.color = palette.surface
        outline.color = palette.stroke
        outline.strokeWidth = 1f.dpToPx()
        val radius = if (textReader) 9f.dpToPx() else surfaceRadius
        canvas.drawRoundRect(bounds, radius, radius, fill)
        canvas.drawRoundRect(bounds, radius, radius, outline)
    }

    fun drawThumb(canvas: Canvas, bounds: RectF, pressed: Boolean) {
        val accent = if (textReader) palette.accentTextColor else palette.accentColor
        val alpha = if (textReader) (if (pressed) 54 else 30) else (if (pressed) 48 else 24)
        fill.color = ColorUtils.setAlphaComponent(accent, alpha)
        outline.color = accent
        outline.strokeWidth = (if (textReader) 1f else 1.4f).dpToPx()
        val radius = (if (textReader) 6f else 4f).dpToPx()
        canvas.drawRoundRect(bounds, radius, radius, fill)
        canvas.drawRoundRect(bounds, radius, radius, outline)
        val half = minOf(bounds.width() / 4, 10f.dpToPx())
        val y = if (textReader) bounds.centerY() else bounds.bottom - 7f.dpToPx()
        if (bounds.height() > 18f.dpToPx()) {
            fill.color = if (textReader) accent else android.graphics.Color.WHITE
            canvas.drawRoundRect(bounds.centerX() - half, y - 1.5f.dpToPx(),
                bounds.centerX() + half, y + 1.5f.dpToPx(), 2f.dpToPx(), 2f.dpToPx(), fill)
        }
    }
}
