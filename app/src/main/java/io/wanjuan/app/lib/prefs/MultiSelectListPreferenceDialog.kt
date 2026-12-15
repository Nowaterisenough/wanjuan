package io.wanjuan.app.lib.prefs

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.preference.MultiSelectListPreferenceDialogFragmentCompat

class MultiSelectListPreferenceDialog : MultiSelectListPreferenceDialogFragmentCompat() {

    companion object {
        fun newInstance(key: String?) = MultiSelectListPreferenceDialog().apply {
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
