package io.wanjuan.app.ui.main.bookshelf

import android.annotation.SuppressLint
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.PopupWindow
import androidx.appcompat.app.AlertDialog
import androidx.core.view.indices
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.LiveData
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.databinding.ViewShelfHeaderBinding
import io.wanjuan.app.databinding.ViewShelfResumeBinding
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.main.MainActivity
import io.wanjuan.app.utils.applyStatusBarPadding
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.base.VMBaseFragment
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.appDb
import io.wanjuan.app.model.localBook.LocalComic
import io.wanjuan.app.utils.startActivityForBook
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.databinding.DialogBookshelfConfigBinding
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.help.ai.AiSeriesOrganizer
import io.wanjuan.app.ui.config.ConfigActivity
import io.wanjuan.app.ui.config.ConfigTag
import io.wanjuan.app.help.DirectLinkUpload
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.ui.about.AppLogDialog
import io.wanjuan.app.ui.book.cache.CacheActivity
import io.wanjuan.app.ui.book.group.GroupManageDialog
import io.wanjuan.app.ui.book.import.local.ImportBookActivity
import io.wanjuan.app.ui.book.import.remote.RemoteBookActivity
import io.wanjuan.app.ui.book.manage.BookshelfManageActivity
import io.wanjuan.app.ui.book.search.SearchActivity
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.ui.main.MainFragmentInterface
import io.wanjuan.app.ui.main.MainViewModel
import io.wanjuan.app.ui.widget.GridColumnsPopup
import io.wanjuan.app.ui.widget.ModernActionPopup
import io.wanjuan.app.ui.widget.dialog.WaitDialog
import io.wanjuan.app.utils.checkByIndex
import io.wanjuan.app.utils.getCheckedIndex
import io.wanjuan.app.utils.isAbsUrl
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.readText
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

