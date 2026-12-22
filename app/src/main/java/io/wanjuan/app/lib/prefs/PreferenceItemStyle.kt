package io.wanjuan.app.lib.prefs

import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.UiCorner
import kotlin.math.roundToInt
import androidx.preference.Preference as AndroidPreference
import androidx.preference.PreferenceCategory as AndroidPreferenceCategory

object PreferenceItemStyle {

    fun apply(preference: AndroidPreference, holder: PreferenceViewHolder) {
        val parent = preference.parent ?: return
        val hasPrev = hasVisibleSibling(parent, preference, forward = false)
        val hasNext = hasVisibleSibling(parent, preference, forward = true)
        holder.isDividerAllowedAbove = false
        holder.isDividerAllowedBelow = false
        val itemColor = UiCorner.surfaceColor(
            ContextCompat.getColor(preference.context, R.color.background_card)
        )
        val dividerColor = ContextCompat.getColor(preference.context, R.color.bg_divider_line)
        val settingsRow = preference.layoutResource == R.layout.item_settings_option
        val radius = if (settingsRow) UiCorner.scaledDp(16f) else UiCorner.panelRadius(preference.context)
        val pressedColor = if (settingsRow) ColorUtils.blendARGB(
            itemColor, ContextCompat.getColor(preference.context, R.color.primaryText), .07f
        ) else itemColor
        val dividerInset = holder.itemView.dp(16).toFloat()
        val current = holder.itemView.background as? PreferenceGroupBackgroundDrawable
        if (current == null || !current.hasSameConfig(
                normalColor = itemColor,
                pressedColor = pressedColor,
                dividerColor = dividerColor,
                radius = radius,
                hasPrev = hasPrev,
                hasNext = hasNext,
                dividerInset = dividerInset
            )
        ) {
            holder.itemView.background = PreferenceGroupBackgroundDrawable(
                normalColor = itemColor,
                pressedColor = pressedColor,
                dividerColor = dividerColor,
                radius = radius,
                hasPrev = hasPrev,
                hasNext = hasNext,
                dividerInset = dividerInset
            )
        }
        holder.itemView.updateGroupMargins(!hasPrev, !hasNext, parent, settingsRow)
    }

    private fun hasVisibleSibling(
        parent: PreferenceGroup,
        preference: AndroidPreference,
        forward: Boolean
    ): Boolean {
        val index = parent.indexOf(preference)
        if (index == -1) return false
        val range = if (forward) {
            (index + 1) until parent.preferenceCount
        } else {
            (index - 1) downTo 0
        }
        for (i in range) {
            val sibling = parent.getPreference(i)
            if (!sibling.isVisible) continue
            if (sibling is AndroidPreferenceCategory) return false
            return true
        }
        return false
    }

    private fun PreferenceGroup.indexOf(preference: AndroidPreference): Int {
        for (i in 0 until preferenceCount) {
            if (getPreference(i) == preference) return i
        }
        return -1
    }

    private fun View.updateGroupMargins(
        isFirst: Boolean,
        isLast: Boolean,
        parent: PreferenceGroup,
        settingsRow: Boolean
    ) {
        val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val horizontal = dp(if (settingsRow) 16 else 12)
        val edge = if (parent is AndroidPreferenceCategory) 0 else dp(8)
        val top = if (isFirst) edge else 0
        val bottom = if (isLast) dp(8) else 0
        if (
            lp.leftMargin != horizontal ||
            lp.rightMargin != horizontal ||
            lp.topMargin != top ||
            lp.bottomMargin != bottom
        ) {
            lp.setMargins(horizontal, top, horizontal, bottom)
            layoutParams = lp
        }
    }

    private fun View.dp(value: Int): Int {
        return (resources.displayMetrics.density * value).roundToInt()
    }
}
