package io.wanjuan.app.ui.association

import android.content.Context
import android.view.MenuItem
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.entities.BaseSource
import io.wanjuan.app.databinding.DialogCustomGroupBinding
import io.wanjuan.app.databinding.ItemSourceImportBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.ui.widget.dialog.CodeDialog
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.showDialogFragment

abstract class SourceImportDialog<T : BaseSource>(
    @StringRes title: Int,
    private val allowStatusSelection: Boolean = false
) : ImportPreviewDialog<T>(title), Toolbar.OnMenuItemClickListener, CodeDialog.Callback {

    protected abstract override val viewModel: SourceImportViewModel<T>
    protected abstract fun groups(): List<String>
    protected abstract fun parseSource(code: String): T?
    protected abstract fun comment(item: T): String?
    protected abstract fun updateTime(item: T): Long
    protected abstract fun savedTime(index: Int): Long?
    override val adapter: RecyclerAdapter<T, ItemSourceImportBinding> by lazy { SourcesAdapter(requireContext()) }

    private object SelectionChanged

    private enum class Status { NEW, UPDATE, EXISTING }

    private fun status(index: Int, item: T): Status {
        val saved = savedTime(index) ?: return Status.NEW
        return if (updateTime(item) > saved) Status.UPDATE else Status.EXISTING
    }

    private fun toggleStatus(target: Status) {
        val indices = viewModel.allSources.indices.filter { status(it, viewModel.allSources[it]) == target }
        if (indices.isEmpty()) return
        val select = indices.any { !viewModel.selectStatus[it] }
        indices.forEach { viewModel.selectStatus[it] = select }
        adapter.notifyItemRangeChanged(0, adapter.itemCount, SelectionChanged)
        updateSelection()
    }

    override fun initMenu() {
        binding.toolBar.setOnMenuItemClickListener(this)
        binding.toolBar.inflateMenu(R.menu.import_source)
        binding.toolBar.menu.apply {
            findItem(R.id.menu_select_new_source)?.isVisible = allowStatusSelection
            findItem(R.id.menu_select_update_source)?.isVisible = allowStatusSelection
            findItem(R.id.menu_keep_original_name)
                ?.isChecked = AppConfig.importKeepName
            findItem(R.id.menu_keep_group)
                ?.isChecked = AppConfig.importKeepGroup
            findItem(R.id.menu_keep_enable)
                ?.isChecked = AppConfig.importKeepEnable
            findItem(R.id.menu_show_comment)
                ?.isChecked = AppConfig.importShowComment
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_new_group -> alertCustomGroup(item)
            R.id.menu_select_new_source -> toggleStatus(Status.NEW)
            R.id.menu_select_update_source -> toggleStatus(Status.UPDATE)
            R.id.menu_keep_original_name -> {
                item.isChecked = !item.isChecked
                putPrefBoolean(PreferKey.importKeepName, item.isChecked)
            }

            R.id.menu_keep_group -> {
                item.isChecked = !item.isChecked
                putPrefBoolean(PreferKey.importKeepGroup, item.isChecked)
            }

            R.id.menu_keep_enable -> {
                item.isChecked = !item.isChecked
                AppConfig.importKeepEnable = item.isChecked
            }

            R.id.menu_show_comment -> {
                item.isChecked = !item.isChecked
                AppConfig.importShowComment = item.isChecked
                adapter.notifyItemRangeChanged(0, adapter.itemCount)
            }
        }
        return false
    }

    private fun alertCustomGroup(item: MenuItem) {
        alert(R.string.diy_edit_source_group) {
            val alertBinding = DialogCustomGroupBinding.inflate(layoutInflater).apply {
                textInputLayout.setHint(R.string.group_name)
                editView.setFilterValues(groups())
                editView.dropDownHeight = 180.dpToPx()
            }
            customView {
                alertBinding.root
            }
            okButton {
                viewModel.isAddGroup = alertBinding.swAddGroup.isChecked
                viewModel.groupName = alertBinding.editView.text?.toString()
                if (viewModel.groupName.isNullOrBlank()) {
                    item.title = getString(R.string.diy_source_group)
                } else {
                    val group = getString(R.string.diy_edit_source_group_title, viewModel.groupName)
                    if (viewModel.isAddGroup) {
                        item.title = "+$group"
                    } else {
                        item.title = group
                    }
                }
            }
            cancelButton()
        }
    }

    override fun onCodeSave(code: String, requestId: String?) {
        val index = requestId?.toIntOrNull() ?: return
        if (index !in viewModel.allSources.indices) return
        val source = parseSource(code) ?: return
        viewModel.allSources[index] = source
        adapter.setItem(index, source)
    }

    private inner class SourcesAdapter(context: Context) :
        RecyclerAdapter<T, ItemSourceImportBinding>(context) {

        override fun getViewBinding(parent: ViewGroup) =
            ItemSourceImportBinding.inflate(inflater, parent, false)

        override fun convert(
            holder: ItemViewHolder,
            binding: ItemSourceImportBinding,
            item: T,
            payloads: MutableList<Any>
        ) = with(binding) {
            val index = holder.bindingAdapterPosition
            if (index !in viewModel.selectStatus.indices) return@with
            cbSourceName.isChecked = viewModel.selectStatus[index]
            if (payloads.isNotEmpty() && payloads.all { it === SelectionChanged }) return@with
            cbSourceName.text = item.getTag()
            val note = comment(item)
            showComment.isVisible = AppConfig.importShowComment && !note.isNullOrBlank()
            showComment.maxLines = 3
            showComment.text = note
            tvSourceState.text = when (status(index, item)) {
                Status.NEW -> "新增"
                Status.UPDATE -> "更新"
                Status.EXISTING -> "已有"
            }
        }

        override fun registerListener(holder: ItemViewHolder, binding: ItemSourceImportBinding) {
            fun select(checked: Boolean) {
                val index = holder.bindingAdapterPosition
                if (index !in viewModel.selectStatus.indices) return
                viewModel.selectStatus[index] = checked
                updateSelection()
            }
            with(binding) {
                showComment.setOnClickListener {
                    showComment.maxLines = if (showComment.maxLines == 3) 39 else 3
                }
                cbSourceName.setOnUserCheckedChangeListener { select(it) }
                root.setOnClickListener {
                    val checked = viewModel.selectStatus.getOrNull(holder.bindingAdapterPosition)
                        ?: return@setOnClickListener
                    cbSourceName.isChecked = !checked
                    select(!checked)
                }
                tvOpen.setOnClickListener {
                    val index = holder.bindingAdapterPosition
                    val source = viewModel.allSources.getOrNull(index) ?: return@setOnClickListener
                    showDialogFragment(CodeDialog(GSON.toJson(source), disableEdit = false, requestId = index.toString()))
                }
            }
        }
    }
}
