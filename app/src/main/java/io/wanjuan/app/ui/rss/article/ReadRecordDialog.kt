package io.wanjuan.app.ui.rss.article

import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.data.appDb
import android.content.Context
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.base.adapter.RecyclerAdapter
import io.wanjuan.app.data.entities.RssReadRecord
import io.wanjuan.app.databinding.DialogRecyclerViewBinding
import io.wanjuan.app.databinding.ItemRssReadRecordBinding
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.ui.rss.read.ReadRss
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class ReadRecordDialog() : BaseDialogFragment(R.layout.dialog_recycler_view),
    Toolbar.OnMenuItemClickListener {

    constructor(origin: String?, sourceName: String?) : this() {
        arguments = Bundle().apply {
            putString("origin", origin)
            putString("name", sourceName)
        }
    }

    private val origin get() = arguments?.getString("origin")?.takeIf { it.isNotBlank() }
    private var allSources = false
    private var request = 0
    private val binding by viewBinding(DialogRecyclerViewBinding::bind)
    private val adapter by lazy {
        ReadRecordAdapter(requireContext())
    }

    override fun onStart() {
        super.onStart()
        setLayout(0.9f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.run {
            toolBar.setBackgroundColor(primaryColor)
            toolBar.setTitle(R.string.rss_article_history)
            toolBar.inflateMenu(R.menu.rss_read_record)
            toolBar.setOnMenuItemClickListener(this@ReadRecordDialog)
            recyclerView.layoutManager = LinearLayoutManager(requireContext())
            recyclerView.adapter = adapter
        }
        allSources = savedInstanceState?.getBoolean("allSources") == true && origin != null
        loadHistory()
        adapter.setOnRecordClickListener(object : OnRecordClickListener {
            override fun onRecordClick(record: RssReadRecord?) {
                record?.let { ReadRss.readRss(activity as AppCompatActivity, it)}
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("allSources", allSources)
        super.onSaveInstanceState(outState)
    }

    private fun label(all: Boolean) = if (all) getString(R.string.rss_all_history)
        else arguments?.getString("name")?.takeIf { it.isNotBlank() } ?: origin.orEmpty()

    private fun loadHistory() {
        val toolbar = binding.toolBar
        val source = origin
        val all = allSources
        toolbar.menu.findItem(R.id.menu_clear).isEnabled = false
        toolbar.menu.findItem(R.id.menu_history_scope).apply {
            isEnabled = source != null
            setTitle(if (all) R.string.rss_this_history else R.string.rss_all_history)
        }
        toolbar.subtitle = if (source == null) getString(R.string.rss_history_missing) else label(all)
        if (source == null) return
        val token = ++request
        viewLifecycleOwner.lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val dao = appDb.rssReadRecordDao
                if (all) dao.getRecords() else dao.getRecordsByOrigin(source)
            }
            if (request != token) return@launch
            adapter.setItems(rows)
            toolbar.menu.findItem(R.id.menu_clear).isEnabled = rows.isNotEmpty()
        }
    }

    override fun onMenuItemClick(item: MenuItem?): Boolean {
        val source = origin ?: return false
        when (item?.itemId) {
            R.id.menu_history_scope -> {
                allSources = !allSources
                adapter.clearItems()
                loadHistory()
            }
            R.id.menu_clear -> {
                val all = allSources
                val count = adapter.itemCount
                if (count == 0) return false
                requireContext().alert(getString(R.string.rss_article_history),
                    getString(R.string.rss_history_clear, label(all), count)) {
                    noButton()
                    yesButton {
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    val dao = appDb.rssReadRecordDao
                                    if (all) dao.deleteAllRecord() else dao.deleteRecordsByOrigin(source)
                                }
                            }.onFailure {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                requireContext().toastOnUi(R.string.rss_history_problem)
                            }
                            loadHistory()
                        }
                    }
                }
            }
            else -> return false
        }
        return true
    }

    inner class ReadRecordAdapter(context: Context) :
        RecyclerAdapter<RssReadRecord, ItemRssReadRecordBinding>(context) {

        private var recordClickListener: OnRecordClickListener? = null
        fun setOnRecordClickListener(listener: OnRecordClickListener) {
            this.recordClickListener = listener
        }

        override fun getViewBinding(parent: ViewGroup): ItemRssReadRecordBinding {
            return ItemRssReadRecordBinding.inflate(inflater, parent, false)
        }

        override fun convert(
            holder: ItemViewHolder,
            binding: ItemRssReadRecordBinding,
            item: RssReadRecord,
            payloads: MutableList<Any>
        ) {
            binding.textTitle.text = item.title
            binding.textRecord.text = item.record
        }

        override fun registerListener(holder: ItemViewHolder, binding: ItemRssReadRecordBinding) {
            binding.textTitle.setOnClickListener {
                recordClickListener?.onRecordClick(getItem(holder.bindingAdapterPosition))
                dismiss()
            }
        }

    }

    interface OnRecordClickListener {
        fun onRecordClick(record: RssReadRecord?)
    }

}