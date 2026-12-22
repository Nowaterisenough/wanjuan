package io.wanjuan.app.ui.book

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import io.wanjuan.app.R
import io.wanjuan.app.utils.dpToPx

/** Reserve room for the chapter controls before sizing the track between the reader bars. */
internal inline fun constrainProgressMinimapPanel(
    root: View,
    menu: View,
    panel: View,
    controls: View,
    host: View,
    track: View,
    controlsWidth: Int,
    fallbackBottom: Int,
    railButtonsHeight: Int = 0,
    trackHeight: (Int) -> Int
): Boolean {
    val gap = 8.dpToPx()
    val location = IntArray(2)
    root.getLocationOnScreen(location)
    val rootY = location[1]
    val top = menu.findViewById<View>(R.id.title_bar_shell)
        ?.takeIf { it.isVisible && it.height > 0 }
        ?.let {
            it.getLocationOnScreen(location)
            location[1] - rootY + it.height
        } ?: 96.dpToPx()
    val bottom = menu.findViewById<View>(R.id.bottom_menu)
        ?.takeIf { it.isVisible && it.height > 0 }
        ?.let {
            it.getLocationOnScreen(location)
            location[1] - rootY
        } ?: (root.height - fallbackBottom)
    val topLimit = (top + gap).coerceIn(0, root.height)
    val bottomLimit = (bottom - gap).coerceIn(0, root.height)
    val controlsMargin = (controls.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
    controls.measure(
        View.MeasureSpec.makeMeasureSpec(controlsWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    val maxHeight = bottomLimit - topLimit - controlsMargin - controls.measuredHeight - railButtonsHeight
    if (maxHeight < 0 || (railButtonsHeight == 0 && maxHeight < 96.dpToPx())) return false
    val minimapHeight = if (maxHeight < 72.dpToPx()) 0 else trackHeight(maxHeight).coerceIn(0, maxHeight)
    host.updateLayoutParams<ViewGroup.LayoutParams> { height = minimapHeight }
    track.updateLayoutParams<ViewGroup.LayoutParams> { height = minimapHeight }
    panel.updateLayoutParams<FrameLayout.LayoutParams> {
        gravity = Gravity.END or Gravity.TOP
        topMargin = topLimit + (maxHeight - minimapHeight) / 2
        height = ViewGroup.LayoutParams.WRAP_CONTENT
    }
    return true
}
