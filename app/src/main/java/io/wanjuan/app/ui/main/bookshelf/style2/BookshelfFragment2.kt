package io.wanjuan.app.ui.main.bookshelf.style2

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.core.view.isGone
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.applyMistHeader
import io.wanjuan.app.ui.main.bookshelf.ShelfFilter
import io.wanjuan.app.ui.main.bookshelf.showShelf
import io.wanjuan.app.constant.AppConst
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.databinding.FragmentBookshelf2Binding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.sync.SyncManager
import io.wanjuan.app.ui.book.group.GroupEditDialog
import io.wanjuan.app.ui.book.info.BookInfoActivity
import io.wanjuan.app.ui.book.search.SearchActivity
import io.wanjuan.app.ui.main.bookshelf.BookSeries
import io.wanjuan.app.ui.main.bookshelf.ShelfSpacingDecoration
import io.wanjuan.app.ui.main.bookshelf.ShelfSeries
import io.wanjuan.app.ui.main.bookshelf.showSeries
import io.wanjuan.app.ui.main.bookshelf.BaseBookshelfFragment
import io.wanjuan.app.utils.applyMainBottomBarPadding
import io.wanjuan.app.utils.cnCompare
import io.wanjuan.app.utils.flowWithLifecycleAndDatabaseChangeFirst
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.startActivityForBook
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.max

/**
 * 书架界面
 */
