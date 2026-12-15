package io.wanjuan.app.ui.book.search

import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.lib.dialogs.alert
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SearchView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.base.adapter.ItemViewHolder
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.databinding.DialogSearchScopeBinding
import io.wanjuan.app.databinding.ItemCheckBoxBinding
import io.wanjuan.app.databinding.ItemRadioButtonBinding
import io.wanjuan.app.help.source.BookSourcePrioritySorter
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.flowWithLifecycleAndDatabaseChange
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchScopeDialog : BaseDialogFragment(R.layout.dialog_search_scope) {

    private val binding by viewBinding(DialogSearchScopeBinding::bind)
    private var sourceFlowJob: Job? = null
    val callback: Callback get() = parentFragment as? Callback ?: activity as Callback
    var groups: List<String> = emptyList()
    val screenSources = arrayListOf<BookSourcePart>()
    var screenText: String? = null

    val adapter by lazy {
        RecyclerAdapter()
    }

    override fun onStart() {
        super.onStart()
        setLayout(0.9f, 0.8f)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.rgScope.background = UiCorner.opaqueRounded(
            requireContext().getCompatColor(R.color.background_menu), UiCorner.scaledDp(12f)
        )
        binding.recyclerView.adapter = adapter
        initMenu()
        initSearchView()
        val selected = SearchScope(arguments?.getString("scope").orEmpty())
        adapter.selectGroups.addAll(savedInstanceState?.getStringArrayList("groups")
            ?: if (selected.isSource()) emptyList() else selected.displayNames)
        adapter.selectedUrl = if (savedInstanceState == null) selected.sourceUrl else savedInstanceState.getString("source")
        binding.rbSource.setText(R.string.search_once_label)
        if (savedInstanceState?.getBoolean("bySource") ?: selected.isSource()) binding.rbSource.isChecked = true
        binding.toolBar.menu.findItem(R.id.menu_screen)?.isVisible = binding.rbSource.isChecked
        initOtherView()
        initData()
    }

    private fun initMenu() {
        binding.toolBar.inflateMenu(R.menu.book_search_scope)
        binding.toolBar.menu.applyTint(requireContext())
    }

    private fun initSearchView() {
        val searchView = binding.toolBar.menu.findItem(R.id.menu_screen).actionView as SearchView
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                return false
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                screenText = newText
                upData()
                return false
            }

        })
    }

    private fun initOtherView() {
        binding.rgScope.setOnCheckedChangeListener { _, checkedId ->
            binding.toolBar.menu.findItem(R.id.menu_screen)?.isVisible = checkedId == R.id.rb_source
            upData()
        }
        binding.tvCancel.setOnClickListener {
            dismiss()
        }
        binding.tvAllSource.setOnClickListener {
            callback.onSearchScopeOk(SearchScope(""))
            dismiss()
        }
        binding.tvOk.setOnClickListener {
            if (binding.rbGroup.isChecked) {
                val chosen = adapter.selectGroups.filter { it in groups }
                if (chosen.isEmpty()) {
                    requireContext().toastOnUi(R.string.search_choose_first)
                    return@setOnClickListener
                }
                callback.onSearchScopeOk(SearchScope(chosen))
            } else {
                val source = screenSources.firstOrNull { it.bookSourceUrl == adapter.selectedUrl }
                if (source == null) {
                    requireContext().toastOnUi(R.string.search_choose_first)
                    return@setOnClickListener
                }
                if (!source.enabled) {
                    requireContext().alert(getString(R.string.search_range),
                        getString(R.string.search_disabled_confirm, source.bookSourceName)) {
                        positiveButton(R.string.search_use_once) {
                            callback.onSearchScopeOk(SearchScope(source), allowDisabled = true)
                            dismiss()
                        }
                        cancelButton()
                    }
                    return@setOnClickListener
                }
                callback.onSearchScopeOk(SearchScope(source))
            }
            dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("groups", ArrayList(adapter.selectGroups))
        outState.putString("source", adapter.selectedUrl)
        outState.putBoolean("bySource", binding.rbSource.isChecked)
        super.onSaveInstanceState(outState)
    }

    private fun initData() {
        viewLifecycleOwner.lifecycleScope.launch {
            groups = withContext(IO) {
                appDb.bookSourceDao.allEnabledGroups()
            }
            upData()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun upData() {
        if (binding.rbSource.isChecked) {
            upBookSource(screenText)
        } else {
            sourceFlowJob?.cancel()
            adapter.notifyDataSetChanged()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun upBookSource(searchKey: String? = null) {
        sourceFlowJob?.cancel()
        sourceFlowJob = viewLifecycleOwner.lifecycleScope.launch {
            when {
                searchKey.isNullOrEmpty() -> {
                    appDb.bookSourceDao.flowAll()
                }

                else -> {
                    appDb.bookSourceDao.flowSearch(searchKey)
                }
            }.map { data ->
                BookSourcePrioritySorter.sortByPriority(data)
            }.flowWithLifecycleAndDatabaseChange(
                lifecycle,
                table = AppDatabase.BOOK_SOURCE_TABLE_NAME
            ).catch {
                AppLog.put("多分组/书源界面更新书源出错", it)
            }.flowOn(IO).conflate().collect { sources ->
                screenSources.clear()
                screenSources.addAll(sources)
                adapter.notifyDataSetChanged()
                delay(500)
            }
        }
    }

    inner class RecyclerAdapter : RecyclerView.Adapter<ItemViewHolder>() {

        val selectGroups = arrayListOf<String>()
        var selectedUrl: String? = null

        override fun getItemViewType(position: Int): Int {
            return if (binding.rbSource.isChecked) {
                1
            } else {
                0
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
            return if (viewType == 1) {
                ItemViewHolder(ItemRadioButtonBinding.inflate(layoutInflater, parent, false))
            } else {
                ItemViewHolder(ItemCheckBoxBinding.inflate(layoutInflater, parent, false))
            }
        }

        override fun onBindViewHolder(
            holder: ItemViewHolder,
            position: Int,
            payloads: MutableList<Any>
        ) {
            if (payloads.isEmpty()) {
                super.onBindViewHolder(holder, position, payloads)
            } else {
                when (holder.binding) {
                    is ItemCheckBoxBinding -> {
                        groups.getOrNull(position)?.let {
                            holder.binding.checkBox.isChecked = selectGroups.contains(it)
                            holder.binding.checkBox.text = it
                        }
                    }

                    is ItemRadioButtonBinding -> {
                        screenSources.getOrNull(position)?.let {
                            holder.binding.radioButton.isChecked = selectedUrl == it.bookSourceUrl
                            holder.binding.radioButton.text = if (it.enabled) it.bookSourceName else getString(R.string.search_disabled_label, it.bookSourceName)
                        }
                    }
                }
            }
        }

        override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
            when (holder.binding) {
                is ItemCheckBoxBinding -> {
                    groups.getOrNull(position)?.let {
                        holder.binding.checkBox.isChecked = selectGroups.contains(it)
                        holder.binding.checkBox.text = it
                        holder.binding.checkBox.setOnUserCheckedChangeListener { isChecked ->
                            if (isChecked) {
                                selectGroups.add(it)
                            } else {
                                selectGroups.remove(it)
                            }
                            holder.itemView.post {
                                notifyItemRangeChanged(0, itemCount, "up")
                            }
                        }
                    }
                }

                is ItemRadioButtonBinding -> {
                    screenSources.getOrNull(position)?.let {
                        holder.binding.radioButton.isChecked = selectedUrl == it.bookSourceUrl
                        holder.binding.radioButton.text = if (it.enabled) it.bookSourceName else getString(R.string.search_disabled_label, it.bookSourceName)
                        holder.binding.radioButton.setOnUserCheckedChangeListener { isChecked ->
                            if (isChecked) {
                                selectedUrl = it.bookSourceUrl
                            }
                            holder.itemView.post {
                                notifyItemRangeChanged(0, itemCount, "up")
                            }
                        }
                    }
                }
            }
        }

        override fun getItemCount(): Int {
            return if (binding.rbSource.isChecked) {
                screenSources.size
            } else {
                groups.size
            }
        }

    }

    interface Callback {

        /**
         * 搜索范围确认
         */
        fun onSearchScopeOk(searchScope: SearchScope, allowDisabled: Boolean = false)

    }

}
