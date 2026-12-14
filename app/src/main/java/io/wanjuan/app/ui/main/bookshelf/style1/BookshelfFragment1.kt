@file:Suppress("DEPRECATION")

package io.wanjuan.app.ui.main.bookshelf.style1

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentStatePagerAdapter
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.databinding.FragmentBookshelf1Binding
import io.wanjuan.app.help.book.BookTagHelper
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.ui.main.bookshelf.BaseBookshelfFragment
import io.wanjuan.app.ui.main.bookshelf.style1.books.BooksFragment
import io.wanjuan.app.ui.widget.GridColumnsPopup
import io.wanjuan.app.ui.widget.ModernActionPopup
import io.wanjuan.app.ui.widget.RoundedTagBarView
import io.wanjuan.app.utils.applyStatusBarPadding
import io.wanjuan.app.utils.isCreated
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch

/**
 * 书架界面
 */
class BookshelfFragment1() : BaseBookshelfFragment(R.layout.fragment_bookshelf1) {

    constructor(position: Int) : this() {
        val bundle = Bundle()
        bundle.putInt("position", position)
        arguments = bundle
    }

    private val binding by viewBinding(FragmentBookshelf1Binding::bind)
    private val adapter by lazy { TabFragmentPageAdapter(childFragmentManager) }
    private val bookGroups = mutableListOf<BookGroup>()
    private val fragmentMap = hashMapOf<Long, BooksFragment>()
    private var groupMenuPopup: PopupWindow? = null
    private var bookTags = emptyList<String>()
    private var selectedBookTag = ""
    private val groupBooksCache = hashMapOf<Long, List<Book>>()
    private var currentGroupIndex = 0
    private var gridColumnsPopup: PopupWindow? = null
    override val groupId: Long get() = selectedGroup?.groupId ?: 0

    private companion object {
        private const val BOOKSHELF_GRID_COLUMNS_MIN = 2
        private const val BOOKSHELF_GRID_COLUMNS_MAX = 7
        private const val BOOKSHELF_GRID_SPACING_MIN = 0
        private const val BOOKSHELF_GRID_SPACING_MAX = 60
    }

    override val books: List<Book>
        get() {
            val fragment = fragmentMap[groupId]
            return fragment?.getBooks() ?: emptyList()
        }

