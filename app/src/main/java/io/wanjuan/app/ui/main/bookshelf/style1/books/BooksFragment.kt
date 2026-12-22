package io.wanjuan.app.ui.main.bookshelf.style1.books

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.isGone
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.Adapter.StateRestorationPolicy
import io.wanjuan.app.R
import io.wanjuan.app.ui.main.bookshelf.ShelfFilter
import io.wanjuan.app.base.BaseFragment
import io.wanjuan.app.constant.AppConst
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.databinding.FragmentBooksBinding
import io.wanjuan.app.help.book.BookTagHelper
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.sync.SyncManager
import io.wanjuan.app.ui.book.info.BookInfoActivity
import io.wanjuan.app.ui.main.bookshelf.BookSeries
import io.wanjuan.app.ui.main.bookshelf.ShelfSpacingDecoration
import io.wanjuan.app.ui.main.bookshelf.ShelfSeries
import io.wanjuan.app.ui.main.bookshelf.showSeries
import io.wanjuan.app.ui.main.MainViewModel
import io.wanjuan.app.utils.cnCompare
import io.wanjuan.app.utils.applyMainBottomBarPadding
import io.wanjuan.app.utils.flowWithLifecycleAndDatabaseChangeFirst
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.ui.main.bookshelf.openShelfSheet
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.max

/**
 * 书架界面
 */
