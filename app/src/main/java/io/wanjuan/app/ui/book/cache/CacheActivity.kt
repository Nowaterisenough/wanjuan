package io.wanjuan.app.ui.book.cache

import kotlinx.parcelize.Parcelize
import android.os.Parcelable
import java.nio.charset.Charset
import io.wanjuan.app.help.book.isLocal
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.PopupWindow
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.textfield.TextInputLayout
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.constant.AppConst.charsets
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.IntentAction
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.databinding.ActivityCacheBookBinding
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.databinding.DialogSelectSectionExportBinding
import io.wanjuan.app.help.book.getExportFileName
import io.wanjuan.app.help.book.isAudio
import io.wanjuan.app.help.book.tryParesExportFileName
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.dialogs.selector
import io.wanjuan.app.model.CacheBook
import io.wanjuan.app.service.ExportBookService
import io.wanjuan.app.ui.about.AppLogDialog
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.ui.widget.ModernActionPopup
import io.wanjuan.app.utils.ACache
import io.wanjuan.app.utils.FileDoc
import io.wanjuan.app.utils.applyNavigationBarPadding
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.checkWrite
import io.wanjuan.app.utils.cnCompare
import io.wanjuan.app.utils.enableCustomExport
import io.wanjuan.app.utils.flowWithLifecycleAndDatabaseChange
import io.wanjuan.app.utils.iconItemOnLongClick
import io.wanjuan.app.utils.isContentScheme
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.setIconCompat
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.startService
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.verificationField
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import kotlin.math.max

/**
 * cache/download 缓存界面
 */