    override var onlyUpdateRead = false

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        initView()
        initBookGroupData()
    }

    private val selectedGroup: BookGroup?
        get() = bookGroups.getOrNull(binding.viewPagerBookshelf.currentItem)

    private fun initView() {
        binding.root.applyStatusBarPadding()
        binding.viewPagerBookshelf.setEdgeEffectColor(primaryColor)
        binding.btnMore.setOnClickListener {
            showModernBookshelfMenu(it)
        }
        binding.btnBookshelfAiSeries.setOnClickListener {
            organizeShelfSeries()
        }
        binding.btnBookshelfLayoutToggle.setOnClickListener {
            switchBookshelfLayout()
        }
        binding.btnBookshelfLayoutToggle.setOnLongClickListener {
            showBookshelfGridColumnsPopup(it)
            true
        }
        updateBookshelfLayoutToggleIcon()
        binding.llTitleSelect.setOnClickListener {
            showGroupSwitchMenu(it)
        }
        binding.tabBarGlassView.visibility = View.GONE
        binding.tabLayout.useUnderlineStyle()
        binding.tabBarContainer.isVisible = false
        binding.tabBarShellOverlay.visibility = View.GONE
        binding.tabIndicatorContainer.visibility = View.GONE
        binding.btnMoreGlassView.visibility = View.GONE
        binding.btnMoreShellOverlay.visibility = View.GONE
        binding.btnMore.setBackgroundResource(R.drawable.bg_more_icon_button_clear)
        val iconColor = ContextCompat.getColor(requireContext(), R.color.primaryText)
        binding.btnMore.setColorFilter(iconColor)
        binding.btnBookshelfAiSeries.setColorFilter(iconColor)
        binding.ivBookshelfTitleArrow.setColorFilter(iconColor)
        binding.tabLayout.setOnTagClickListener { index ->
            val tag = bookTags.getOrNull(index).orEmpty()
            if (tag == selectedBookTag) {
                selectedGroup?.let { group ->
                    fragmentMap[group.groupId]?.let { fragment ->
                        val label = tag.ifBlank { getString(R.string.bookshelf_tag_all) }
                        toastOnUi("${group.groupName} · $label(${fragment.getBooksCount()})")
                    }
                }
            } else {
                selectedBookTag = tag
                binding.tabLayout.setSelectedIndex(index, smooth = true)
                fragmentMap[groupId]?.setBookTagFilter(tag)
            }
        }
        binding.tabLayout.setOnTagLongClickListener { index ->
            selectedBookTag = bookTags.getOrNull(index).orEmpty()
            fragmentMap[groupId]?.setBookTagFilter(selectedBookTag)
            true
        }
        binding.viewPagerBookshelf.offscreenPageLimit = 1
        binding.viewPagerBookshelf.swipeEnabled = AppConfig.bottomBarLayoutMode != "sidebar"
        binding.viewPagerBookshelf.adapter = adapter
        binding.viewPagerBookshelf.addOnPageChangeListener(
            object : androidx.viewpager.widget.ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    if (position !in bookGroups.indices) return
                    currentGroupIndex = position
                    selectedBookTag = ""
                    updateHeaderTitle()
                    val group = bookGroups[position]
                    fragmentMap[group.groupId]?.setBookTagFilter("")
                    renderBookTags(groupBooksCache[group.groupId].orEmpty())
                }
            }
        )
        updateHeaderTitle()
    }

    override fun onResume() {
        super.onResume()
        binding.viewPagerBookshelf.swipeEnabled = AppConfig.bottomBarLayoutMode != "sidebar"
    }

    override fun onDestroyView() {
        gridColumnsPopup?.dismiss()
        gridColumnsPopup = null
        groupMenuPopup?.dismiss()
        groupMenuPopup = null
        super.onDestroyView()
    }

    @Synchronized
    override fun upGroup(data: List<BookGroup>) {
        if (data.isEmpty()) {
            appDb.bookGroupDao.enableGroup(BookGroup.IdAll)
        } else if (data != bookGroups) {
            bookGroups.clear()
            bookGroups.addAll(data)
            adapter.notifyDataSetChanged()
            selectSavedGroup()
        } else {
            renderGroupTags()
        }
        updateHeaderTitle()
    }

    override fun upSort() {
        adapter.notifyDataSetChanged()
    }

    private fun switchBookshelfLayout() {
        val currentLayout = AppConfig.bookshelfLayout
        val targetLayout = if (currentLayout >= 2) {
            AppConfig.bookshelfGridColumns = currentLayout
            0
        } else AppConfig.bookshelfGridColumns
        if (currentLayout == targetLayout) return
        AppConfig.bookshelfLayout = targetLayout
        updateBookshelfLayoutToggleIcon()
        fragmentMap.values.forEach { fragment ->
            fragment.updateBookshelfLayout(targetLayout)
        }
    }

    private fun showBookshelfGridColumnsPopup(anchor: View) {
        gridColumnsPopup = GridColumnsPopup.show(
            anchor = anchor,
            titleRes = R.string.discover_grid_columns,
            minColumns = BOOKSHELF_GRID_COLUMNS_MIN,
            maxColumns = BOOKSHELF_GRID_COLUMNS_MAX,
            initialColumns = AppConfig.bookshelfGridColumns,
            previousPopup = gridColumnsPopup,
            onColumnsChanging = ::setBookshelfGridColumns,
            onColumnsChanged = ::setBookshelfGridColumns,
            initialSpacing = AppConfig.bookshelfMargin,
            spacingTitleRes = R.string.margin,
            minSpacing = BOOKSHELF_GRID_SPACING_MIN,
            maxSpacing = BOOKSHELF_GRID_SPACING_MAX,
            onSpacingChanging = ::setBookshelfGridSpacing,
            onSpacingChanged = ::setBookshelfGridSpacing
        )
    }

    private fun setBookshelfGridColumns(columns: Int) {
        val gridColumns = columns.coerceIn(BOOKSHELF_GRID_COLUMNS_MIN, BOOKSHELF_GRID_COLUMNS_MAX)
        AppConfig.bookshelfGridColumns = gridColumns
        if (AppConfig.bookshelfLayout == gridColumns) return
        AppConfig.bookshelfLayout = gridColumns
        updateBookshelfLayoutToggleIcon()
        fragmentMap.values.forEach { fragment ->
            fragment.updateBookshelfLayout(gridColumns)
        }
    }

    private fun setBookshelfGridSpacing(spacing: Int) {
        val gridSpacing = spacing.coerceIn(BOOKSHELF_GRID_SPACING_MIN, BOOKSHELF_GRID_SPACING_MAX)
        if (AppConfig.bookshelfMargin == gridSpacing) return
        AppConfig.bookshelfMargin = gridSpacing
        fragmentMap.values.forEach { fragment ->
            fragment.updateBookshelfSpacing(spacing)
        }
    }

    private fun updateBookshelfLayoutToggleIcon() {
        binding.btnBookshelfLayoutToggle.setImageResource(
            if (AppConfig.bookshelfLayout >= 2) {
                R.drawable.ic_lucide_layout_list
            } else {
                R.drawable.ic_lucide_layout_grid
            }
        )
    }

    private fun selectSavedGroup() {
        binding.viewPagerBookshelf.post {
            if (bookGroups.isEmpty()) {
                binding.tabLayout.submitItems(emptyList(), -1)
                updateHeaderTitle()
                return@post
            }
            val target = AppConfig.saveTabPosition.coerceIn(0, bookGroups.lastIndex)
            switchToGroup(target)
        }
    }

    override fun gotoTop() {
        fragmentMap[groupId]?.gotoTop()
    }

    private fun renderGroupTags() {
        renderBookTags(emptyList())
    }

    private fun updateHeaderTitle() {
        val group = selectedGroup
        binding.tvBookshelfTitle.text = if (group == null || group.groupId == BookGroup.IdAll) {
            getString(R.string.bookshelf)
        } else group.groupName
        binding.ivBookshelfTitleArrow.isVisible = bookGroups.size > 1
    }

    fun onBooksChanged(groupId: Long, books: List<Book>) {
        groupBooksCache[groupId] = books
        if (groupId != this.groupId) return
        renderBookTags(books)
    }

    private fun renderBookTags(books: List<Book>) {
        if (!isAdded) return
        val allText = getString(R.string.bookshelf_tag_all)
        val storedTags = AppConfig.bookshelfGroupTags[groupId].orEmpty()
        val tags = storedTags.ifEmpty {
            val migratedTags = books.asSequence()
                .flatMap { BookTagHelper.parse(it.customTag).asSequence() }
                .distinct()
                .sorted()
                .toList()
            if (migratedTags.isNotEmpty()) {
                val map = AppConfig.bookshelfGroupTags.toMutableMap()
                map[groupId] = migratedTags
                AppConfig.bookshelfGroupTags = map
            }
            migratedTags
        }
            .filterNot { it in AppConfig.bookshelfHiddenTags[groupId].orEmpty() }
        bookTags = listOf("") + tags
        binding.tabBarContainer.isVisible = tags.isNotEmpty()
        binding.tvShelfCount.text = if (books.isEmpty()) "" else getString(R.string.shelf_count, books.size)
        if (selectedBookTag.isNotBlank() && selectedBookTag !in tags) {
            selectedBookTag = ""
            fragmentMap[groupId]?.setBookTagFilter("")
        }
        binding.tabLayout.submitItems(
            bookTags.map { RoundedTagBarView.Item(it.ifBlank { allText }) },
            bookTags.indexOf(selectedBookTag).takeIf { it >= 0 } ?: 0
        )
    }

    private fun showGroupSwitchMenu(anchor: View) {
        if (bookGroups.isEmpty()) return
        val selectedId = selectedGroup?.groupId
        val actions = bookGroups.mapIndexed { index, group ->
            val prefix = if (group.groupId == selectedId) "✓ " else ""
            ModernActionPopup.Action(prefix + group.groupName) {
                selectedBookTag = ""
                switchToGroup(index)
            }
        }
        groupMenuPopup = ModernActionPopup.show(anchor, actions, groupMenuPopup)
    }

    private fun switchToGroup(index: Int) {
        if (index !in bookGroups.indices) return
        currentGroupIndex = index
        binding.viewPagerBookshelf.setCurrentItem(index, false)
        AppConfig.saveTabPosition = index
        selectedBookTag = ""
        fragmentMap[groupId]?.setBookTagFilter("")
        renderBookTags(groupBooksCache[groupId].orEmpty())
        updateHeaderTitle()
    }

    fun switchToGroupId(groupId: Long) {
        val index = bookGroups.indexOfFirst { it.groupId == groupId }
        if (index >= 0) {
            switchToGroup(index)
        }
    }

    override fun showBookTagManageAlert() {
        val group = selectedGroup ?: return
        val targetBooks = groupBooksCache[group.groupId].orEmpty()
        val tags = targetBooks
            .flatMap { BookTagHelper.parse(it.customTag) }
            .distinct()
            .sorted()
        if (tags.isEmpty()) {
            toastOnUi(R.string.bookshelf_tag_none)
            return
        }
        val checked = BooleanArray(tags.size) { true }
        val labels = tags.map { tag ->
            "$tag (${targetBooks.count { BookTagHelper.has(it.customTag, tag) }})"
        }.toTypedArray()
        alert(title = "${group.groupName} · ${getString(R.string.bookshelf_tag_manage)}") {
            setMessage(getString(R.string.bookshelf_tag_manage_hint))
            multiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            okButton {
                val keepTags = tags.filterIndexed { index, _ -> checked[index] }.toSet()
                lifecycleScope.launch(IO) {
                    targetBooks.forEach { book ->
                        val normalized = BookTagHelper.join(
                            BookTagHelper.parse(book.customTag).filter { it in keepTags }
                        )
                        if (normalized != book.customTag) {
                            book.customTag = normalized
                            appDb.bookDao.update(book)
                        }
                    }
                    postEvent(EventBus.BOOKSHELF_REFRESH, "")
                }
            }
            cancelButton()
        }
    }

    override fun observeLiveBus() {
        super.observeLiveBus()
        observeEvent<String>(EventBus.BOOKSHELF_REFRESH) {
            renderBookTags(groupBooksCache[groupId].orEmpty())
        }
    }

    private inner class TabFragmentPageAdapter(fm: FragmentManager) :
        FragmentStatePagerAdapter(fm, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT) {

        override fun getPageTitle(position: Int): CharSequence {
            return bookGroups[position].groupName
        }

        /**
         * 确定视图位置是否更改时调用
         * @return POSITION_NONE 已更改,刷新视图. POSITION_UNCHANGED 未更改,不刷新视图
         */
        override fun getItemPosition(any: Any): Int {
            val fragment = any as BooksFragment
            val position = fragment.position
            val group = bookGroups.getOrNull(position)
            if (fragment.groupId != group?.groupId) {
                return POSITION_NONE
            }
            val bookSort = group.getRealBookSort()
            fragment.setEnableRefresh(group.enableRefresh)
            if (fragment.bookSort != bookSort) {
                fragment.upBookSort(bookSort)
            }
            return POSITION_UNCHANGED
        }

        override fun getItem(position: Int): Fragment {
            val group = bookGroups[position]
            onlyUpdateRead = group.onlyUpdateRead
            return BooksFragment(position, group)
        }

        override fun getCount(): Int {
            return bookGroups.size
        }

        override fun instantiateItem(container: ViewGroup, position: Int): Any {
            var fragment = super.instantiateItem(container, position) as BooksFragment
            val group = bookGroups[position]
            /**
             * Activity recreate 会复用之前的 Fragment，不正确的需要重新创建
             */
            if (fragment.isCreated && getItemPosition(fragment) == POSITION_NONE) {
                destroyItem(container, position, fragment)
                fragment = super.instantiateItem(container, position) as BooksFragment
            }
            fragmentMap[group.groupId] = fragment
            return fragment
        }

    }
}
