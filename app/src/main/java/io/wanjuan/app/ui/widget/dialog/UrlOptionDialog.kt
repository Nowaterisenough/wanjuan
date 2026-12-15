package io.wanjuan.app.ui.widget.dialog

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.setFragmentResult
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.AppConst
import io.wanjuan.app.databinding.DialogUrlOptionEditBinding
import io.wanjuan.app.model.analyzeRule.AnalyzeUrl
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.setLayout

class UrlOptionDialog : BaseDialogFragment(R.layout.dialog_url_option_edit) {
    companion object {
        const val RESULT = "urlOptions"
    }

    override fun onStart() {
        super.onStart()
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        val binding = DialogUrlOptionEditBinding.bind(view)
        binding.editMethod.setFilterValues("POST", "GET")
        binding.editCharset.setFilterValues(AppConst.charsets)
        listOf(binding.editHeaders, binding.editBody, binding.editRetry).forEach { field ->
            field.doAfterTextChanged { findParentTextInputLayout(field)?.error = null }
        }
        binding.tvCancel.setOnClickListener { dismiss() }
        binding.tvOk.setOnClickListener {
            val options = binding.options() ?: return@setOnClickListener
            setFragmentResult(RESULT, Bundle(requireArguments()).apply {
                putString(RESULT, GSON.toJson(options))
            })
            dismiss()
        }
    }

    private fun invalid(field: EditText, message: Int): Nothing? {
        findParentTextInputLayout(field)?.error = getString(message)
        field.requestFocus()
        return null
    }

    private fun DialogUrlOptionEditBinding.options(): AnalyzeUrl.UrlOption? {
        val option = AnalyzeUrl.UrlOption()
        option.setHeaders(editHeaders.text.toString())
        if (editHeaders.text.isNotBlank() && option.getHeaderMap() == null) {
            return invalid(editHeaders, R.string.editor_invalid_headers)
        }
        option.setBody(editBody.text.toString())
        if (editBody.text.isNotBlank() && option.getBody() == null) {
            return invalid(editBody, R.string.editor_invalid_body)
        }
        val retries = editRetry.text.toString()
        if (retries.isNotBlank() && retries.toIntOrNull() == null) {
            return invalid(editRetry, R.string.editor_invalid_retry)
        }
        option.setRetry(retries)
        option.useWebView(cbUseWebView.isChecked)
        option.setMethod(editMethod.text.toString())
        option.setCharset(editCharset.text.toString())
        option.setType(editType.text.toString())
        option.setWebJs(editWebJs.text.toString())
        option.setJs(editJs.text.toString())
        option.setBodyJs(editBodyJs.text.toString())
        option.setDnsIp(editDnsIp.text.toString())
        return option
    }
}
