package io.wanjuan.app.lib.prefs

import android.app.Dialog
import android.view.Gravity
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import io.wanjuan.app.utils.dpToPx

internal fun Dialog.applyPreferenceStyle(): Dialog {
    window?.setBackgroundDrawable(context.dialogSurfaceBackground)
    if (this is AlertDialog) {
        window?.decorView?.post {
            WindowStyle.alert(this)
            WindowStyle.choiceRows(this)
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
