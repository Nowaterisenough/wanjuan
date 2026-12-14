package io.wanjuan.app.ui.main.explore

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R

/** A single static drawing keeps the loading layout aligned with both discovery layouts. */
class DiscoverBookPlaceholders @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    var columns = 1
        set(value) {
            field = value.coerceAtLeast(1)
            invalidate()
        }
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.primaryText), 18)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.scale(density, density)
        val w = width / density
        val h = height / density
        val cell = w / columns
        var y = 12f
        if (columns == 1) {
            while (y < h) {
                canvas.drawRoundRect(0f, y, 72f, y + 104f, 7f, 7f, paint)
                for (i in 0..2) {
                    val top = y + 8f + 31f * i
                    val right = 86f + (w - 86f) * when (i) {
                        0 -> .76f
                        1 -> .35f
                        else -> .57f
                    }
                    canvas.drawRoundRect(86f, top, right, top + if (i == 0) 14f else 10f, 4f, 4f, paint)
                }
                y += 132f
            }
        } else {
            val cover = (cell - 14f).coerceAtLeast(1f) * 1.42f
            while (y < h) {
                repeat(columns) { i ->
                    val left = cell * i + 7f
                    canvas.drawRoundRect(left, y, left + cell - 14f, y + cover, 6f, 6f, paint)
                    canvas.drawRoundRect(left, y + cover + 10f, left + cell * .65f, y + cover + 21f, 4f, 4f, paint)
                }
                y += cover + 48f
            }
        }
        canvas.restore()
    }
}
