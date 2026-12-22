package io.wanjuan.app.lib.theme

import android.animation.AnimatorInflater
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

/** Translucent controls over artwork, with an opaque ink-screen fallback. */
object GlassStyle {
    fun surface(context: Context, radius: Int = 24, tint: Int = context.getCompatColor(R.color.background_card)): GradientDrawable {
        val night = ColorUtils.calculateLuminance(tint) < .4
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

    fun toolbarButtons(toolbar: Toolbar, dark: Boolean = false, tint: Int? = null) {
        if (AppConfig.isEInkMode) return
        toolbar.setPaddingRelative(16.dpToPx(), 0, 16.dpToPx(), 0)
        toolbar.setContentInsetsRelative(0, 0)
        toolbar.titleMarginStart = if (toolbar.navigationIcon == null) 4.dpToPx() else 14.dpToPx()
        toolbar.post {
            toolbar.children.filter { it is ImageButton || it is ActionMenuView }.forEach { button ->
                val diameter = 44.dpToPx()
                button.minimumWidth = diameter
                val params = button.layoutParams
                params.height = diameter
                if (button is ImageButton) {
                    params.width = diameter
                    button.scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                    button.setPadding(0, 0, 0, 0)
                }
                button.layoutParams = params
                button.background = when {
                    tint != null -> surface(toolbar.context, 24, tint)
                    dark -> surface(toolbar.context, 24, 0xff25363c.toInt()).apply { alpha = 210 }
                    else -> surface(toolbar.context)
                }
                button.elevation = 2f.dpToPx()
            }
        }
    }

    fun pressFeedback(view: View) {
        if (!AppConfig.isEInkMode) {
            view.stateListAnimator = AnimatorInflater.loadStateListAnimator(view.context, R.animator.press_glass)
        }
    }
}
