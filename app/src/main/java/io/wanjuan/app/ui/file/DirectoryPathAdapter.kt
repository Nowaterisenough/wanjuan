package io.wanjuan.app.ui.file

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.databinding.ItemPathPickerBinding
import io.wanjuan.app.ui.file.utils.FilePickerIcon
import io.wanjuan.app.utils.ConvertUtils
import java.io.File

@SuppressLint("SetTextI18n")
internal class DirectoryPathAdapter(context: Context, private val navigate: (Int) -> List<File>) :
    RecyclerAdapter<File, ItemPathPickerBinding>(context) {
    private val arrowIcon = ConvertUtils.toDrawable(FilePickerIcon.getArrow())

    init {
        addHeaderView { parent ->
            getViewBinding(parent).apply {
                textView.text = "root"
                root.setOnClickListener { setItems(navigate(0)) }
            }
        }
    }

    override fun getViewBinding(parent: ViewGroup) =
        ItemPathPickerBinding.inflate(inflater, parent, false).apply {
            imageView.setImageDrawable(arrowIcon)
        }

    override fun registerListener(holder: ItemViewHolder, binding: ItemPathPickerBinding) {
        binding.root.setOnClickListener {
            // The root header occupies position zero.
            val depth = holder.bindingAdapterPosition
            if (depth > 0) setItems(navigate(depth))
        }
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemPathPickerBinding,
        item: File,
        payloads: MutableList<Any>
    ) {
        binding.textView.text = item.name
    }
}
