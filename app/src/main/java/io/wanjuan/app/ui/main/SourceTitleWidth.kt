package io.wanjuan.app.ui.main

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.utils.dpToPx

internal fun TextView.updateSourceTitleWidth(row: ViewGroup, vararg actions: View) {
    if (row.width <= 0) return
    val visible = actions.filter { it.isVisible }
    val buttons = visible.sumOf { it.measuredWidth.takeIf { width -> width > 0 } ?: it.layoutParams.width }
    val gap = resources.getDimensionPixelSize(R.dimen.main_top_action_button_gap)
    val heading = row.getChildAt(0)
    val titleWidth = heading.measuredWidth
    heading.isVisible = row.width - buttons - titleWidth >= 134.dpToPx()
    val titleSpace = if (heading.isVisible) titleWidth + 10.dpToPx() else 0
    val spacing = titleSpace + 40.dpToPx() + (visible.size - 1).coerceAtLeast(0) * gap
    val limit = (row.width - buttons - spacing).coerceIn(36.dpToPx(), 190.dpToPx())
    if (maxWidth != limit) maxWidth = limit
}
