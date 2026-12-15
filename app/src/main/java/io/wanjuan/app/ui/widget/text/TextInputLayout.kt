package io.wanjuan.app.ui.widget.text

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import com.google.android.material.textfield.TextInputLayout
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.widget.code.CodeView
import io.wanjuan.app.utils.getCompatColor

class TextInputLayout(context: Context, attrs: AttributeSet?) : TextInputLayout(context, attrs) {

    override fun onFinishInflate() {
        super.onFinishInflate()
        if (isInEditMode || AppConfig.isEInkMode) return
        defaultHintTextColor = ColorStateList.valueOf(context.getCompatColor(R.color.secondaryText))
        hintTextColor = ColorStateList.valueOf(WindowStyle.accent(context))
        editText?.let { WindowStyle.field(it, code = it is CodeView) }
    }

}
