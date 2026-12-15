package io.wanjuan.app.ui.source

import android.app.Activity
import androidx.annotation.StringRes
import io.wanjuan.app.R
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.utils.dpToPx

internal fun Activity.showSourceGroupDialog(
    @StringRes title: Int,
    groups: Collection<String>,
    onConfirm: (String) -> Unit
) {
    alert(titleResource = title) {
        val binding = DialogEditTextBinding.inflate(layoutInflater)
        binding.editView.apply {
            setHint(R.string.group_name)
            setFilterValues(groups.toList())
            dropDownHeight = 180.dpToPx()
        }
        customView { binding.root }
        okButton {
            binding.editView.text?.toString()?.takeIf { it.isNotEmpty() }?.let(onConfirm)
        }
        cancelButton()
    }
}
