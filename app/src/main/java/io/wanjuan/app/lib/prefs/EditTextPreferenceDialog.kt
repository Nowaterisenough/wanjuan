package io.wanjuan.app.lib.prefs

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.preference.EditTextPreferenceDialogFragmentCompat

class EditTextPreferenceDialog : EditTextPreferenceDialogFragmentCompat() {

    companion object {
        fun newInstance(key: String) = EditTextPreferenceDialog().apply {
            arguments = bundleOf(ARG_KEY to key)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        super.onCreateDialog(savedInstanceState).applyPreferenceStyle()

    override fun onStart() {
        super.onStart()
        dialog?.applyEInkStyle()
    }
}
