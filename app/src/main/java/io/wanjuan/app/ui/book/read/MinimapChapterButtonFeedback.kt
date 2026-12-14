package io.wanjuan.app.ui.book.read

import android.content.res.ColorStateList
import android.graphics.drawable.StateListDrawable
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.ui.book.ProgressMinimapStyle
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle

fun ViewGroup.applyMinimapChapterNavigationStyle(label: TextView, textReader: Boolean = false, current: Boolean = false) {
    val colors = if (textReader) ReaderSheetStyle.textReader(context) else ReaderSheetStyle.resolve(context)
    val disabled = intArrayOf(-android.R.attr.state_enabled)
    val pressed = intArrayOf(android.R.attr.state_pressed)
    val focused = intArrayOf(android.R.attr.state_focused)
    val normal = intArrayOf()
    val base = if (current) colors.panelStrong else colors.surface
    fun surface(active: Boolean) = ProgressMinimapStyle.surfaceDrawable(
        if (active) ColorUtils.blendARGB(base, colors.accentColor, .16f) else base,
        when {
            active -> colors.accentColor
            current -> ColorUtils.blendARGB(base, colors.accentTextColor, .2f)
            else -> colors.stroke
        }
    )

    // Native pressed state handles dragging out, cancellation and disabled buttons without scaling.
    background = StateListDrawable().apply {
        addState(disabled, surface(false))
        addState(pressed, surface(true))
        addState(focused, surface(true))
        addState(normal, surface(false))
    }
    elevation = 0f
    label.isDuplicateParentStateEnabled = true
    label.setTextColor(ColorStateList(
        arrayOf(disabled, pressed, focused, normal),
        intArrayOf(colors.secondaryTextColor, colors.accentTextColor, colors.accentTextColor,
            if (current) colors.accentTextColor else colors.textColor)
    ))
}
