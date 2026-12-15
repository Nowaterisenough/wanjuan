package io.wanjuan.app.ui.widget.dialog

import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import android.app.Dialog
import android.content.Context
import io.wanjuan.app.databinding.DialogWaitBinding


@Suppress("unused")
class WaitDialog(context: Context) : Dialog(context) {

    val binding = DialogWaitBinding.inflate(layoutInflater)

    init {
        setCanceledOnTouchOutside(false)
        setContentView(binding.root)
        window?.setBackgroundDrawable(context.dialogSurfaceBackground)
    }

    fun setText(text: String): WaitDialog {
        binding.tvMsg.text = text
        return this
    }

    fun setText(res: Int): WaitDialog {
        binding.tvMsg.setText(res)
        return this
    }

}