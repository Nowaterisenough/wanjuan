package io.wanjuan.app.ui.book.read

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.view.ViewGroup
import android.widget.TextView
import io.wanjuan.app.ui.book.ProgressMinimapStyle
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.utils.ColorUtils

fun ViewGroup.applyMinimapChapterNavigationStyle(label: TextView, textReader: Boolean = false, current: Boolean = false) {
    val colors = if (textReader) ReaderSheetStyle.textReader(context) else ReaderSheetStyle.resolve(context)
    val disabled = intArrayOf(-android.R.attr.state_enabled)
    val pressed = intArrayOf(android.R.attr.state_pressed)
    val focused = intArrayOf(android.R.attr.state_focused)
    val normal = intArrayOf()
    fun normalSurface() = if (textReader) {
        ProgressMinimapStyle.surfaceDrawable(Color.TRANSPARENT, Color.TRANSPARENT)
    } else ProgressMinimapStyle.surfaceDrawable(colors.surface, colors.stroke)
    fun selectedSurface(pressed: Boolean = false) = ProgressMinimapStyle.surfaceDrawable(
        if (pressed) ColorUtils.darkenColor(colors.panelStrong) else colors.panelStrong, colors.accentColor
    )

    // Native pressed state handles dragging out, cancellation and disabled buttons without scaling.
    background = StateListDrawable().apply {
        addState(disabled, normalSurface())
        addState(pressed, selectedSurface(pressed = true))
        addState(focused, selectedSurface())
        addState(normal, if (current && !textReader) selectedSurface() else normalSurface())
    }
    elevation = 0f
    label.isDuplicateParentStateEnabled = true
    label.setTextColor(ColorStateList(
        arrayOf(disabled, pressed, focused, normal),
        intArrayOf(colors.secondaryTextColor, colors.selectedTextColor, colors.selectedTextColor,
            when {
                current && textReader -> colors.accentTextColor
                current -> colors.selectedTextColor
                else -> colors.textColor
            })
    ))
}
