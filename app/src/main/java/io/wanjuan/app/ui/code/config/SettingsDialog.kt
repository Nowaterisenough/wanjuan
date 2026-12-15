package io.wanjuan.app.ui.code.config

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_LINE_SEPARATOR
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_WHITESPACE_INNER
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_WHITESPACE_IN_SELECTION
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_WHITESPACE_LEADING
import io.github.rosemoe.sora.widget.CodeEditor.FLAG_DRAW_WHITESPACE_TRAILING
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.DialogEditSettingsBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.number.NumberPickerDialog
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.setLayout

class SettingsDialog : BaseDialogFragment(R.layout.dialog_edit_settings) {
    override fun onStart() {
        super.onStart()
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        val editor = requireActivity() as CallBack
        DialogEditSettingsBinding.bind(view).run {
            fun setFontSize(size: Int) {
                putPrefInt(PreferKey.editFontScale, size)
                editor.upEdit(fontSize = size)
                tvFontSize.text = getString(R.string.font_size, size)
            }
            tvFontSize.text = getString(R.string.font_size, AppConfig.editFontScale)
            tvFontSize.setOnClickListener {
                NumberPickerDialog(requireContext())
                    .setTitle(getString(R.string.font_scale))
                    .setMaxValue(36)
                    .setMinValue(9)
                    .setValue(AppConfig.editFontScale)
                    .setCustomButton(R.string.btn_default_s) { setFontSize(16) }
                    .show(::setFontSize)
            }
            cbAutoComplete.isChecked = AppConfig.editAutoComplete
            cbAutoComplete.setOnCheckedChangeListener { _, checked ->
                putPrefBoolean(PreferKey.editAutoComplete, checked)
                editor.upEdit(autoComplete = checked)
            }
            val controls = listOf(
                flagDrawWhitespaceLeading to FLAG_DRAW_WHITESPACE_LEADING,
                flagDrawWhitespaceInner to FLAG_DRAW_WHITESPACE_INNER,
                flagDrawWhitespaceTrailing to FLAG_DRAW_WHITESPACE_TRAILING,
                flagDrawWhitespaceForEmptyLine to FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE,
                flagDrawLineSeparator to FLAG_DRAW_LINE_SEPARATOR,
                flagDrawWhitespaceInSelection to FLAG_DRAW_WHITESPACE_IN_SELECTION
            )
            controls.forEach { (control, flag) ->
                control.isChecked = AppConfig.editNonPrintable and flag != 0
                control.setOnCheckedChangeListener { _, checked ->
                    val current = AppConfig.editNonPrintable
                    val flags = if (checked) current or flag else current and flag.inv()
                    putPrefInt(PreferKey.editNonPrintable, flags)
                    editor.upEdit(editNonPrintable = flags)
                }
            }
        }
    }

    interface CallBack {
        fun upEdit(fontSize: Int? = null, autoComplete: Boolean? = null, autoWarp: Boolean? = null, editNonPrintable: Int? = null)
    }

}
