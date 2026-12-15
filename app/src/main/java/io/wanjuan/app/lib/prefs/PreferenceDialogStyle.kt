package io.wanjuan.app.lib.prefs

import android.app.Dialog
import android.view.Gravity
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.core.view.forEach
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.dpToPx

internal fun Dialog.applyPreferenceStyle(): Dialog {
    window?.setBackgroundDrawable(context.dialogSurfaceBackground)
    if (this is AlertDialog) {
        val accent = context.accentColor
        window?.decorView?.post {
            getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(accent)
            getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(accent)
            getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(accent)
            listView?.forEach { it.applyTint(accent) }
        }
    }
    return this
}

internal fun Dialog.applyEInkStyle() {
    if (!AppConfig.isEInkMode) return
    val window = window ?: return
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    val attr = window.attributes
    attr.dimAmount = 0f
    attr.windowAnimations = 0
    window.attributes = attr
    window.setBackgroundDrawableResource(R.color.transparent)
    val decor = window.decorView
    when (attr.gravity) {
        Gravity.TOP -> decor.setBackgroundResource(R.drawable.bg_eink_border_bottom)
        Gravity.BOTTOM -> decor.setBackgroundResource(R.drawable.bg_eink_border_top)
        else -> {
            val padding = 2.dpToPx()
            decor.setPadding(padding, padding, padding, padding)
            decor.setBackgroundResource(R.drawable.bg_eink_border_dialog)
        }
    }
}
