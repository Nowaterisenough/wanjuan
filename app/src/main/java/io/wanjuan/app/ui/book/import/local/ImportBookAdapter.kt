package io.wanjuan.app.ui.book.import.local

import android.content.Context
import io.wanjuan.app.R
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.ui.book.import.BaseImportBookAdapter
import io.wanjuan.app.constant.AppConst
import io.wanjuan.app.databinding.ItemImportBookBinding
import io.wanjuan.app.utils.ConvertUtils
import io.wanjuan.app.utils.FileDoc
import io.wanjuan.app.utils.gone
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.visible

class ImportBookAdapter(context: Context, val callBack: CallBack) :
    BaseImportBookAdapter<ImportBook>(context, callBack::upCountView) {

    override fun canImport(item: ImportBook) = !item.isDir && !item.isOnBookShelf

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemImportBookBinding,
        item: ImportBook,
        payloads: MutableList<Any>
    ) {
        binding.run {
            if (payloads.isEmpty()) {
                if (item.isDir) {
                    ivIcon.setImageResource(R.drawable.ic_folder)
                    ivIcon.visible()
                    cbSelect.invisible()
                    llBrief.gone()
                    cbSelect.isChecked = false
                } else {
                    if (item.isOnBookShelf) {
                        ivIcon.setImageResource(R.drawable.ic_book_has)
                        ivIcon.visible()
                        cbSelect.invisible()
                    } else {
                        ivIcon.invisible()
                        cbSelect.visible()
                    }
                    llBrief.visible()
                    tvTag.text = item.name.substringAfterLast(".")
                    tvSize.text = ConvertUtils.formatFileSize(item.size)
                    tvDate.text = AppConst.dateFormat.format(item.lastModified)
                    cbSelect.isChecked = selected.contains(item)
                }
                tvName.text = item.name
            } else {
                cbSelect.isChecked = selected.contains(item)
            }
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemImportBookBinding) {
        holder.itemView.setOnClickListener {
            getItem(holder.layoutPosition)?.let {
                if (it.isDir) {
                    callBack.nextDoc(it.file)
                } else if (!it.isOnBookShelf) {
                    toggleSelection(it, holder.layoutPosition)
                } else {
                    /* 点击开始阅读 */
                    callBack.startRead(it.file)
                }
            }
        }
    }

    interface CallBack {
        fun nextDoc(fileDoc: FileDoc)
        fun upCountView()
        fun startRead(fileDoc: FileDoc)
    }

}