package io.wanjuan.app.ui.widget.keyboard

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.PopupWindow
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.KeyboardAssist
import io.wanjuan.app.databinding.ItemFilletTextBinding
import io.wanjuan.app.databinding.PopupKeyboardToolBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.dialogs.selector
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.utils.activity
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.showDialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import splitties.systemservices.layoutInflater

/**
 * 键盘帮助浮窗
 */
class KeyboardToolPop(
    private val context: Context,
    private val scope: CoroutineScope,
    private val rootView: View,
    private val callBack: CallBack
) : PopupWindow(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
    ViewTreeObserver.OnGlobalLayoutListener {

    private val binding = PopupKeyboardToolBinding.inflate(LayoutInflater.from(context))
    private val adapter = Adapter(context)
    var initialPadding = 0

    init {
        contentView = binding.root

        isTouchable = true
        isOutsideTouchable = false
        isFocusable = false
        inputMethodMode = INPUT_METHOD_NEEDED //解决遮盖输入法
        initRecyclerView()
        upAdapterData()
    }

    fun attachToWindow(window: Window) {
        window.decorView.viewTreeObserver.addOnGlobalLayoutListener(this)
        contentView.measure(
            View.MeasureSpec.UNSPECIFIED,
            View.MeasureSpec.UNSPECIFIED,
        )
    }

    override fun onGlobalLayout() {
        if (!rootView.isAttachedToWindow) return
        if (initialPadding == 0) {
            if (isShowing) dismiss()
            rootView.updatePadding(bottom = 0)
            return
        }
        val grid = binding.recyclerView.layoutManager as GridLayoutManager
        val rowLimit = ((rootView.height - initialPadding) / 2 / 44.dpToPx()).coerceAtLeast(1)
        val rows = AppConfig.showBoardLine.coerceIn(1, minOf(5, rowLimit))
        if (rows != grid.spanCount) grid.spanCount = rows
        if (!isShowing) showAtLocation(rootView, Gravity.BOTTOM, 0, 0)
        rootView.updatePadding(bottom = initialPadding + contentView.measuredHeight)
    }

    private fun initRecyclerView() {
        binding.recyclerView.adapter = adapter
        binding.recyclerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isShowing) rootView.updatePadding(bottom = initialPadding + contentView.height)
        }
        fun addAction(icon: Int, label: Int, action: () -> Unit) {
            adapter.addHeaderView { parent ->
                ItemFilletTextBinding.inflate(context.layoutInflater, parent, false).apply {
                    val drawable = AppCompatResources.getDrawable(context, icon)?.mutate()
                    drawable?.setTint(WindowStyle.accent(context))
                    textView.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null)
                    textView.contentDescription = context.getString(label)
                    textView.minHeight = 38.dpToPx()
                    textView.isFocusable = true
                    TooltipCompat.setTooltipText(textView, textView.contentDescription)
                    root.setOnClickListener { action() }
                }
            }
        }
        addAction(R.drawable.ic_lucide_help, R.string.help, ::helpAlert)
        addAction(R.drawable.ic_lucide_undo, R.string.tap_undo, callBack::onUndoClicked)
        addAction(R.drawable.ic_lucide_redo, R.string.editor_redo, callBack::onRedoClicked)
    }

    private fun upAdapterData() {
        scope.launch {
            appDb.keyboardAssistsDao.flowByType(0).catch {
                AppLog.put("键盘帮助浮窗获取数据失败\n${it.localizedMessage}", it)
            }.flowOn(IO).collect {
                adapter.setItems(it)
            }
        }
    }

    private fun helpAlert() {
        val items = arrayListOf(
            SelectItem(context.getString(R.string.assists_key_config), "keyConfig")
        )
        items.addAll(callBack.helpActions())
        context.selector(context.getString(R.string.help), items) { _, selectItem, _ ->
            when (selectItem.value) {
                "keyConfig" -> config()
                else -> callBack.onHelpActionSelect(selectItem.value)
            }
        }
    }

    private fun config() {
        contentView.activity?.showDialogFragment(KeyboardAssistsConfig())
    }

    inner class Adapter(context: Context) :
        RecyclerAdapter<KeyboardAssist, ItemFilletTextBinding>(context) {

        private val itemClickListener = View.OnClickListener { view ->
            val holder = view.tag as? ItemViewHolder
            holder?.let {
                val position = holder.layoutPosition
                if (position != RecyclerView.NO_POSITION) {
                    getItemByLayoutPosition(position)?.let { item ->
                        callBack.sendText(item.value)
                    }
                }
            }
        }

        override fun getViewBinding(parent: ViewGroup): ItemFilletTextBinding {
            return ItemFilletTextBinding.inflate(inflater, parent, false)
        }

        override fun convert(
            holder: ItemViewHolder,
            binding: ItemFilletTextBinding,
            item: KeyboardAssist,
            payloads: MutableList<Any>
        ) {
            binding.run {
                textView.minHeight = 38.dpToPx()
                textView.text = item.key
            }
        }

        override fun registerListener(holder: ItemViewHolder, binding: ItemFilletTextBinding) {
            holder.itemView.tag = holder
            holder.itemView.setOnClickListener(itemClickListener)
        }
    }

    interface CallBack {

        fun helpActions(): List<SelectItem<String>> = arrayListOf()

        fun onHelpActionSelect(action: String)

        fun sendText(text: String)

        fun onUndoClicked()
        fun onRedoClicked()
    }

}
