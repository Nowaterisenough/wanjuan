package io.wanjuan.app.lib.theme.view

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatRadioButton
import androidx.appcompat.widget.TooltipCompat
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.uiTypeface
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

class ThemeRadioNoButton(context: Context, attrs: AttributeSet?) : AppCompatRadioButton(context, attrs) {
    init {
        if (!isInEditMode) {
            val accent = WindowStyle.accent(context)
            val checked = intArrayOf(android.R.attr.state_checked)
            val radius = UiCorner.actionRadius(context)
            val pressed = UiCorner.opaqueRounded(ColorUtils.setAlphaComponent(accent, 26), radius)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), pressed)
                addState(checked, UiCorner.opaqueRounded(context.getCompatColor(R.color.background_card), radius))
                addState(intArrayOf(), UiCorner.opaqueRounded(Color.TRANSPARENT, radius))
            }
            setTextColor(ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(
                accent, context.getCompatColor(R.color.secondaryText)
            )))
            typeface = context.uiTypeface()
            minimumHeight = 40.dpToPx()
            textSize = 14f
            TooltipCompat.setTooltipText(this, text)
        }
    }
}
