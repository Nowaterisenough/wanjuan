package io.wanjuan.app.ui.book.manga

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.utils.dpToPx

internal fun styleMangaAction(
    label: TextView,
    @DrawableRes resource: Int,
    palette: ReaderSheetStyle.Palette,
    below: Boolean = false
) {
    val button = label.parent as View
    val color = palette.textColor
    val icon = AppCompatResources.getDrawable(label.context, resource)?.mutate()?.apply {
        val size = 17.dpToPx()
        setTint(color)
        setBounds(0, 0, size, size)
    }
    // Center the icon and label together instead of pinning the icon to the edge.
    val inset = ((button.layoutParams.height - label.lineHeight - 19.dpToPx()) / 2).coerceAtLeast(0)
    label.setPadding(0, inset, 0, inset)
    label.setTextColor(color)
    label.setCompoundDrawables(null, if (below) null else icon, null, if (below) icon else null)
    val mask = ReaderUiStyle.rounded(label.context, Color.WHITE, 24)
    val feedback = ColorUtils.setAlphaComponent(palette.accentColor, if (AppConfig.isEInkMode) 80 else 54)
    button.background = RippleDrawable(ColorStateList.valueOf(feedback), null, mask)
}
