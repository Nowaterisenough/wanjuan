package io.wanjuan.app.ui.book.manga.config

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.databinding.DialogMangaEpaperBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class MangaEpaperDialog() : BaseDialogFragment(R.layout.dialog_manga_epaper) {
    constructor(enableOnConfirm: Boolean) : this() {
        arguments = Bundle().apply { putBoolean("enableOnConfirm", enableOnConfirm) }
    }

    private val enableOnConfirm get() = arguments?.getBoolean("enableOnConfirm") == true
    private val binding by viewBinding(DialogMangaEpaperBinding::bind)
    private val callback get() = activity as? Callback
    private var initialMangaEInkEnabled = false
    private var initialMangaEInkThreshold = 150
    private var mMangaEInkThreshold = 150
    private var confirmed = false

    override fun onStart() {
        super.onStart()
        positionMangaPreview()
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        initialMangaEInkEnabled = AppConfig.enableMangaEInk
        initialMangaEInkThreshold = AppConfig.mangaEInkThreshold
        mMangaEInkThreshold = savedInstanceState?.getInt("threshold") ?: initialMangaEInkThreshold
        binding.dsbEpaper.progress = mMangaEInkThreshold
        binding.dsbEpaper.styleForPreview()
        fun preview(value: Int) {
            mMangaEInkThreshold = value
            callback?.previewEpaper(initialMangaEInkEnabled || enableOnConfirm, value)
        }
        preview(mMangaEInkThreshold)
        // Threshold changes rebuild transformed bitmaps. Coalesce scrubbing, always apply the final value.
        val pending = Runnable { preview(mMangaEInkThreshold) }
        binding.dsbEpaper.onChanging = {
            mMangaEInkThreshold = it
            view.removeCallbacks(pending)
            view.postDelayed(pending, 140)
        }
        binding.dsbEpaper.onChanged = {
            view.removeCallbacks(pending)
            preview(it)
        }
        val actions = binding.actions
        WindowStyle.action(actions.tvReset, WindowStyle.Action.LINK)
        actions.tvReset.setOnClickListener {
            view.removeCallbacks(pending)
            binding.dsbEpaper.progress = 150
            preview(150)
        }
        actions.tvCancel.setOnClickListener {
            view.removeCallbacks(pending)
            dismiss()
        }
        actions.tvOk.setOnClickListener {
            view.removeCallbacks(pending)
            confirmed = true
            AppConfig.mangaEInkThreshold = mMangaEInkThreshold
            if (enableOnConfirm) callback?.enableEpaper(mMangaEInkThreshold)
            else callback?.onEpaperSettingConfirmed()
            dismiss()
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { v.removeCallbacks(pending) }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("threshold", mMangaEInkThreshold)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (!confirmed) {
            callback?.restoreEpaper(initialMangaEInkEnabled, initialMangaEInkThreshold)
        }
    }

    interface Callback {
        fun previewEpaper(enable: Boolean, value: Int)
        fun restoreEpaper(enable: Boolean, value: Int)
        fun enableEpaper(value: Int) = Unit
        fun onEpaperSettingConfirmed() = Unit
    }

}
