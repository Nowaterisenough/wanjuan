package io.wanjuan.app.lib.theme

import android.animation.AnimatorInflater
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

/** Translucent controls over artwork, with an opaque ink-screen fallback. */
object GlassStyle {
    fun surface(context: Context, radius: Int = 24, tint: Int = context.getCompatColor(R.color.background_card)): GradientDrawable {
        val night = AppConfig.isNightTheme
        val ink = AppConfig.isEInkMode
        val shine = ColorUtils.blendARGB(tint, Color.WHITE, if (night) .08f else .25f)
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
            ColorUtils.setAlphaComponent(shine, if (ink) 255 else 242),
            ColorUtils.setAlphaComponent(tint, if (ink) 255 else 207)
        )).apply {
            cornerRadius = UiCorner.scaledDp(radius.toFloat())
            setStroke(1.dpToPx(), if (ink) Color.GRAY else ColorUtils.setAlphaComponent(Color.WHITE, if (night) 48 else 185))
        }
    }

    fun control(view: View, radius: Int = 24) = with(view) {
        val accent = WindowStyle.accent(context)
        background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 52)),
            surface(context, radius), null)
        elevation = if (AppConfig.isEInkMode) 0f else 2f.dpToPx()
        pressFeedback(this)
    }

    fun pressFeedback(view: View) {
        if (!AppConfig.isEInkMode) {
            view.stateListAnimator = AnimatorInflater.loadStateListAnimator(view.context, R.animator.press_glass)
        }
    }
}
