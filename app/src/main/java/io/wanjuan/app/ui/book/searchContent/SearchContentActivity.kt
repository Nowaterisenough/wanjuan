package io.wanjuan.app.ui.book.searchContent

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText
import androidx.activity.viewModels
import androidx.appcompat.widget.SearchView
import androidx.core.view.allViews
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.databinding.ActivitySearchContentBinding
import io.wanjuan.app.help.IntentData
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.ui.widget.recycler.UpLinearLayoutManager
import io.wanjuan.app.ui.widget.recycler.VerticalDivider
import io.wanjuan.app.utils.applyNavigationBarMargin
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.invisible
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.showSoftInput
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import io.wanjuan.app.utils.visible
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class SearchContentActivity :
    VMBaseActivity<ActivitySearchContentBinding, SearchContentViewModel>(),
    SearchContentAdapter.Callback {

    override val binding by viewBinding(ActivitySearchContentBinding::inflate)
    override val viewModel by viewModels<SearchContentViewModel>()
    private val adapter by lazy { SearchContentAdapter(this, this) }
    private val mLayoutManager by lazy { UpLinearLayoutManager(this) }
    private val searchView: SearchView by lazy {
        binding.titleBar.findViewById(R.id.search_view)
    }
    private var durChapterIndex = 0
    private var searchJob: Job? = null
    private val options get() = ContentSearchOptions.current(viewModel.bookUrl)

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        binding.llSearchBaseInfo.setBackgroundResource(R.drawable.bg_search_glass_panel)
        binding.llSearchBaseInfo.applyNavigationBarMargin()
        binding.tvCurrentSearchInfo.setTextColor(primaryTextColor)
        binding.ivSearchContentTop.setColorFilter(primaryTextColor)
        binding.ivSearchContentBottom.setColorFilter(primaryTextColor)
        val searchResultList = IntentData.get<List<SearchResult>>("searchResultList")?.toList()
        val position = intent.getIntExtra("searchResultIndex", 0)
        val noSearchResult = searchResultList == null
        initSearchView(noSearchResult)
        initRecyclerView()
        initView()
        val bookUrl = intent.getStringExtra("bookUrl") ?: return
        viewModel.initBook(bookUrl) {
            initSearchResultList(searchResultList, position)
            initBook(noSearchResult)
        }
    }

    private val scopes = listOf(R.id.scope_entire, R.id.scope_before, R.id.scope_after, R.id.scope_chapter)

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.content_search, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        menu.findItem(scopes[ContentSearchRange.saved(this).ordinal])?.isChecked = true
        menu.findItem(R.id.menu_enable_replace)?.isChecked = options.original
        menu.findItem(R.id.menu_enable_regex)?.isChecked = options.regex
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId in scopes) {
            ContentSearchRange.entries[scopes.indexOf(item.itemId)].remember(this)
            item.isChecked = true
            startContentSearch(searchView.query.toString().trim())
            return true
        }
        val next = when (item.itemId) {
            R.id.menu_enable_replace -> options.copy(original = !options.original)
            R.id.menu_enable_regex -> options.copy(regex = !options.regex)
            else -> return super.onCompatOptionsItemSelected(item)
        }
        ContentSearchOptions.update(viewModel.bookUrl, next)
        item.isChecked = !item.isChecked
        startContentSearch(searchView.query.toString().trim())
        return true
    }

    private fun initSearchResultList(list: List<SearchResult>?, position: Int) {
        list ?: return
        viewModel.searchResultList.clear()
        viewModel.searchResultList.addAll(list)
        adapter.setItems(list)
        binding.recyclerView.scrollToPosition(position)
    }

    private fun initSearchView(requestFocus: Boolean) {
        searchView.applyTint(primaryTextColor)
        searchView.isSubmitButtonEnabled = true
        searchView.queryHint = getString(R.string.search)
        if (requestFocus) searchView.isIconified = false
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                startContentSearch(query.trim())
                searchView.clearFocus()
                return false
            }

            override fun onQueryTextChange(newText: String): Boolean {
                return false
            }
        })
    }

    private fun initRecyclerView() {
        binding.recyclerView.layoutManager = mLayoutManager
        binding.recyclerView.addItemDecoration(VerticalDivider(this))
        binding.recyclerView.adapter = adapter
    }

    private fun initView() {
        binding.ivSearchContentTop.setOnClickListener {
            mLayoutManager.scrollToPositionWithOffset(0, 0)
        }
        binding.ivSearchContentBottom.setOnClickListener {
            if (adapter.itemCount > 0) {
                mLayoutManager.scrollToPositionWithOffset(adapter.itemCount - 1, 0)
            }
        }
        binding.tvCurrentSearchInfo.setOnClickListener {
            searchView.allViews.forEach { view ->
                if (view is EditText) {
                    view.showSoftInput()
                    return@setOnClickListener
                }
            }
        }
        binding.fbStop.setOnClickListener {
            searchJob?.cancel()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initBook(submit: Boolean = true) {
        binding.tvCurrentSearchInfo.text =
            this.getString(R.string.search_content_size) + ": ${viewModel.searchResultList.size}"
        viewModel.book?.let {
            durChapterIndex = intent.getIntExtra("currentChapter", it.durChapterIndex)
            intent.getStringExtra("searchWord")?.let { searchWord ->
                searchView.setQuery(searchWord, submit)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun startContentSearch(query: String) {
        val book = viewModel.book ?: return
        searchJob?.cancel()
        searchJob = null
        adapter.clearItems()
        viewModel.searchResultList.clear()
        binding.refreshProgressBar.isAutoLoading = false
        binding.fbStop.invisible()
        binding.tvCurrentSearchInfo.text = ""
        if (query.isBlank()) return
        val search = try {
            ContentSearch(query, options, ContentSearchRange.saved(this), durChapterIndex,
                intent.getIntExtra("currentOffset", book.durChapterPos))
        } catch (_: IllegalArgumentException) {
            binding.tvCurrentSearchInfo.setText(R.string.expression_invalid)
            return
        }
        binding.refreshProgressBar.isAutoLoading = true
        binding.fbStop.visible()
        searchJob = lifecycleScope.launch {
            try {
                withContext(IO) {
                    search.scan(book) { hits ->
                        withContext(kotlinx.coroutines.Dispatchers.Main) {
                            viewModel.searchResultList.addAll(hits)
                            adapter.addItems(hits)
                            binding.tvCurrentSearchInfo.text =
                                getString(R.string.search_content_size) + " " + viewModel.searchResultList.size
                        }
                    }
                }
                if (viewModel.searchResultList.isEmpty()) {
                    adapter.addItem(SearchResult(resultText = getString(R.string.search_content_empty)))
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                AppLog.put("全文搜索出错", error)
                binding.tvCurrentSearchInfo.setText(R.string.reader_search_failed)
            } finally {
                if (searchJob == coroutineContext[Job]) {
                    binding.fbStop.invisible()
                    binding.refreshProgressBar.isAutoLoading = false
                }
            }
        }
    }

    override fun openSearchResult(searchResult: SearchResult, index: Int) {
        searchJob?.cancel()
        postEvent(EventBus.SEARCH_RESULT, viewModel.searchResultList as List<SearchResult>)
        val searchData = Intent()
        val key = System.currentTimeMillis()
        IntentData.put("searchResult$key", searchResult)
        IntentData.put("searchResultList$key", viewModel.searchResultList)
        searchData.putExtra("key", key)
        searchData.putExtra("index", index)
        setResult(RESULT_OK, searchData)
        finish()
    }

    override fun durChapterIndex(): Int {
        return durChapterIndex
    }

}