class CacheActivity : VMBaseActivity<ActivityCacheBookBinding, CacheViewModel>(),
    MenuItem.OnMenuItemClickListener,
    CacheAdapter.CallBack {

    override val binding by viewBinding(ActivityCacheBookBinding::inflate)
    override val viewModel by viewModels<CacheViewModel>()

    private val exportBookPathKey = "exportBookPath"
    private val exportTypes = arrayListOf("txt", "epub")
    private val layoutManager by lazy { LinearLayoutManager(this) }
    private val adapter by lazy { CacheAdapter(this, this) }
    private var booksFlowJob: Job? = null
    private var menu: Menu? = null
    private var modernMenuPopup: PopupWindow? = null
    private val groupList: ArrayList<BookGroup> = arrayListOf()
    private var groupId: Long = -1

    @Parcelize
    private data class ExportRequest(
        val urls: List<String>,
        val type: String,
        val custom: Boolean
    ) : Parcelable

    // A folder change never queues a job. A real export always has stable book URLs.
    private var pendingExport: ExportRequest? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putParcelable("pendingExport", pendingExport)
        outState.putLong("groupId", groupId)
        super.onSaveInstanceState(outState)
    }

    private val exportDir = registerForActivityResult(HandleFileContract()) { result ->
        val request = pendingExport
        pendingExport = null
        val uri = result.uri ?: return@registerForActivityResult
        val path = if (uri.isContentScheme()) uri.toString() else uri.path ?: return@registerForActivityResult
        lifecycleScope.launch {
            if (!canWrite(path)) {
                toastOnUi(R.string.export_folder_invalid)
                return@launch
            }
            ACache.get().put(exportBookPathKey, path)
            if (request == null) toastOnUi(R.string.export_folder_only)
            else exportTo(path, request)
        }
    }

    private suspend fun canWrite(path: String) = withContext(IO) {
        runCatching { FileDoc.fromDir(path).checkWrite() }.getOrDefault(false)
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        @Suppress("DEPRECATION")
        pendingExport = savedInstanceState?.getParcelable("pendingExport")
        groupId = savedInstanceState?.getLong("groupId") ?: intent.getLongExtra("groupId", -1)
        lifecycleScope.launch {
            binding.titleBar.subtitle = withContext(IO) {
                appDb.bookGroupDao.getByID(groupId)?.groupName
                    ?: getString(R.string.no_group)
            }
        }
        initRecyclerView()
        initGroupData()
        initBookData()
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.book_cache, menu)
        this.menu = menu
        updateDownloadAction()
        menu.iconItemOnLongClick(R.id.menu_download) {
            modernMenuPopup = ModernActionPopup.showFromMenu(
                it,
                R.menu.book_cache_download,
                modernMenuPopup,
                onClick = ::onMenuItemClick
            )
        }
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        this.menu = menu
        updateDownloadAction()
        upMenu()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        menu.findItem(R.id.menu_enable_replace)?.isChecked = AppConfig.exportUseReplace
        menu.findItem(R.id.menu_enable_custom_export)?.isChecked = AppConfig.enableCustomExport
        menu.findItem(R.id.menu_export_no_chapter_name)?.isChecked = AppConfig.exportNoChapterName
        menu.findItem(R.id.menu_export_web_dav)?.isChecked = AppConfig.exportToWebDav
        menu.findItem(R.id.menu_export_pics_file)?.isChecked = AppConfig.exportPictureFile
        menu.findItem(R.id.menu_parallel_export)?.isChecked = AppConfig.parallelExportBook
        menu.findItem(R.id.menu_export_type)?.title =
            "${getString(R.string.export_type)}(${getTypeName()})"
        menu.findItem(R.id.menu_export_charset)?.title =
            "${getString(R.string.export_txt_encoding)}(${AppConfig.exportCharset})"
        return super.onMenuOpened(featureId, menu)
    }

    private fun upMenu() {
        menu?.findItem(R.id.menu_book_group)?.subMenu?.let { subMenu ->
            subMenu.removeGroup(R.id.menu_group)
            groupList.forEach { bookGroup ->
                subMenu.add(R.id.menu_group, bookGroup.order, Menu.NONE, bookGroup.groupName)
            }
        }
    }

    /**
     * 菜单按下回调
     */
    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_download -> {
                if (CacheBook.isRun) {
                    alert(R.string.stop_all_downloads, R.string.stop_all_prompt) {
                        okButton { CacheBook.stop(this@CacheActivity) }
                        cancelButton()
                    }
                } else {
                    val scopes = listOf(R.string.download_group_from, R.string.download_group_all)
                    selector(R.string.settings_batch_download, scopes.map { getString(it) }) { _, index ->
                        downloadGroup(index == 1)
                    }
                }
            }
            R.id.menu_download_after -> downloadGroup(false)
            R.id.menu_download_all -> downloadGroup(true)

            R.id.menu_export_all -> exportAll()
            R.id.menu_enable_replace -> AppConfig.exportUseReplace = !item.isChecked
            R.id.menu_enable_custom_export -> AppConfig.enableCustomExport = !item.isChecked
            R.id.menu_export_no_chapter_name -> AppConfig.exportNoChapterName = !item.isChecked
            R.id.menu_export_web_dav -> AppConfig.exportToWebDav = !item.isChecked
            R.id.menu_export_pics_file -> AppConfig.exportPictureFile = !item.isChecked
            R.id.menu_parallel_export -> AppConfig.parallelExportBook = !item.isChecked
            R.id.menu_export_folder -> {
                selectExportFolder(null)
            }

            R.id.menu_export_file_name -> alertExportFileName()
            R.id.menu_export_type -> showExportTypeConfig()
            R.id.menu_export_charset -> showCharsetConfig()
            R.id.menu_log -> showDialogFragment<AppLogDialog>()
            else -> if (item.groupId == R.id.menu_group) {
                binding.titleBar.subtitle = item.title
                groupId = appDb.bookGroupDao.getByName(item.title.toString())?.groupId ?: 0
                initBookData()
            }
        }
        return super.onCompatOptionsItemSelected(item)
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        return onCompatOptionsItemSelected(item)
    }

    private fun initRecyclerView() {
        binding.recyclerView.layoutManager = layoutManager
        binding.recyclerView.adapter = adapter
        binding.recyclerView.applyNavigationBarPadding()
    }

    private fun initBookData() {
        booksFlowJob?.cancel()
        booksFlowJob = lifecycleScope.launch {
            appDb.bookDao.flowByGroup(groupId).map { books ->
                val booksDownload = books.filter {
                    !it.isAudio
                }
                when (AppConfig.getBookSortByGroupId(groupId)) {
                    1 -> booksDownload.sortedByDescending { it.latestChapterTime }
                    2 -> booksDownload.sortedWith { o1, o2 ->
                        o1.name.cnCompare(o2.name)
                    }

                    3 -> booksDownload.sortedBy { it.order }
                    4 -> booksDownload.sortedByDescending {
                        max(it.latestChapterTime, it.durChapterTime)
                    }

                    else -> booksDownload.sortedByDescending { it.durChapterTime }
                }
            }.flowWithLifecycleAndDatabaseChange(
                lifecycle, table = AppDatabase.BOOK_TABLE_NAME
            ).catch {
                AppLog.put("缓存管理界面获取书籍列表失败\n${it.localizedMessage}", it)
            }.flowOn(IO).conflate().collect { books ->
                adapter.setItems(books)
                viewModel.loadCacheFiles(books)
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun initGroupData() {
        lifecycleScope.launch {
            appDb.bookGroupDao.flowAll().catch {
                AppLog.put("缓存管理界面获取分组数据失败\n${it.localizedMessage}", it)
            }.flowOn(IO).conflate().collect {
                groupList.clear()
                groupList.addAll(it)
                adapter.notifyDataSetChanged()
                upMenu()
            }
        }
    }

    private fun notifyItemChanged(bookUrl: String) {
        kotlin.runCatching {
            adapter.getItems().forEachIndexed { index, book ->
                if (bookUrl == book.bookUrl) {
                    adapter.notifyItemChanged(index, true)
                    return
                }
            }
        }
    }

    override fun observeLiveBus() {
        viewModel.upAdapterLiveData.observe(this) {
            notifyItemChanged(it)
        }
        observeEvent<String>(EventBus.EXPORT_BOOK) {
            notifyItemChanged(it)
        }
        observeEvent<String>(EventBus.UP_DOWNLOAD) {
            notifyItemChanged(it)
        }
        observeEvent<String>(EventBus.UP_DOWNLOAD_STATE) {
            updateDownloadAction()
        }
        observeEvent<Pair<Book, BookChapter>>(EventBus.SAVE_CONTENT) { (book, chapter) ->
            viewModel.cacheChapters[book.bookUrl]?.add(chapter.url)
            notifyItemChanged(book.bookUrl)
        }
    }

    private fun updateDownloadAction() {
        val running = CacheBook.isRun
        menu?.findItem(R.id.menu_download)?.apply {
            setIconCompat(if (running) R.drawable.ic_stop_black_24dp else R.drawable.ic_lucide_download)
            setTitle(if (running) R.string.stop_all_downloads else R.string.download_start)
        }
        menu?.applyTint(this)
    }

    private fun downloadGroup(all: Boolean) {
        val books = adapter.getItems().filterNot { it.isLocal }.map { it.copy() }
        if (books.isEmpty()) return toastOnUi(R.string.export_empty)
        val range = getString(if (all) R.string.download_every_chapter else R.string.download_current_chapter)
        alert(getString(R.string.action_download), getString(R.string.download_group_confirm, books.size, range)) {
            okButton {
                books.forEach { book ->
                    CacheBook.start(this@CacheActivity, book, if (all) 0 else book.durChapterIndex, book.lastChapterIndex)
                }
            }
            cancelButton()
        }
    }

    override fun export(book: Book) {
        val url = book.bookUrl
        if (ExportBookService.canRetry(url)) {
            alert(book.name, getString(R.string.export_retry_choice)) {
                positiveButton(R.string.export_upload_retry) {
                    lifecycleScope.launch {
                        ExportBookService.retryUpload(url)
                        notifyItemChanged(url)
                    }
                }
                neutralButton(R.string.export_again) { requestExport(listOf(url)) }
                cancelButton()
            }
        } else requestExport(listOf(url))
    }

    private fun exportAll() {
        val urls = adapter.getItems().map { it.bookUrl }
        if (urls.isEmpty()) return toastOnUi(R.string.no_book)
        alert(getString(R.string.export_action_all), getString(R.string.export_all_confirm, urls.size, getTypeName())) {
            okButton { requestExport(urls) }
            cancelButton()
        }
    }

    private fun requestExport(urls: List<String>) {
        val request = ExportRequest(urls, getTypeName(), enableCustomExport())
        val path = ACache.get().getAsString(exportBookPathKey)
        lifecycleScope.launch {
            if (path.isNullOrEmpty() || !canWrite(path)) selectExportFolder(request)
            else exportTo(path, request)
        }
    }

    private fun exportTo(path: String, request: ExportRequest) {
        if (request.custom) configExportSection(path, request) else startExport(path, request)
    }

    private fun configExportSection(path: String, request: ExportRequest) {
        val alertBinding = DialogSelectSectionExportBinding.inflate(layoutInflater)
            .apply {
                fun verifyExportFileNameJsStr(js: String): Boolean {
                    return tryParesExportFileName(js) && etEpubFilename.text.toString()
                        .isNotEmpty()
                }

                fun enableLyEtEpubFilenameIcon() {
                    lyEtEpubFilename.endIconMode = TextInputLayout.END_ICON_CUSTOM
                    lyEtEpubFilename.setEndIconOnClickListener {
                        appDb.bookDao.getBook(request.urls.first())?.run {
                            lyEtEpubFilename.helperText =
                                if (verifyExportFileNameJsStr(etEpubFilename.text.toString()))
                                    "${resources.getString(R.string.result_analyzed)}: ${
                                        getExportFileName(
                                            "epub",
                                            1,
                                            etEpubFilename.text.toString()
                                        )
                                    }"
                                else "Error"
                        } ?: run {
                            lyEtEpubFilename.helperText = "Error"
                            AppLog.put("未找到要导出的书籍")
                        }
                    }
                }
                etEpubSize.setText("1")
                // lyEtEpubFilename.endIconMode = TextInputLayout.END_ICON_NONE
                etEpubFilename.text?.append(AppConfig.episodeExportFileName)
                // 存储解析文件名的jsStr
                etEpubFilename.let {
                    it.setOnFocusChangeListener { _, hasFocus ->
                        if (hasFocus)
                            return@setOnFocusChangeListener
                        it.text?.run {
                            if (verifyExportFileNameJsStr(toString())) {
                                AppConfig.episodeExportFileName = toString()
                            }
                        }
                    }
                }
                tvAllExport.setOnClickListener {
                    cbAllExport.callOnClick()
                }
                tvSelectExport.setOnClickListener {
                    cbSelectExport.callOnClick()
                }
                cbSelectExport.onCheckedChangeListener = { _, isChecked ->
                    if (isChecked) {
                        etEpubSize.isEnabled = true
                        etInputScope.isEnabled = true
                        etEpubFilename.isEnabled = true
                        enableLyEtEpubFilenameIcon()
                        cbAllExport.isChecked = false
                    }
                }
                cbAllExport.onCheckedChangeListener = { _, isChecked ->
                    if (isChecked) {
                        etEpubSize.isEnabled = false
                        etInputScope.isEnabled = false
                        etEpubFilename.isEnabled = false
                        lyEtEpubFilename.endIconMode = TextInputLayout.END_ICON_NONE
                        cbSelectExport.isChecked = false
                    }
                }

                etInputScope.onFocusChangeListener =
                    View.OnFocusChangeListener { _, hasFocus ->
                        if (hasFocus) {
                            etInputScope.hint = "1-5,8,10-18"
                        } else {
                            etInputScope.hint = ""
                        }
                    }

                // 默认选择自定义导出
                cbSelectExport.callOnClick()
            }
        val alertDialog = alert(title = getString(R.string.batch_scope_title, request.urls.size)) {
            customView { alertBinding.root }
            positiveButton(R.string.ok)
            cancelButton()
        }
        alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            alertBinding.apply {
                if (cbAllExport.isChecked) {
                    startExport(path, request)
                    alertDialog.dismiss()
                    return@apply
                }
                val epubScope = etInputScope.text.toString()
                if (!verificationField(epubScope)) {
                    etInputScope.error = appCtx.getString(R.string.error_scope_input)//"请输入正确的范围"
                    return@apply
                }
                etInputScope.error = null
                val epubSize = etEpubSize.text.toString().ifBlank { "1" }.toIntOrNull()
                if (epubSize == null || epubSize <= 0) {
                    etEpubSize.error = getString(R.string.export_invalid_range)
                    return@setOnClickListener
                }
                startExport(path, request, epubScope, epubSize)
                alertDialog.dismiss()
            }
        }
    }

    private fun selectExportFolder(request: ExportRequest?) {
        pendingExport = request
        val defaults = arrayListOf<SelectItem<Int>>()
        ACache.get().getAsString(exportBookPathKey)?.takeIf { it.isNotEmpty() }?.let {
            defaults.add(SelectItem(it, -1))
        }
        exportDir.launch { otherActions = defaults }
    }

    private fun startExport(path: String, request: ExportRequest, scope: String? = null, size: Int = 1) {
        request.urls.forEach { url ->
            startService<ExportBookService> {
                action = IntentAction.start
                putExtra("bookUrl", url)
                putExtra("exportType", request.type)
                putExtra("exportPath", path)
                putExtra("epubSize", size)
                putExtra("epubScope", scope)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun alertExportFileName() {
        alert(R.string.export_file_name) {
            val message = "Variable: name, author."
            setMessage(message)
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "file name js"
                editView.setText(AppConfig.bookExportFileName)
            }
            customView { alertBinding.root }
            okButton {
                AppConfig.bookExportFileName = alertBinding.editView.text?.toString()
            }
            cancelButton()
        }
    }

    private fun getTypeName(): String {
        return exportTypes.getOrElse(AppConfig.exportType) {
            exportTypes[0]
        }
    }

    private fun showExportTypeConfig() {
        selector(R.string.export_type, exportTypes) { _, i ->
            AppConfig.exportType = i
        }
    }

    private fun showCharsetConfig() {
        alert(R.string.set_charset) {
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "charset name"
                editView.setFilterValues(charsets)
                editView.setText(AppConfig.exportCharset)
            }
            customView { alertBinding.root }
            okButton {
                val name = alertBinding.editView.text.toString().trim().ifBlank { "UTF-8" }
                runCatching { Charset.forName(name) }
                    .onSuccess { AppConfig.exportCharset = it.name() }
                    .onFailure { toastOnUi(R.string.export_charset_error) }
            }
            cancelButton()
        }
    }

    override val cacheChapters: HashMap<String, HashSet<String>>
        get() = viewModel.cacheChapters

    override fun exportProgress(bookUrl: String): Int? {
        return ExportBookService.exportProgress[bookUrl]
    }

    override fun exportMsg(bookUrl: String): String? {
        return ExportBookService.exportMsg[bookUrl]
    }

}