class BookshelfFragment2() : BaseBookshelfFragment(R.layout.fragment_bookshelf2),
    SearchView.OnQueryTextListener,
    BaseBooksAdapter.CallBack {

    constructor(position: Int) : this() {
        val bundle = Bundle()
        bundle.putInt("position", position)
        arguments = bundle
    }

    private val binding by viewBinding(FragmentBookshelf2Binding::bind)
    private var bookshelfLayout = AppConfig.bookshelfLayout
    private lateinit var booksAdapter: BaseBooksAdapter<*>
    private var bookGroups: List<BookGroup> = emptyList()
    private var shelfRows: List<Any> = emptyList()
    private var booksFlowJob: Job? = null
    override var groupId = BookGroup.IdRoot
    override var books: List<Book> = emptyList()
    private var enableRefresh = true
    override var onlyUpdateRead = false
    private var bookshelfMargin = AppConfig.bookshelfMargin

    private var shelfFilter = ShelfFilter.ALL

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        view.applyMistHeader(325)
        GlassStyle.control(binding.btnBookshelfAiSeries)
        GlassStyle.control(binding.btnBookshelfLayoutToggle)
        setSupportToolbar(binding.titleBar.toolbar)
        binding.titleBar.setColorFilter(primaryTextColor)
        binding.btnBookshelfAiSeries.setColorFilter(primaryTextColor)
        installModernBookshelfOverflow(binding.titleBar.toolbar)
        binding.btnBookshelfAiSeries.setOnClickListener {
            organizeShelfSeries()
        }
        bindBookshelfLayoutToggle(binding.btnBookshelfLayoutToggle)
        initRecyclerView()
        initBookGroupData()
        initBooksData()
    }

    private fun initRecyclerView() {
        booksAdapter = createBooksAdapter(bookshelfLayout)
        binding.rvBookshelf.setEdgeEffectColor(primaryColor)
        binding.rvBookshelf.clipToPadding = true
        binding.rvBookshelf.applyMainBottomBarPadding()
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
                groupId, currentUpdateBooks(), onlyUpdateRead, updateCatalog = enableRefresh
            )
        }
        activityViewModel.bookshelfRefreshStatus.observe(viewLifecycleOwner) { state ->
            binding.tvSyncStatus.text = state.message
            binding.tvSyncStatus.isGone = state.message.isBlank()
            updateLastRefreshTime()
        }
        updateLayoutManager()
        binding.rvBookshelf.adapter = booksAdapter
        binding.rvBookshelf.itemAnimator = null
        binding.rvBookshelf.addItemDecoration(ShelfSpacingDecoration { bookshelfMargin })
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
        return if (layout >= 2) {
            BooksAdapterGrid(requireContext(), this)
        } else {
            BooksAdapterList(requireContext(), this)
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
        } else if (binding.rvBookshelf.layoutManager !is LinearLayoutManager ||
            binding.rvBookshelf.layoutManager is GridLayoutManager
        ) {
            binding.rvBookshelf.layoutManager = LinearLayoutManager(context)
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun updateBookshelfLayout(layout: Int) {
        val newLayout = layout.coerceAtLeast(0)
        if (bookshelfLayout == newLayout) return
        val oldLayout = bookshelfLayout
        bookshelfLayout = newLayout
        updateLayoutManager()
        val adapterTypeChanged = oldLayout < 2 || newLayout < 2
        if (adapterTypeChanged && ::booksAdapter.isInitialized) {
            booksAdapter = createBooksAdapter(newLayout)
            binding.rvBookshelf.adapter = booksAdapter
            booksAdapter.updateItems(groupId)
        } else if (::booksAdapter.isInitialized) {
            booksAdapter.notifyDataSetChanged()
        }
        binding.rvBookshelf.invalidateItemDecorations()
    }

    override fun updateBookshelfSpacing(spacing: Int) {
        val newSpacing = spacing.coerceIn(0, 60)
        if (bookshelfMargin == newSpacing) return
        bookshelfMargin = newSpacing
        binding.rvBookshelf.invalidateItemDecorations()
    }

    override fun upGroup(data: List<BookGroup>) {
        if (data != bookGroups) {
            bookGroups = data
            booksAdapter.updateItems(groupId)
            binding.tvEmptyMsg.isGone = getItemCount() > 0
            binding.refreshLayout.isEnabled = enableRefresh || SyncManager.isEnabled
        }
    }

    override fun upSort() {
        initBooksData()
    }

    private fun initBooksData() {
        if (groupId == BookGroup.IdRoot) {
            if (isAdded) {
                binding.titleBar.title = getString(R.string.bookshelf)
                binding.refreshLayout.isEnabled = true
                enableRefresh = true
            }
        } else {
            bookGroups.firstOrNull {
                groupId == it.groupId
            }?.let {
                binding.titleBar.title = "${getString(R.string.bookshelf)}(${it.groupName})"
                binding.refreshLayout.isEnabled = it.enableRefresh || SyncManager.isEnabled
                enableRefresh = it.enableRefresh
                onlyUpdateRead = it.onlyUpdateRead
            }
        }
        booksFlowJob?.cancel()
        booksFlowJob = viewLifecycleOwner.lifecycleScope.launch {
            appDb.bookDao.flowByGroup(groupId).map { list ->
                //排序
                when (AppConfig.getBookSortByGroupId(groupId)) {
                    1 -> list.sortedByDescending {
                        it.latestChapterTime
                    }

                    2 -> list.sortedWith { o1, o2 ->
                        o1.name.cnCompare(o2.name)
                    }

                    3 -> list.sortedBy {
                        it.order
                    }

                    4 -> list.sortedByDescending {
                        max(it.latestChapterTime, it.durChapterTime)
                    }

                    else -> list.sortedByDescending {
                        it.durChapterTime
                    }
                }
            }.map { it to ShelfSeries.fold(it.filter(shelfFilter::accepts)) }.flowWithLifecycleAndDatabaseChangeFirst(
                viewLifecycleOwner.lifecycle,
                Lifecycle.State.RESUMED,
                AppDatabase.BOOK_TABLE_NAME
            ).catch {
                AppLog.put("书架更新出错", it)
            }.conflate().flowOn(Dispatchers.Default).collect { (list, rows) ->
                binding.shelfResume.showShelf(this@BookshelfFragment2, list, shelfFilter) {
                    if (shelfFilter != it) {
                        shelfFilter = it
                        initBooksData()
                    }
                }
                books = list
                shelfRows = rows
                booksAdapter.updateItems(groupId)
                binding.tvEmptyMsg.isGone = getItemCount() > 0
                if (getItemCount() == 0) binding.tvEmptyMsg.setText(
                    if (list.isEmpty()) R.string.bookshelf_empty else R.string.shelf_no_matches
                )
                binding.refreshLayout.isEnabled = enableRefresh || SyncManager.isEnabled
                delay(100)
            }
        }
    }

    fun back(): Boolean {
        if (groupId != BookGroup.IdRoot) {
            groupId = BookGroup.IdRoot
            initBooksData()
            return true
        }
        return false
    }

    fun switchToGroupId(targetGroupId: Long) {
        groupId = targetGroupId
        initBooksData()
    }

    override fun onQueryTextSubmit(query: String?): Boolean {
        SearchActivity.start(requireContext(), query)
        return false
    }

    override fun onQueryTextChange(newText: String?): Boolean {
        return false
    }

    override fun gotoTop() {
        if (AppConfig.isEInkMode) {
            binding.rvBookshelf.scrollToPosition(0)
        } else {
            binding.rvBookshelf.smoothScrollToPosition(0)
        }
    }

    override fun onItemClick(item: Any) {
        when (item) {
            is BookSeries -> requireContext().showSeries(item, ::onItemClick)
            is Book -> startActivityForBook(item)

            is BookGroup -> {
                groupId = item.groupId
                initBooksData()
            }
        }
    }

    override fun onItemLongClick(item: Any) {
        when (item) {
            is BookSeries -> requireContext().showSeries(item, ::onItemLongClick)
            is Book -> startActivity<BookInfoActivity> {
                putExtra("name", item.name)
                putExtra("author", item.author)
            }

            is BookGroup -> showDialogFragment(GroupEditDialog(item))
        }
    }

    override fun isUpdate(bookUrl: String): Boolean {
        return activityViewModel.isUpdate(bookUrl)
    }

    override fun isWaitingUpdate(bookUrl: String): Boolean {
        return activityViewModel.isWaitingUpdate(bookUrl)
    }

    fun getItemCount(): Int {
        return if (groupId == BookGroup.IdRoot) {
            bookGroups.size + shelfRows.size
        } else {
            shelfRows.size
        }
    }

    override fun getItems(): List<Any> {
        if (groupId != BookGroup.IdRoot) {
            return shelfRows
        }
        return bookGroups + shelfRows
    }

    override fun currentUpdateBooks(): List<Book> = if (::booksAdapter.isInitialized) {
        ShelfSeries.booksInOrder(booksAdapter.getItems())
    } else books

    @SuppressLint("NotifyDataSetChanged")
    override fun observeLiveBus() {
        super.observeLiveBus()
        observeEvent<String>(EventBus.UP_BOOKSHELF) {
            booksAdapter.notification(it)
        }
        observeEvent<String>(EventBus.BOOKSHELF_REFRESH) {
            booksAdapter.notifyDataSetChanged()
        }
    }
}
