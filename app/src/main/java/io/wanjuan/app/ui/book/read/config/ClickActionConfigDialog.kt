package io.wanjuan.app.ui.book.read.config

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.databinding.DialogClickActionConfigBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.read.ReadBookActivity
import io.wanjuan.app.ui.book.read.TouchAreaEditor
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class ClickActionConfigDialog : BaseDialogFragment(R.layout.dialog_click_action_config) {
    private val binding by viewBinding(DialogClickActionConfigBinding::bind)

    override fun onStart() {
        super.onStart()
        setLayout(0.92f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        (activity as? ReadBookActivity)?.let { it.bottomDialog++ }
        val editor = TouchAreaEditor(requireContext())
        binding.body.addView(editor, -1, -2)
        binding.ivClose.setOnClickListener { dismiss() }
        (dialog as? ComponentDialog)?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner) {
            if (!editor.handleBack()) dismiss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        (activity as? ReadBookActivity)?.let { it.bottomDialog-- }
        AppConfig.detectClickArea()
    }
}
