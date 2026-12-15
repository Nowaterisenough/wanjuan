package io.wanjuan.app.ui.book.manga.config

import android.content.DialogInterface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.databinding.DialogMangaColorFilterBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.widget.DetailSeekBar
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.fromJsonObject
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class MangaColorFilterDialog : BaseDialogFragment(R.layout.dialog_manga_color_filter) {
    private val binding by viewBinding(DialogMangaColorFilterBinding::bind)
    private val original = GSON.fromJsonObject<MangaColorFilterConfig>(AppConfig.mangaColorFilter).getOrNull()
        ?: MangaColorFilterConfig()
    private var config = original.copy()
    private var originalBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var brightnessChanged = false
    private var cancelled = false

    override fun onStart() {
        super.onStart()
        positionMangaPreview()
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) = with(binding) {
        originalBrightness = savedInstanceState?.getFloat("originalBrightness")
            ?: requireActivity().window.attributes.screenBrightness
        config = savedInstanceState?.getString("draft")?.let {
            GSON.fromJsonObject<MangaColorFilterConfig>(it).getOrNull()
        } ?: original.copy()
        brightnessChanged = savedInstanceState?.getBoolean("changedBrightness") == true
        fun render() {
            dsbBrightness.progress = config.l
            dsbR.progress = config.r
            dsbG.progress = config.g
            dsbB.progress = config.b
            dsbA.progress = config.a
        }
        fun channel(control: DetailSeekBar, get: () -> Int, set: (Int) -> Unit) {
            control.previewChanges { value ->
                if (get() != value) {
                    set(value)
                    preview(config)
                }
            }
        }
        render()
        if (savedInstanceState != null) {
            preview(config)
            if (brightnessChanged) brightness(savedInstanceState.getFloat("brightness"))
        }
        dsbBrightness.previewChanges { value ->
            brightnessChanged = true
            config.l = value
            brightness(value / 255f)
        }
        channel(dsbR, { config.r }, { config.r = it })
        channel(dsbG, { config.g }, { config.g = it })
        channel(dsbB, { config.b }, { config.b = it })
        channel(dsbA, { config.a }, { config.a = it })
        WindowStyle.action(actions.tvReset, WindowStyle.Action.LINK)
        actions.tvReset.setOnClickListener {
            config = MangaColorFilterConfig()
            brightnessChanged = true
            brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            render()
            preview(config)
        }
        actions.tvCancel.setOnClickListener {
            cancelled = true
            if (brightnessChanged) brightness(originalBrightness)
            preview(original)
            dismiss()
        }
        actions.tvOk.setOnClickListener { dismiss() }
    }

    private fun preview(value: MangaColorFilterConfig) {
        (activity as? Callback)?.updateColorFilter(value.copy())
    }

    private fun brightness(value: Float) {
        val window = requireActivity().window
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draft", GSON.toJson(config))
        outState.putFloat("originalBrightness", originalBrightness)
        outState.putFloat("brightness", requireActivity().window.attributes.screenBrightness)
        outState.putBoolean("changedBrightness", brightnessChanged)
    }

    override fun onDismiss(dialog: DialogInterface) {
        if (!cancelled && activity?.isChangingConfigurations != true && config != original) {
            AppConfig.mangaColorFilter = config.toJson()
        }
        super.onDismiss(dialog)
    }

    interface Callback {
        fun updateColorFilter(config: MangaColorFilterConfig)
    }
}

internal fun DetailSeekBar.previewChanges(change: (Int) -> Unit) {
    styleForPreview()
    onChanging = change
    onChanged = change
}

internal fun BaseDialogFragment.positionMangaPreview() {
    setLayout(0.94f, ViewGroup.LayoutParams.WRAP_CONTENT)
    dialog?.window?.apply {
        clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        attributes = attributes.apply { y = 12.dpToPx() }
    }
}
