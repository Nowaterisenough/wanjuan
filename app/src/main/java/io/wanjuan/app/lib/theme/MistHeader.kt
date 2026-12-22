package io.wanjuan.app.lib.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.utils.dpToPx

/** Keep the lake on the right, with a quiet area behind titles on compact screens. */
private class MistHeader(context: Context, private val heightDp: Int) : LayerDrawable(
    arrayOf<Drawable>(
        ContextCompat.getDrawable(context, R.drawable.wanjuan_mist)!!.mutate().apply {
            alpha = if (heightDp <= 240) 135 else 255
        },
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(
            ColorUtils.setAlphaComponent(context.backgroundColor, 64),
            ColorUtils.setAlphaComponent(context.backgroundColor, 166),
            ColorUtils.setAlphaComponent(context.backgroundColor, 143),
            ColorUtils.setAlphaComponent(context.backgroundColor, 42)
        )),
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
            context.backgroundColor, context.backgroundColor, Color.TRANSPARENT,
            Color.TRANSPARENT, Color.TRANSPARENT, Color.TRANSPARENT,
            Color.TRANSPARENT, Color.TRANSPARENT, context.backgroundColor
        ))
    )
) {
    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val height = minOf(heightDp.dpToPx(), bounds.height())
        val width = maxOf(bounds.width(), (height * 2.25f).toInt())
        val left = ((bounds.width() - width) * .64f).toInt()
        getDrawable(0).setBounds(left, height / 8, left + width, height)
        getDrawable(1).setBounds(0, 0, bounds.width(), height)
        getDrawable(2).setBounds(0, 0, bounds.width(), height)
    }

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipRect(bounds)
        super.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun getIntrinsicHeight() = -1
    override fun getIntrinsicWidth() = -1
}

fun View.applyMistHeader(heightDp: Int = 218) {
    if (AppConfig.isEInkMode || AppConfig.isNightTheme || ThemeConfig.hasUsableBgImage(context)) return
    background = MistHeader(context, heightDp)
}
