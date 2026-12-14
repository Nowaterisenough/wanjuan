package io.wanjuan.app.ui.code

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.databinding.ItemSourceEditBinding
import io.wanjuan.app.databinding.ItemSourceEditCheckBoxBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.code.addJsPattern
import io.wanjuan.app.ui.widget.code.addJsonPattern
import io.wanjuan.app.ui.widget.code.addWanjuanPattern
import io.wanjuan.app.ui.widget.text.EditEntity
import io.wanjuan.app.utils.isTrue

class SourceEditAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    val editEntityMaxLine = AppConfig.sourceEditMaxLine

    var editEntities: ArrayList<EditEntity> = ArrayList()
        @SuppressLint("NotifyDataSetChanged")
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getItemViewType(position: Int): Int {
        val item = editEntities[position]
        return item.viewType
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            EditEntity.ViewType.checkBox -> {
                val binding = ItemSourceEditCheckBoxBinding
                    .inflate(LayoutInflater.from(parent.context), parent, false)
                CheckBoxViewHolder(binding)
            }

            else -> {
                val binding = ItemSourceEditBinding
                    .inflate(LayoutInflater.from(parent.context), parent, false)
                binding.editText.addWanjuanPattern()
                binding.editText.addJsonPattern()
                binding.editText.addJsPattern()
                EditTextViewHolder(binding)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is CheckBoxViewHolder -> holder.bind(editEntities[position])
            is EditTextViewHolder -> holder.bind(editEntities[position])
        }
    }

    override fun getItemCount(): Int {
        return editEntities.size
    }

    inner class EditTextViewHolder(val binding: ItemSourceEditBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var field: EditEntity? = null

        init {
            binding.editText.apply {
                maxLines = editEntityMaxLine
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        isCursorVisible = false
                        isCursorVisible = true
                        isFocusable = true
                        isFocusableInTouchMode = true
                    }

                    override fun onViewDetachedFromWindow(v: View) = Unit
                })
                doAfterTextChanged { field?.value = it?.toString() }
            }
        }

        fun bind(editEntity: EditEntity) = binding.run {
            // Disable writes while recycling this holder for another field.
            field = null
            editText.setTag(R.id.tag, editEntity.key)
            editText.setText(editEntity.value)
            textInputLayout.hint = editEntity.hint
            editText.clearFocus()
            field = editEntity
        }
    }

    class CheckBoxViewHolder(val binding: ItemSourceEditCheckBoxBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(editEntity: EditEntity) = binding.run {
            checkBox.text = editEntity.hint
            checkBox.isChecked = editEntity.value.isTrue()
            checkBox.setOnUserCheckedChangeListener { isChecked ->
                editEntity.value = isChecked.toString()
            }
        }

    }
}