class BooksFragment() : BaseFragment(R.layout.fragment_books),
    BaseBooksAdapter.CallBack {

    constructor(position: Int, group: BookGroup) : this() {
        val bundle = Bundle()
        bundle.putInt("position", position)
        bundle.putLong("groupId", group.groupId)
        bundle.putInt("bookSort", group.getRealBookSort())
        bundle.putBoolean("enableRefresh", group.enableRefresh)
        bundle.putBoolean("onlyUpdateRead", group.onlyUpdateRead)
        arguments = bundle
    }

    private val binding by viewBinding(FragmentBooksBinding::bind)
    private val activityViewModel by activityViewModels<MainViewModel>()
    private var bookshelfLayout = AppConfig.bookshelfLayout
    private lateinit var booksAdapter: BaseBooksAdapter<*>
    private var visibleBooks: List<Book> = emptyList()
    private var booksFlowJob: Job? = null
    var position = 0
        private set
    var groupId = -1L
        private set
    var bookSort = 0
        private set
    private var upLastUpdateTimeJob: Job? = null
    private var enableRefresh = true
    private var onlyUpdateRead = false
    private var bookTagFilter = ""
    private var bookshelfMargin = AppConfig.bookshelfMargin

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        arguments?.let {
            position = it.getInt("position", 0)
            groupId = it.getLong("groupId", -1)
            bookSort = it.getInt("bookSort", 0)
            enableRefresh = it.getBoolean("enableRefresh", true)
            onlyUpdateRead = it.getBoolean("onlyUpdateRead", false)
            binding.refreshLayout.isEnabled = enableRefresh || SyncManager.isEnabled
        }
        initRecyclerView()
        upRecyclerData()
    }

    private fun initRecyclerView() {
        booksAdapter = createBooksAdapter(bookshelfLayout)
        binding.rvBookshelf.setEdgeEffectColor(primaryColor)
        binding.rvBookshelf.clipToPadding = true
        binding.rvBookshelf.applyMainBottomBarPadding()
        upFastScrollerBar()
        updateLastRefreshTime()
        binding.refreshLayout.setPullContent(
            binding.rvBookshelf,
            binding.tvLastRefresh,
            ::updateLastRefreshTime,
            binding.tvSyncStatus
        )
        binding.refreshLayout.setOnRefreshListener {
            binding.refreshLayout.isRefreshing = false
            activityViewModel.refreshBookshelf(
                groupId, visibleBooks, onlyUpdateRead, bookTagFilter, enableRefresh
            )
        }
        activityViewModel.bookshelfRefreshStatus.observe(viewLifecycleOwner) { state ->
            binding.tvSyncStatus.text = state.message
            binding.tvSyncStatus.isGone = state.message.isBlank()
            updateLastRefreshTime()
        }
        updateLayoutManager()
        booksAdapter.stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
        binding.rvBookshelf.adapter = booksAdapter
        binding.rvBookshelf.addItemDecoration(ShelfSpacingDecoration { bookshelfMargin })
        startLastUpdateTimeJob()
    }

    private fun updateLastRefreshTime() {
        val lastRefreshTime = LocalConfig.bookshelfLastSuccessTime
        binding.tvLastRefresh.text = if (lastRefreshTime > 0L) {
            getString(
                R.string.bookshelf_last_success_time,
                AppConst.dateFormat.format(Date(lastRefreshTime))
            )
        } else {
            getString(R.string.bookshelf_last_success_never)
        }
        val attempted = LocalConfig.bookshelfLastRefreshTime
        if (attempted > lastRefreshTime) {
            binding.tvLastRefresh.append("\n" + getString(
                R.string.bookshelf_last_attempt_time, AppConst.dateFormat.format(Date(attempted))
            ))
        }
    }

    private fun createBooksAdapter(layout: Int): BaseBooksAdapter<*> {
        return when (layout) {
            0 -> BooksAdapterList(requireContext(), this, this, viewLifecycleOwner.lifecycle)
            1 -> BooksAdapterList(requireContext(), this, this, viewLifecycleOwner.lifecycle, compact = true)
            else -> BooksAdapterGrid(requireContext(), this)
        }
    }

    private fun updateLayoutManager() {
        if (bookshelfLayout >= 2) {
            val layoutManager = binding.rvBookshelf.layoutManager
            if (layoutManager is GridLayoutManager) {
                layoutManager.spanCount = bookshelfLayout
            } else {
                binding.rvBookshelf.layoutManager = GridLayoutManager(context, bookshelfLayout)
            }
        } else {
            if (binding.rvBookshelf.layoutManager !is LinearLayoutManager ||
                binding.rvBookshelf.layoutManager is GridLayoutManager
            ) {
                binding.rvBookshelf.layoutManager = LinearLayoutManager(context)
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun updateBookshelfLayout(layout: Int) {
        val newLayout = layout.coerceAtLeast(0)
        if (bookshelfLayout == newLayout) return
        val oldLayout = bookshelfLayout
        val oldItems = if (::booksAdapter.isInitialized) {
            booksAdapter.getItems()
        } else {
            emptyList()
        }
        bookshelfLayout = newLayout
        if (view == null) return
        updateLayoutManager()
        val adapterTypeChanged = oldLayout < 2 || newLayout < 2
        if (adapterTypeChanged && ::booksAdapter.isInitialized) {
            booksAdapter = createBooksAdapter(newLayout).apply {
                stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
            }
            binding.rvBookshelf.adapter = booksAdapter
            booksAdapter.setItems(oldItems)
        } else if (::booksAdapter.isInitialized) {
            booksAdapter.notifyDataSetChanged()
        }
        binding.rvBookshelf.invalidateItemDecorations()
        startLastUpdateTimeJob()
    }

    fun updateBookshelfSpacing(spacing: Int) {
        val newSpacing = spacing.coerceIn(0, 60)
        if (bookshelfMargin == newSpacing) return
        bookshelfMargin = newSpacing
        if (view == null) return
        binding.rvBookshelf.invalidateItemDecorations()
    }

    private fun upFastScrollerBar() {
        val showBookshelfFastScroller = AppConfig.showBookshelfFastScroller
        binding.rvBookshelf.setFastScrollEnabled(showBookshelfFastScroller)
        if (showBookshelfFastScroller) {
            binding.rvBookshelf.scrollBarSize = 0
        } else {
            binding.rvBookshelf.scrollBarSize =
                ViewConfiguration.get(requireContext()).scaledScrollBarSize
        }
    }

    fun upBookSort(sort: Int) {
        binding.root.post {
            arguments?.putInt("bookSort", sort)
            bookSort = sort
            upRecyclerData()
        }
    }

    fun setEnableRefresh(enable: Boolean) {
        enableRefresh = enable
        binding.refreshLayout.isEnabled = enable || SyncManager.isEnabled
    }

    private var shelfFilter = ShelfFilter.ALL

    internal fun setShelfFilter(filter: ShelfFilter) {
        if (shelfFilter == filter) return
        shelfFilter = filter
        if (view != null) upRecyclerData()
    }

    fun setBookTagFilter(tag: String) {
        val normalized = tag.trim()
        if (bookTagFilter == normalized) return
        bookTagFilter = normalized
        upRecyclerData()
    }

    /**
     * 更新书籍列表信息
     */
    private fun upRecyclerData() {
        booksFlowJob?.cancel()
        booksFlowJob = viewLifecycleOwner.lifecycleScope.launch {
            appDb.bookDao.flowByGroup(groupId).map { list ->
                //排序
                when (bookSort) {
                    1 -> list.sortedByDescending { it.latestChapterTime }
                    2 -> list.sortedWith { o1, o2 ->
                        o1.name.cnCompare(o2.name)
                    }

                    3 -> list.sortedBy { it.order }

                    // 综合排序 issue #3192
                    4 -> list.sortedByDescending {
                        max(it.latestChapterTime, it.durChapterTime)
                    }
                    // 按作者排序
                    5 -> list.sortedWith { o1, o2 ->
                        o1.author.cnCompare(o2.author)
                    }

                    else -> list.sortedByDescending { it.durChapterTime }
                }
            }.map { list ->
                val filteredList = list.filter {
                    shelfFilter.accepts(it) && (bookTagFilter.isBlank() || it.hasCustomTag(bookTagFilter))
                }
                Triple(list, filteredList, ShelfSeries.fold(filteredList))
            }.flowWithLifecycleAndDatabaseChangeFirst(
                viewLifecycleOwner.lifecycle,
                Lifecycle.State.RESUMED,
                AppDatabase.BOOK_TABLE_NAME
            ).catch {
                AppLog.put("书架更新出错", it)
            }.conflate().flowOn(Dispatchers.Default).collect { (allBooks, list, rows) ->
                (parentFragment as? io.wanjuan.app.ui.main.bookshelf.style1.BookshelfFragment1)
                    ?.onBooksChanged(groupId, allBooks)
                visibleBooks = list
                binding.tvEmptyMsg.isGone = rows.isNotEmpty()
                if (rows.isEmpty()) binding.tvEmptyMsg.setText(
                    if (allBooks.isEmpty()) R.string.bookshelf_empty else R.string.shelf_no_matches
                )
                binding.refreshLayout.isEnabled = enableRefresh || SyncManager.isEnabled
                booksAdapter.setItems(rows)
                delay(100)
            }
        }
    }

    private fun startLastUpdateTimeJob() {
        upLastUpdateTimeJob?.cancel()
        if (!AppConfig.showLastUpdateTime || bookshelfLayout >= 2) {
            return
        }
        upLastUpdateTimeJob = viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    booksAdapter.upLastUpdateTime()
                    delay(30 * 1000)
                }
            }
        }
    }

    fun getBooks(): List<Book> {
        return visibleBooks
    }

    private fun Book.hasCustomTag(tag: String): Boolean {
        return BookTagHelper.has(customTag, tag)
    }

    fun gotoTop() {
        if (AppConfig.isEInkMode) {
            binding.rvBookshelf.scrollToPosition(0)
        } else {
            binding.rvBookshelf.smoothScrollToPosition(0)
        }
    }

    fun getBooksCount(): Int {
        return visibleBooks.size
    }

    override fun onDestroyView() {
        binding.rvBookshelf.adapter = null
        super.onDestroyView()
    }

    override fun openSeries(series: BookSeries, details: Boolean) {
        requireContext().showSeries(series, if (details) ::openBookInfo else ::open)
    }

    override fun open(book: Book) {
        openShelfSheet(book)
    }

    override fun openBookInfo(book: Book) {
        startActivity<BookInfoActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
        }
    }

    override fun isUpdate(bookUrl: String): Boolean {
        return activityViewModel.isUpdate(bookUrl)
    }

    override fun isWaitingUpdate(bookUrl: String): Boolean {
        return activityViewModel.isWaitingUpdate(bookUrl)
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun observeLiveBus() {
        super.observeLiveBus()
        observeEvent<String>(EventBus.UP_BOOKSHELF) {
            booksAdapter.notification(it)
        }
        observeEvent<String>(EventBus.BOOKSHELF_REFRESH) {
            booksAdapter.notifyDataSetChanged()
            startLastUpdateTimeJob()
            upFastScrollerBar()
        }
    }
}
