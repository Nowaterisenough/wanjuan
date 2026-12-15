package io.wanjuan.app.ui.code.config

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.DialogEditChangeThemeBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.ui.code.EditorTheme
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.setLayout

class ChangeThemeDialog : BaseDialogFragment(R.layout.dialog_edit_change_theme) {
    override fun onStart() {
        super.onStart()
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        val editor = requireActivity() as CallBack
        val binding = DialogEditChangeThemeBinding.bind(view)
        val group = binding.themes
        var night = false
        EditorTheme.entries.forEach { theme ->
            val row = layoutInflater.inflate(R.layout.item_editor_theme, group, false) as RadioButton
            row.id = View.generateViewId()
            row.setText(theme.label)
            val swatch = UiCorner.opaqueRoundedStroke(
                theme.background, UiCorner.actionRadius(row.context), 1.dpToPx(), row.context.secondaryTextColor
            ).apply { setSize(48.dpToPx(), 25.dpToPx()) }
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, swatch, null)
            row.setOnClickListener {
                putPrefInt(if (night) PreferKey.editThemeDark else PreferKey.editTheme, theme.ordinal)
                editor.upTheme(theme.ordinal)
            }
            group.addView(row)
        }
        fun showTheme(auto: Boolean) {
            night = auto && ThemeConfig.isDarkTheme()
            binding.themeScope.isVisible = auto
            binding.themeScope.setText(if (night) R.string.editor_theme_night else R.string.editor_theme_day)
            val saved = if (night) AppConfig.editThemeDark else AppConfig.editTheme
            val theme = EditorTheme.fromIndex(saved)
            group.check(group.getChildAt(theme.ordinal).id)
            editor.upTheme(theme.ordinal)
        }
        binding.switchSystemAuto.isChecked = AppConfig.editTemeAuto
        showTheme(AppConfig.editTemeAuto)
        binding.switchSystemAuto.setOnCheckedChangeListener { _, auto ->
            putPrefBoolean(PreferKey.editTemeAuto, auto)
            showTheme(auto)
        }
    }

    interface CallBack {
        fun upTheme(index: Int)
    }
}
