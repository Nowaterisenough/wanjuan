package io.wanjuan.app.ui.widget.keyboard

import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.KeyboardAssist
import io.wanjuan.app.databinding.DialogMultipleEditTextBinding
import io.wanjuan.app.databinding.DialogRecyclerViewBinding
import io.wanjuan.app.databinding.ItemKeyboardAssistBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.ui.widget.number.NumberPickerDialog
import io.wanjuan.app.ui.widget.recycler.ItemTouchCallback
import io.wanjuan.app.ui.widget.recycler.VerticalDivider
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 辅助按键配置
 */
class KeyboardAssistsConfig : BaseDialogFragment(R.layout.dialog_recycler_view) {
    private val binding by viewBinding(DialogRecyclerViewBinding::bind)
    private val adapter by lazy { KeyAdapter(requireContext()) }

    override fun onStart() {
        super.onStart()
        setLayout(0.9f, 0.9f)
    }

    private val dragHelper by lazy {
        ItemTouchHelper(ItemTouchCallback(adapter).apply { isCanDrag = true })
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolBar.apply {
            setTitle(R.string.assists_key_config)
            inflateMenu(R.menu.keyboard_assists_config)
            menu.applyTint(requireContext())
            setOnMenuItemClickListener { item ->
                if (item.itemId != R.id.menu_add) return@setOnMenuItemClickListener false
                editKey(null)
                true
            }
            setOnClickListener { chooseRows() }
        }
        binding.tvFooterLeft.apply {
            isVisible = true
            text = getString(R.string.editor_key_rows, AppConfig.showBoardLine)
            setOnClickListener { chooseRows() }
        }
        binding.tvOk.apply {
            isVisible = true
            setText(R.string.editor_hide)
            setOnClickListener { dismiss() }
        }
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.addItemDecoration(VerticalDivider(requireContext()))
        binding.recyclerView.adapter = adapter
        dragHelper.attachToRecyclerView(binding.recyclerView)
        viewLifecycleOwner.lifecycleScope.launch {
            appDb.keyboardAssistsDao.flowAll.catch {
                AppLog.put("辅助按键配置获取数据失败", it)
            }.flowOn(IO).collect {
                adapter.setItems(it)
                binding.tvMsg.isVisible = it.isEmpty()
                binding.tvMsg.setText(R.string.editor_key_empty)
            }
        }
    }

    private fun chooseRows() {
        NumberPickerDialog(requireContext())
            .setTitle(getString(R.string.setting_show_line_number))
            .setMaxValue(5)
            .setMinValue(1)
            .setValue(AppConfig.showBoardLine)
            .show {
                putPrefInt(PreferKey.showBoardLine, it)
                binding.tvFooterLeft.text = getString(R.string.editor_key_rows, it)
            }
    }

    private fun editKey(original: KeyboardAssist?) {
        val input = DialogMultipleEditTextBinding.inflate(layoutInflater).apply {
            layout1.hint = getString(R.string.editor_key_name)
            edit1.setText(original?.key)
            layout2.hint = getString(R.string.editor_key_value)
            layout2.isVisible = true
            edit2.setText(original?.value)
            edit1.doAfterTextChanged { layout1.error = null }
        }
        val form = alert {
            setTitle(if (original == null) R.string.editor_key_new else R.string.editor_key_edit)
            setCustomView(input.root)
            cancelButton()
            positiveButton(R.string.action_save)
        }
        val save = form.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val key = input.edit1.text.toString()
            val value = input.edit2.text.toString()
            if (key.isEmpty()) {
                input.layout1.error = getString(R.string.editor_key_invalid)
                input.edit1.requestFocus()
                return@setOnClickListener
            }
            save.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val error = withContext(IO) { saveKey(original, key, value) }
                if (error == null) {
                    form.dismiss()
                } else {
                    save.isEnabled = true
                    input.layout1.error = getString(error)
                    input.edit1.requestFocus()
                }
            }
        }
    }

    private fun saveKey(original: KeyboardAssist?, key: String, value: String): Int? {
        val dao = appDb.keyboardAssistsDao
        var error: Int? = null
        try {
            appDb.runInTransaction {
                val type = original?.type ?: 0
                val keys = dao.all
                val current = keys.find { it.type == type && it.key == original?.key }
                if (original != null && current?.value != original.value) {
                    error = R.string.editor_key_failed
                } else if (current?.key != key && keys.any { it.type == type && it.key == key }) {
                    error = R.string.editor_key_duplicate
                } else {
                    val order = current?.serialNo ?: (dao.maxSerialNo + 1)
                    if (current != null && current.key != key) dao.delete(current)
                    dao.insert(KeyboardAssist(type, key, value, order))
                }
            }
        } catch (e: Exception) {
            AppLog.put("保存辅助按键失败", e)
            error = R.string.editor_key_failed
        }
        return error
    }

    private fun deleteKey(item: KeyboardAssist) {
        alert {
            setTitle(getString(R.string.editor_key_delete, item.key))
            cancelButton()
            positiveButton(R.string.delete) {
                lifecycleScope.launch(IO) { appDb.keyboardAssistsDao.delete(item) }
            }
        }
    }

    private inner class KeyAdapter(context: Context) :
        RecyclerAdapter<KeyboardAssist, ItemKeyboardAssistBinding>(context),
        ItemTouchCallback.Callback {

        private var isMoved = false

        override fun getViewBinding(parent: ViewGroup): ItemKeyboardAssistBinding {
            return ItemKeyboardAssistBinding.inflate(inflater, parent, false)
        }

        override fun convert(
            holder: ItemViewHolder,
            binding: ItemKeyboardAssistBinding,
            item: KeyboardAssist,
            payloads: MutableList<Any>
        ) {
            binding.keyLabel.text = item.key
            binding.keyValue.text = item.value
            binding.keyValue.isVisible = item.value != item.key && item.value.isNotEmpty()
        }

        override fun registerListener(holder: ItemViewHolder, binding: ItemKeyboardAssistBinding) {
            binding.root.setOnClickListener {
                getItemByLayoutPosition(holder.bindingAdapterPosition)?.let(::editKey)
            }
            binding.dragHandle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) dragHelper.startDrag(holder)
                false
            }
            binding.ivDelete.setOnClickListener {
                getItemByLayoutPosition(holder.bindingAdapterPosition)?.let(::deleteKey)
            }
        }

        override fun swap(srcPosition: Int, targetPosition: Int): Boolean {
            swapItem(srcPosition, targetPosition)
            isMoved = true
            return true
        }

        override fun onClearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            if (isMoved) {
                val sorted = getItems().mapIndexed { index, item -> item.copy(serialNo = index + 1) }
                lifecycleScope.launch(IO) { appDb.keyboardAssistsDao.update(*sorted.toTypedArray()) }
            }
            isMoved = false
        }
    }
}
