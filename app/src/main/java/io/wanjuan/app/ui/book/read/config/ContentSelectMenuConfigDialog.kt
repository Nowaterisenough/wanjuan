package io.wanjuan.app.ui.book.read.config

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.core.content.edit
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.DialogContentSelectMenuConfigBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.view.ThemeRadioNoButton
import io.wanjuan.app.ui.book.read.SelectionAction
import io.wanjuan.app.ui.book.read.SelectionActions
import io.wanjuan.app.utils.defaultSharedPreferences
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class ContentSelectMenuConfigDialog : BaseDialogFragment(R.layout.dialog_content_select_menu_config) {
    private val binding by viewBinding(DialogContentSelectMenuConfigBinding::bind)
    private var selection = SelectionActions()
    private var continuous = false

    override fun onStart() {
        super.onStart()
        setLayout(0.9f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("quick", ArrayList(selection.enabled.map { it.key }))
        outState.putString("open", selection.automatic?.key)
        outState.putBoolean("continuous", continuous)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        val context = requireContext()
        val colors = ReaderSheetStyle.textReader(context)
        val saved = savedInstanceState?.getStringArrayList("quick")
        selection = if (saved != null) {
            val enabled = SelectionAction.entries.filter { it.key in saved }.toSet()
            SelectionActions(enabled, enabled.firstOrNull { it.key == savedInstanceState.getString("open") })
        } else SelectionActions.load(context)
        continuous = savedInstanceState?.getBoolean("continuous") ?: (AppConfig.contentSelectSpeakMod == 1)
        val controls = mutableMapOf<SelectionAction, AppCompatCheckBox>()
        section(binding.options, R.string.sel_actions)
        SelectionAction.entries.chunked(3).forEach { actions ->
            val row = LinearLayout(context)
            actions.forEach { action ->
                val toggle = AppCompatCheckBox(context).apply {
                    setText(action.label)
                    buttonDrawable = null
                    minHeight = 46.dpToPx()
                    gravity = Gravity.CENTER
                    textSize = 14f
                    compoundDrawablePadding = 3.dpToPx()
                    setPadding(3.dpToPx(), 4.dpToPx(), 3.dpToPx(), 4.dpToPx())
                }
                controls[action] = toggle
                row.addView(toggle, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (action != actions.last()) marginEnd = 6.dpToPx()
                })
            }
            binding.options.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6.dpToPx() })
        }
        val warning = caption(binding.options, R.string.sel_none_hint).apply {
            setTextColor(context.getCompatColor(R.color.action_remove))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        section(binding.options, R.string.sel_on_select)
        val defaults = listOf(null, SelectionAction.DICT, SelectionAction.AI)
        val auto = segments(binding.options, listOf(R.string.sel_menu, R.string.dict, R.string.ask_ai))
        caption(binding.options, R.string.sel_default_hint)
        val speech = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        binding.options.addView(speech, -1, -2)
        section(speech, R.string.sel_read_mode)
        val mode = segments(speech, listOf(R.string.sel_once, R.string.sel_from))
        caption(speech, R.string.sel_shortcut)

        fun render() {
            controls.forEach { (action, button) ->
                val checked = action in selection.enabled
                button.isChecked = checked
                button.setTextColor(if (checked) colors.selectedTextColor else colors.textColor)
                button.background = ReaderUiStyle.rounded(context, if (checked) colors.panelStrong else colors.panel,
                    10, if (AppConfig.isEInkMode) colors.stroke else android.graphics.Color.TRANSPARENT)
                val icon = if (checked) context.getDrawable(R.drawable.ic_lucide_check)?.mutate()?.apply {
                    DrawableCompat.setTint(this, colors.selectedTextColor)
                    setBounds(0, 0, 15.dpToPx(), 15.dpToPx())
                } else null
                button.setCompoundDrawablesRelative(icon, null, null, null)
                button.doOnLayout {
                    // Keep check and label centered together, including at large font sizes.
                    val mark = if (icon == null) 0 else icon.bounds.width() + button.compoundDrawablePadding
                    val inset = ((it.width - mark - button.paint.measureText(button.text.toString())) / 2)
                        .toInt().coerceAtLeast(3.dpToPx())
                    button.setPaddingRelative(inset, 4.dpToPx(), inset, 4.dpToPx())
                }
            }
            warning.isVisible = !selection.canSave
            binding.actions.tvOk.isEnabled = selection.canSave
            speech.isVisible = SelectionAction.ALOUD in selection.enabled
            auto.check(auto.getChildAt(defaults.indexOf(selection.automatic)).id)
            mode.check(mode.getChildAt(if (continuous) 1 else 0).id)
        }

        controls.forEach { (action, button) ->
            button.setOnClickListener {
                selection = selection.toggle(action)
                render()
            }
        }
        auto.setOnCheckedChangeListener { group, id ->
            val chosen = defaults.getOrNull(group.indexOfChild(group.findViewById(id)))
            if (chosen != selection.automatic) {
                selection = selection.openWith(chosen)
                render()
            }
        }
        mode.setOnCheckedChangeListener { group, id -> continuous = group.getChildAt(1).id == id }
        WindowStyle.action(binding.actions.tvReset, WindowStyle.Action.LINK)
        binding.actions.tvReset.setOnClickListener {
            selection = SelectionActions()
            continuous = false
            render()
        }
        binding.actions.tvCancel.setOnClickListener { dismiss() }
        binding.actions.tvOk.setOnClickListener {
            if (!selection.canSave) return@setOnClickListener
            context.defaultSharedPreferences.edit {
                putStringSet(PreferKey.contentSelectActions, selection.enabled.map { it.key }.toSet())
                putString(PreferKey.contentSelectDefaultOpen, selection.automatic?.key.orEmpty())
                putInt(PreferKey.contentSelectSpeakMod, if (continuous) 1 else 0)
            }
            postEvent("contentSelectMenuConfigChanged", true)
            dismiss()
        }
        render()
    }

    private fun section(parent: LinearLayout, title: Int) {
        parent.addView(TextView(parent.context).apply {
            setText(title)
            setTextColor(context.getCompatColor(R.color.primaryText))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 8.dpToPx(), 0, 8.dpToPx())
        })
    }

    private fun caption(parent: LinearLayout, title: Int) = TextView(parent.context).apply {
        setText(title)
        textSize = 13f
        setTextColor(context.getCompatColor(R.color.secondaryText))
        setPadding(0, 5.dpToPx(), 0, 6.dpToPx())
        parent.addView(this)
    }

    private fun segments(parent: LinearLayout, labels: List<Int>) = RadioGroup(parent.context).apply {
        orientation = LinearLayout.HORIZONTAL
        background = UiCorner.opaqueRounded(context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context))
        labels.forEach { title ->
            addView(ThemeRadioNoButton(context, null).apply {
                id = View.generateViewId()
                buttonDrawable = null
                gravity = Gravity.CENTER
                setText(title)
            }, RadioGroup.LayoutParams(0, -1, 1f).apply {
                val gap = 3.dpToPx()
                setMargins(gap, gap, gap, gap)
            })
        }
        parent.addView(this, -1, -2)
    }
}