abstract class BaseBookshelfFragment(layoutId: Int) : VMBaseFragment<BookshelfViewModel>(layoutId),
    MainFragmentInterface {

    override val position: Int? get() = arguments?.getInt("position")

    val activityViewModel by activityViewModels<MainViewModel>()
    override val viewModel by viewModels<BookshelfViewModel>()

    private var organizeJob: Job? = null

    protected fun organizeShelfSeries() {
        if (organizeJob?.isActive == true) return
        if (!AppConfig.aiAssistantEnabled || AppConfig.aiCurrentProvider == null) {
            AlertDialog.Builder(requireContext()).setTitle(R.string.ai_organize_series)
                .setMessage(R.string.ai_series_config_needed)
                .setPositiveButton(R.string.ai_setting) { _, _ ->
                    startActivity<ConfigActivity> { putExtra("configTag", ConfigTag.AI_CONFIG) }
                }.setNegativeButton(android.R.string.cancel, null).show()
            return
        }
        val wait = WaitDialog(requireContext()).setText(R.string.ai_series_working)
        wait.setOnCancelListener { organizeJob?.cancel() }
        wait.show()
        organizeJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = AiSeriesOrganizer.organize()
                toastOnUi(if (result.books == 0) getString(R.string.ai_series_unchanged)
                    else getString(R.string.ai_series_done, result.books, result.series))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AlertDialog.Builder(requireContext()).setTitle(R.string.ai_organize_series)
                    .setMessage(getString(R.string.ai_series_failed, e.localizedMessage ?: e.javaClass.simpleName))
                    .setPositiveButton(android.R.string.ok, null).show()
            } finally {
                wait.dismiss()
            }
        }
    }

    private val comicPicker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val ctx = requireContext().applicationContext
        val target = groupId
        viewLifecycleOwner.lifecycleScope.launch {
            ctx.toastOnUi("正在导入漫画")
            val comic = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LocalComic.import(ctx, uris, target) }
            }.getOrElse { ctx.toastOnUi(it.localizedMessage ?: "漫画导入失败"); return@launch }
            if (isAdded) startActivityForBook(comic)
        }
    }

    private val importBookshelf = registerForActivityResult(HandleFileContract()) {
        kotlin.runCatching {
            it.uri?.readText(requireContext())?.let { text ->
                viewModel.importBookshelf(text, groupId)
            }
        }.onFailure {
            toastOnUi(it.localizedMessage ?: "ERROR")
        }
    }
    private val exportResult = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            alert(R.string.export_success) {
                if (uri.toString().isAbsUrl()) {
                    setMessage(DirectLinkUpload.getSummary())
                }
                val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                    editView.hint = getString(R.string.path)
                    editView.setText(uri.toString())
                }
                customView { alertBinding.root }
                okButton {
                    requireContext().sendToClip(uri.toString())
                }
            }
        }
    }
    abstract val groupId: Long
    abstract val books: List<Book>
    abstract var onlyUpdateRead: Boolean
    private var groupsLiveData: LiveData<List<BookGroup>>? = null
    private val waitDialog by lazy {
        WaitDialog(requireContext()).apply {
            setOnCancelListener {
                viewModel.addBookJob?.cancel()
            }
        }
    }
    private var modernMenuPopup: PopupWindow? = null

    private var gridColumnsPopup: PopupWindow? = null

    private companion object {
        const val GRID_COLUMNS_MIN = 2
        const val GRID_COLUMNS_MAX = 7
        const val GRID_SPACING_MIN = 0
        const val GRID_SPACING_MAX = 60
    }

    protected abstract fun updateBookshelfLayout(layout: Int)
    protected abstract fun updateBookshelfSpacing(spacing: Int)

    protected fun bindBookshelfLayoutToggle(toggle: ImageView) {
        fun updateIcon() {
            toggle.setImageResource(
                if (AppConfig.bookshelfLayout >= GRID_COLUMNS_MIN) R.drawable.ic_lucide_list
                else R.drawable.ic_lucide_layout_grid
            )
        }

        fun setLayout(layout: Int) {
            if (AppConfig.bookshelfLayout == layout) return
            AppConfig.bookshelfLayout = layout
            updateIcon()
            updateBookshelfLayout(layout)
        }

        fun setColumns(columns: Int) {
            val count = columns.coerceIn(GRID_COLUMNS_MIN, GRID_COLUMNS_MAX)
            setLayout(count)
        }

        fun setSpacing(spacing: Int) {
            val margin = spacing.coerceIn(GRID_SPACING_MIN, GRID_SPACING_MAX)
            if (AppConfig.bookshelfMargin == margin) return
            AppConfig.bookshelfMargin = margin
            updateBookshelfSpacing(margin)
        }

        updateIcon()
        toggle.setOnClickListener {
            val currentLayout = AppConfig.bookshelfLayout
            if (currentLayout >= GRID_COLUMNS_MIN) {
                setLayout(AppConfig.bookshelfListLayout)
            } else {
                setLayout(AppConfig.bookshelfGridColumns)
            }
        }
        toggle.setOnLongClickListener {
            gridColumnsPopup = GridColumnsPopup.show(
                anchor = it,
                titleRes = R.string.discover_grid_columns,
                minColumns = GRID_COLUMNS_MIN,
                maxColumns = GRID_COLUMNS_MAX,
                initialColumns = AppConfig.bookshelfGridColumns,
                previousPopup = gridColumnsPopup,
                onColumnsChanging = ::setColumns,
                onColumnsChanged = ::setColumns,
                initialSpacing = AppConfig.bookshelfMargin,
                spacingTitleRes = R.string.margin,
                minSpacing = GRID_SPACING_MIN,
                maxSpacing = GRID_SPACING_MAX,
                onSpacingChanging = ::setSpacing,
                onSpacingChanged = ::setSpacing
            )
            true
        }
    }

    override fun onDestroyView() {
        gridColumnsPopup?.dismiss()
        gridColumnsPopup = null
        modernMenuPopup?.dismiss()
        modernMenuPopup = null
        super.onDestroyView()
    }

    abstract fun gotoTop()

    protected open fun currentUpdateBooks(): List<Book> = books

    override fun onCompatCreateOptionsMenu(menu: Menu) {
        menuInflater.inflate(R.menu.main_bookshelf, menu)
    }

    protected fun bindShelfHeader(header: ViewShelfHeaderBinding, resume: ViewShelfResumeBinding) {
        header.root.applyStatusBarPadding(withInitialPadding = true)
        header.tvBookshelfTitle.typeface = androidx.core.content.res.ResourcesCompat.getFont(
            requireContext(), R.font.wanjuan_wordmark
        )
        header.wordmarkSeal.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 4f.dpToPx()
            setColor(if (AppConfig.isEInkMode) android.graphics.Color.BLACK else 0xffb14732.toInt())
        }
        GlassStyle.control(header.shelfSearch)
        (activity as? MainActivity)?.bindHeaderSearch(header.shelfSearch)
        GlassStyle.control(header.shelfAdd)
        header.shelfAdd.setOnClickListener { showModernBookshelfMenu(it, adding = true) }
        GlassStyle.control(header.btnMore)
        header.btnMore.setOnClickListener { showModernBookshelfMenu(it) }
        bindBookshelfLayoutToggle(resume.btnBookshelfLayoutToggle)
        resume.shelfSort.setOnClickListener { anchor ->
            val sortLabels = listOf(R.string.bookshelf_px_0, R.string.bookshelf_px_1,
                R.string.bookshelf_px_2, R.string.bookshelf_px_3, R.string.bookshelf_px_4, R.string.bookshelf_px_5,
                R.string.bookshelf_px_6, R.string.bookshelf_px_7)
            val group = appDb.bookGroupDao.getByID(groupId)
            val current = group?.getRealBookSort() ?: AppConfig.bookshelfSort
            val actions = sortLabels.mapIndexed { index, label ->
                ModernActionPopup.Action(getString(label), checked = current == index) {
                    if (group != null && group.bookSort >= 0) {
                        group.bookSort = index
                        appDb.bookGroupDao.update(group)
                    } else {
                        AppConfig.bookshelfSort = index
                    }
                    upSort()
                }
            }
            modernMenuPopup = ModernActionPopup.show(anchor, actions, modernMenuPopup)
        }
    }

    private fun showModernBookshelfMenu(anchor: View, adding: Boolean = false) {
        modernMenuPopup = ModernActionPopup.showFromMenu(
            anchor,
            R.menu.main_bookshelf,
            modernMenuPopup,
            prepare = {
                for (index in 0 until size()) {
                    val item = getItem(index)
                    item.isVisible = (item.groupId == R.id.settings_add_books) == adding
                }
            },
            sections = mapOf(
                R.id.settings_add_books to R.string.settings_add_books,
                R.id.settings_organize_books to R.string.settings_organize_books,
                R.id.settings_shelf_download to R.string.settings_shelf_download,
                R.id.settings_lists_logs to R.string.settings_lists_logs
            )
        ) {
            onCompatOptionsItemSelected(it)
            true
        }
    }

    override fun onCompatOptionsItemSelected(item: MenuItem) {
        super.onCompatOptionsItemSelected(item)
        when (item.itemId) {
            R.id.menu_ai_series -> organizeShelfSeries()
            R.id.menu_remote -> startActivity<RemoteBookActivity>()
            R.id.menu_search -> startActivity<SearchActivity>()
            R.id.menu_update_toc -> activityViewModel.upToc(currentUpdateBooks(), onlyUpdateRead)
            R.id.menu_bookshelf_layout -> configBookshelf()
            R.id.menu_group_manage -> showDialogFragment<GroupManageDialog>()
            R.id.menu_book_tag_manage -> startActivity<BookshelfTagManageActivity> {
                putExtra("groupId", groupId)
            }
            R.id.menu_add_comic -> comicPicker.launch(arrayOf("*/*"))
            R.id.menu_add_local -> startActivity<ImportBookActivity>()
            R.id.menu_add_url -> showAddBookByUrlAlert()
            R.id.menu_bookshelf_manage -> startActivity<BookshelfManageActivity> {
                putExtra("groupId", groupId)
            }

            R.id.menu_download -> startActivity<CacheActivity> {
                putExtra("groupId", groupId)
            }

            R.id.menu_export_bookshelf -> viewModel.exportBookshelf(books) { file ->
                exportResult.launch {
                    mode = HandleFileContract.EXPORT
                    fileData =
                        HandleFileContract.FileData("bookshelf.json", file, "application/json")
                }
            }

            R.id.menu_import_bookshelf -> importBookshelfAlert(groupId)
            R.id.menu_log -> showDialogFragment<AppLogDialog>()
        }
    }

    @SuppressLint("InflateParams")
    protected fun initBookGroupData() {
        groupsLiveData?.removeObservers(viewLifecycleOwner)
        groupsLiveData = appDb.bookGroupDao.show.apply {
            observe(viewLifecycleOwner) {
                upGroup(it)
            }
        }
    }

    abstract fun upGroup(data: List<BookGroup>)

    abstract fun upSort()

    override fun observeLiveBus() {
        viewModel.addBookProgressLiveData.observe(this) { count ->
            if (count < 0) {
                waitDialog.dismiss()
            } else {
                waitDialog.setText("添加中... ($count)")
            }
        }
    }

    @SuppressLint("InflateParams")
    fun showAddBookByUrlAlert() {
        alert(titleResource = R.string.add_book_url) {
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "url"
            }
            customView { alertBinding.root }
            okButton {
                alertBinding.editView.text?.toString()?.let {
                    waitDialog.setText("添加中...")
                    waitDialog.show()
                    viewModel.addBookByUrl(it)
                }
            }
            cancelButton()
        }
    }

    @SuppressLint("InflateParams")
    fun configBookshelf() {
        alert(titleResource = R.string.bookshelf_layout) {
            var bookshelfLayout = AppConfig.bookshelfLayout
            var bookshelfSort = AppConfig.bookshelfSort
            var showBookname = AppConfig.showBookname
            val alertBinding =
                DialogBookshelfConfigBinding.inflate(layoutInflater)
                    .apply {
                        if (AppConfig.bookGroupStyle !in 0..<spGroupStyle.count) {
                            AppConfig.bookGroupStyle = 0
                        }
                        if (bookshelfLayout !in rgLayout.indices) {
                            bookshelfLayout = 0
                            AppConfig.bookshelfLayout = 0
                        }
                        if (bookshelfSort !in rgSort.indices) {
                            bookshelfSort = 0
                            AppConfig.bookshelfSort = 0
                        }
                        if (showBookname !in rgbLayout.indices) {
                            showBookname = 0
                            AppConfig.showBookname = 0
                        }
                        spGroupStyle.setSelection(AppConfig.bookGroupStyle)
                        swShowUnread.isChecked = AppConfig.showUnread
                        swShowLastUpdateTime.isChecked = AppConfig.showLastUpdateTime
                        swShowWaitUpBooks.isChecked = AppConfig.showWaitUpCount
                        swShowBookshelfFastScroller.isChecked = AppConfig.showBookshelfFastScroller
                        rgLayout.checkByIndex(bookshelfLayout)
                        rgbLayout.checkByIndex(showBookname)
                        if (bookshelfLayout < 2) {
                            bookNameChoice.visibility = View.GONE
                        }
                        rgLayout.setOnCheckedChangeListener { group, checkedId ->
                            val index = group.getCheckedIndex()
                            bookNameChoice.visibility = if (index > 1) View.VISIBLE else View.GONE
                        }
                        rgSort.checkByIndex(bookshelfSort)
                        margin.progress = AppConfig.bookshelfMargin
                    }
            customView { alertBinding.root }
            okButton {
                alertBinding.apply {
                    var notifyMain = false
                    var recreate = false
                    if (AppConfig.bookGroupStyle != spGroupStyle.selectedItemPosition) {
                        AppConfig.bookGroupStyle = spGroupStyle.selectedItemPosition
                        notifyMain = true
                    }
                    if (showBookname != rgbLayout.getCheckedIndex()) {
                        AppConfig.showBookname = rgbLayout.getCheckedIndex()
                        recreate = true
                    }
                    if (AppConfig.bookshelfMargin != margin.progress) {
                        AppConfig.bookshelfMargin = margin.progress
                        recreate = true
                    }
                    if (AppConfig.showUnread != swShowUnread.isChecked) {
                        AppConfig.showUnread = swShowUnread.isChecked
                        postEvent(EventBus.BOOKSHELF_REFRESH, "")
                    }
                    if (AppConfig.showLastUpdateTime != swShowLastUpdateTime.isChecked) {
                        AppConfig.showLastUpdateTime = swShowLastUpdateTime.isChecked
                        postEvent(EventBus.BOOKSHELF_REFRESH, "")
                    }
                    if (AppConfig.showWaitUpCount != swShowWaitUpBooks.isChecked) {
                        AppConfig.showWaitUpCount = swShowWaitUpBooks.isChecked
                        activityViewModel.postUpBooksLiveData(true)
                    }
                    if (AppConfig.showBookshelfFastScroller != swShowBookshelfFastScroller.isChecked) {
                        AppConfig.showBookshelfFastScroller = swShowBookshelfFastScroller.isChecked
                        postEvent(EventBus.BOOKSHELF_REFRESH, "")
                    }
                    if (bookshelfSort != rgSort.getCheckedIndex()) {
                        AppConfig.bookshelfSort = rgSort.getCheckedIndex()
                        upSort()
                    }
                    if (bookshelfLayout != rgLayout.getCheckedIndex()) {
                        AppConfig.bookshelfLayout = rgLayout.getCheckedIndex()
                        recreate = true
                    }
                    if (recreate) {
                        postEvent(EventBus.RECREATE, "")
                    } else if (notifyMain) {
                        postEvent(EventBus.NOTIFY_MAIN, false)
                    }
                }
            }
            cancelButton()
        }
    }

    private fun importBookshelfAlert(groupId: Long) {
        alert(titleResource = R.string.import_bookshelf) {
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "url/json"
            }
            customView { alertBinding.root }
            okButton {
                alertBinding.editView.text?.toString()?.let {
                    viewModel.importBookshelf(it, groupId)
                }
            }
            cancelButton()
            neutralButton(R.string.select_file) {
                importBookshelf.launch {
                    mode = HandleFileContract.FILE
                    allowExtensions = arrayOf("txt", "json")
                }
            }
        }
    }

}
