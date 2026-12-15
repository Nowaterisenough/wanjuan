package io.wanjuan.app.ui.book.toc.rule

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.TxtTocRule
import io.wanjuan.app.databinding.DialogTocRegexBinding
import io.wanjuan.app.databinding.ItemTocRegexBinding
import io.wanjuan.app.lib.theme.backgroundColor
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.model.localBook.TextFile
import io.wanjuan.app.ui.widget.recycler.VerticalDivider
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * txt目录规则
 */
class TxtTocRuleDialog() : BaseDialogFragment(R.layout.dialog_toc_regex) {

    constructor(tocRegex: String?) : this() {
        arguments = Bundle().apply {
            putString("tocRegex", tocRegex)
        }
    }

    private val binding by viewBinding(DialogTocRegexBinding::bind)
    private val adapter by lazy { TocRegexAdapter(requireContext()) }
    private var selectedId: Long? = null

    override fun onStart() {
        super.onStart()
        setLayout(0.9f, 0.8f)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolBar.setBackgroundColor(primaryColor)
        savedInstanceState?.let {
            if (it.containsKey("selectedId")) selectedId = it.getLong("selectedId")
        }
        binding.toolBar.setTitle(R.string.txt_select_book_rule)
        binding.tvManageRules.setOnClickListener { startActivity<TxtTocRuleActivity>() }
        initView()
        initData()
    }

    private fun initView() = binding.run {
        recyclerView.addItemDecoration(VerticalDivider(requireContext()))
        recyclerView.adapter = adapter
        tvCancel.setOnClickListener {
            dismissAllowingStateLoss()
        }
        tvOk.isEnabled = false
        tvOk.setOnClickListener {
            adapter.getItems().forEach { tocRule ->
                if (selectedId == tocRule.id) {
                    val callBack = activity as? CallBack
                    callBack?.onTocRegexDialogResult(tocRule.rule + TextFile.spaceChars + tocRule.replacement)
                    dismissAllowingStateLoss()
                    return@setOnClickListener
                }
            }
        }
    }

    private fun initData() {
        viewLifecycleOwner.lifecycleScope.launch {
            appDb.txtTocRuleDao.observeAll().catch {
                AppLog.put("TXT目录规则对话框获取数据失败\n${it.localizedMessage}", it)
            }.flowOn(IO).conflate().collect { tocRules ->
                if (tocRules.none { it.id == selectedId }) {
                    val current = arguments?.getString("tocRegex")
                    selectedId = tocRules.firstOrNull {
                        current == it.rule + TextFile.spaceChars + it.replacement
                    }?.id
                }
                binding.tvOk.isEnabled = selectedId != null
                adapter.setItems(tocRules, TxtTocRuleDiff)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        adapter.upResumed(true)
    }

    override fun onPause() {
        adapter.upResumed(false)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        selectedId?.let { outState.putLong("selectedId", it) }
        super.onSaveInstanceState(outState)
    }

    private inner class TocRegexAdapter(context: Context) :
        RecyclerAdapter<TxtTocRule, ItemTocRegexBinding>(context) {
        override fun getViewBinding(parent: ViewGroup) =
            ItemTocRegexBinding.inflate(inflater, parent, false)

        override fun convert(
            holder: ItemViewHolder,
            binding: ItemTocRegexBinding,
            item: TxtTocRule,
            payloads: MutableList<Any>
        ) {
            binding.root.setBackgroundColor(context.backgroundColor)
            binding.rbRegexName.text = item.name
            binding.titleExample.text = item.example
            binding.rbRegexName.isChecked = item.id == selectedId
        }

        override fun registerListener(holder: ItemViewHolder, binding: ItemTocRegexBinding) {
            binding.root.setOnClickListener {
                val item = getItem(holder.layoutPosition) ?: return@setOnClickListener
                val previous = getItems().indexOfFirst { it.id == selectedId }
                selectedId = item.id
                this@TxtTocRuleDialog.binding.tvOk.isEnabled = true
                if (previous >= 0) notifyItemChanged(previous)
                notifyItemChanged(holder.layoutPosition)
            }
            binding.rbRegexName.setOnClickListener { binding.root.performClick() }
        }
    }

    interface CallBack {
        fun onTocRegexDialogResult(tocRegex: String) {}
    }

}
