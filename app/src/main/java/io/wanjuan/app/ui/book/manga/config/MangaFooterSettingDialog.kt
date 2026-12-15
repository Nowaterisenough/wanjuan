package io.wanjuan.app.ui.book.manga.config

import android.content.DialogInterface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.databinding.DialogMangaFooterSettingBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.widget.ReaderInfoBarView
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.fromJsonObject
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class MangaFooterSettingDialog : BaseDialogFragment(R.layout.dialog_manga_footer_setting) {
    private val original = GSON.fromJsonObject<MangaFooterConfig>(AppConfig.mangaFooterConfig).getOrNull()
        ?: MangaFooterConfig()
    private var config = original.copy()
    private val binding by viewBinding(DialogMangaFooterSettingBinding::bind)
    private var bindingValues = false
    private var cancelled = false

    override fun onStart() {
        super.onStart()
        setLayout(0.92f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) = with(binding) {
        config = savedInstanceState?.getString("draft")?.let {
            GSON.fromJsonObject<MangaFooterConfig>(it).getOrNull()
        } ?: config
        rgFooterOrientation.background = UiCorner.opaqueRounded(
            view.context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(view.context))
        listOf(cbShowFooter, cbChapterName, cbChapter, cbChapterLabel, cbPageNumber,
            cbPageNumberLabel, cbProgressRatio, cbProgressRatioLabel).forEach { toggle ->
            toggle.setOnCheckedChangeListener { _, _ -> if (!bindingValues) previewChanges() }
        }
        rgFooterOrientation.setOnCheckedChangeListener { _, _ -> if (!bindingValues) previewChanges() }
        WindowStyle.action(actions.tvReset, WindowStyle.Action.LINK)
        actions.tvReset.setOnClickListener { render(MangaFooterConfig()) }
        actions.tvCancel.setOnClickListener {
            cancelled = true
            postEvent(EventBus.UP_MANGA_CONFIG, original)
            dismiss()
        }
        actions.tvOk.setOnClickListener { dismiss() }
        render(config)
    }

    private fun render(value: MangaFooterConfig) = with(binding) {
        bindingValues = true
        cbShowFooter.isChecked = !value.hideFooter
        cbChapterName.isChecked = !value.hideChapterName
        cbChapter.isChecked = !value.hideChapter
        cbChapterLabel.isChecked = !value.hideChapterLabel
        cbPageNumber.isChecked = !value.hidePageNumber
        cbPageNumberLabel.isChecked = !value.hidePageNumberLabel
        cbProgressRatio.isChecked = !value.hideProgressRatio
        cbProgressRatioLabel.isChecked = !value.hideProgressRatioLabel
        rgFooterOrientation.check(if (value.footerOrientation == ReaderInfoBarView.ALIGN_CENTER)
            R.id.rb_center else R.id.rb_left)
        bindingValues = false
        previewChanges()
    }

    private fun previewChanges() = with(binding) {
        val shown = cbShowFooter.isChecked
        config = MangaFooterConfig(
            hideFooter = !shown,
            hideChapterName = !cbChapterName.isChecked,
            hideChapter = !cbChapter.isChecked,
            hideChapterLabel = !cbChapterLabel.isChecked,
            hidePageNumber = !cbPageNumber.isChecked,
            hidePageNumberLabel = !cbPageNumberLabel.isChecked,
            hideProgressRatio = !cbProgressRatio.isChecked,
            hideProgressRatioLabel = !cbProgressRatioLabel.isChecked,
            footerOrientation = if (rbCenter.isChecked) ReaderInfoBarView.ALIGN_CENTER else ReaderInfoBarView.ALIGN_LEFT
        )
        listOf(rgFooterOrientation, cbChapterName, cbChapter, cbPageNumber, cbProgressRatio)
            .forEach { it.isVisible = shown }
        cbChapterLabel.isVisible = shown && cbChapter.isChecked
        cbPageNumberLabel.isVisible = shown && cbPageNumber.isChecked
        cbProgressRatioLabel.isVisible = shown && cbProgressRatio.isChecked
        preview.gravity = Gravity.CENTER_VERTICAL or (if (rbCenter.isChecked) Gravity.CENTER_HORIZONTAL else Gravity.START)
        preview.text = if (!shown) getString(R.string.mg_hidden) else
            config.formatLabel(requireContext(), getString(R.string.mg_example), "6/12", "3/10", "25.0%")
                .ifEmpty { getString(R.string.mg_no_info) }
        postEvent(EventBus.UP_MANGA_CONFIG, config)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draft", GSON.toJson(config))
    }

    override fun onDismiss(dialog: DialogInterface) {
        if (!cancelled && activity?.isChangingConfigurations != true && config != original) {
            AppConfig.mangaFooterConfig = GSON.toJson(config)
        }
        super.onDismiss(dialog)
    }
}
