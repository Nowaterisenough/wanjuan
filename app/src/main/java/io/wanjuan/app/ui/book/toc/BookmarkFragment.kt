package io.wanjuan.app.ui.book.toc

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import io.wanjuan.app.ui.book.bookmark.filterBookmarks
import io.wanjuan.app.ui.book.bookmark.BookmarkAdapter
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseFragment
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.databinding.FragmentBookmarkBinding
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.ui.book.bookmark.BookmarkDialog
import io.wanjuan.app.ui.widget.recycler.UpLinearLayoutManager
import io.wanjuan.app.ui.widget.recycler.VerticalDivider
import io.wanjuan.app.utils.applyNavigationBarPadding
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch


class BookmarkFragment : VMBaseFragment<TocViewModel>(R.layout.fragment_bookmark),
    BookmarkAdapter.Callback,
    TocViewModel.BookmarkCallBack {
    override val viewModel by activityViewModels<TocViewModel>()
    private val binding by viewBinding(FragmentBookmarkBinding::bind)
    private val mLayoutManager by lazy { UpLinearLayoutManager(requireContext()) }
    private val adapter by lazy { BookmarkAdapter(requireContext(), this) }
    private val query = MutableStateFlow("")
    private var bookJob: Job? = null

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.bookMarkCallBack = this
        initRecyclerView()
        viewModel.bookData.observe(viewLifecycleOwner) { book ->
            bookJob?.cancel()
            bookJob = viewLifecycleOwner.lifecycleScope.launch {
                appDb.bookmarkDao.flowByBook(book.name, book.author).filterBookmarks(query)
                    .catch { AppLog.put("目录界面获取书签数据失败", it) }
                    .flowOn(IO).collect { rows ->
                        adapter.setItems(rows)
                        val target = if (query.value.isBlank())
                            rows.indexOfLast { it.chapterIndex < book.durChapterIndex }.coerceAtLeast(0)
                        else 0
                        if (rows.isNotEmpty()) mLayoutManager.scrollToPositionWithOffset(target, 0)
                    }
            }
        }
    }

    override fun onDestroyView() {
        if (viewModel.bookMarkCallBack === this) viewModel.bookMarkCallBack = null
        binding.recyclerView.adapter = null
        super.onDestroyView()
    }

    private fun initRecyclerView() {
        binding.recyclerView.setEdgeEffectColor(primaryColor)
        binding.recyclerView.layoutManager = mLayoutManager
        binding.recyclerView.addItemDecoration(VerticalDivider(requireContext()))
        binding.recyclerView.adapter = adapter
        binding.recyclerView.applyNavigationBarPadding()
    }

    override fun upBookmark(searchKey: String?) {
        query.value = searchKey.orEmpty()
    }

    override fun onItemClick(bookmark: Bookmark, position: Int) {
        activity?.run {
            setResult(Activity.RESULT_OK, Intent().apply {
                putExtra("index", bookmark.chapterIndex)
                putExtra("chapterPos", bookmark.chapterPos)
            })
            finish()
        }
    }

    override fun onItemLongClick(bookmark: Bookmark, position: Int): Boolean {
        showDialogFragment(BookmarkDialog(bookmark, position))
        return true
    }

}