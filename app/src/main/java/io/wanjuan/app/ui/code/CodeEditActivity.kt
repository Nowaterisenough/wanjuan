package io.wanjuan.app.ui.code

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import io.github.rosemoe.sora.event.PublishSearchResultEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.util.regex.RegexBackrefGrammar
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.ActivityCodeEditBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.ui.about.AppLogDialog
import io.wanjuan.app.ui.code.config.ChangeThemeDialog
import io.wanjuan.app.ui.code.config.SettingsDialog
import io.wanjuan.app.ui.widget.keyboard.KeyboardToolPop
import io.wanjuan.app.utils.imeHeight
import io.wanjuan.app.utils.navigationBarHeight
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.setOnApplyWindowInsetsListenerCompat
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.showHelp
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import java.util.regex.PatternSyntaxException

class CodeEditActivity :
    VMBaseActivity<ActivityCodeEditBinding, CodeEditViewModel>(),
    KeyboardToolPop.CallBack, ChangeThemeDialog.CallBack, SettingsDialog.CallBack {
    companion object {
        private var isInitialized = false
        private var findText = ""
        private var replaceText = ""
        private var isRegex = true
    }
    override val binding by viewBinding(ActivityCodeEditBinding::inflate)
    override val viewModel by viewModels<CodeEditViewModel>()
    private val softKeyboardTool by lazy {
        KeyboardToolPop(this, lifecycleScope, binding.root, this)
    }
    private val editor: CodeEditor by lazy { binding.editText }
    private val editorSearcher: EditorSearcher by lazy { editor.searcher }
    private var menuSaveBtn: MenuItem? = null

    private val isDark
        get() = AppConfig.editTemeAuto && ThemeConfig.isDarkTheme()
    private var themeIndex = -1

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        softKeyboardTool.attachToWindow(window)
        editor.colorScheme = TextMateColorScheme2.create(ThemeRegistry.getInstance()) //先设置颜色,避免一开始的白屏
        viewModel.initData(intent) {
            editor.apply {
                viewModel.title?.let {
                    binding.titleBar.title = it
                }
                // IME 组合态和提交态同时触发配对时会出现 `())` 这类重复闭合
                getProps().autoCompletionOnComposing = false
                nonPrintablePaintingFlags = AppConfig.editNonPrintable
                setEditorLanguage(viewModel.language)
                upEdit(AppConfig.editFontScale, null, AppConfig.editAutoWrap)
                setText(viewModel.workingText ?: viewModel.initialText)
                editorReady = true
                editable = viewModel.writable
                menuSaveBtn?.isVisible = viewModel.writable
                invalidateOptionsMenu()
                requestFocus()
                postDelayed({
                    val pos = cursor.indexer.getCharPosition(viewModel.cursorPosition)
                    setSelection(pos.line, pos.column, true)
                }, 360) // 进行延时,确保加载渲染完成,从而确保光标能显示跳转到长文本最后
            }
        }
        initView()
    }

    private fun initView() {
        initSearch()
        binding.root.setOnApplyWindowInsetsListenerCompat { _, windowInsets ->
            softKeyboardTool.initialPadding = windowInsets.imeHeight
            binding.searchGroup.updatePadding(bottom = windowInsets.navigationBarHeight)
            windowInsets
        }
    }

    private var editorReady = false

    override fun onPause() {
        if (editorReady && !isFinishing && intent.hasExtra(SourceEditSession.EXTRA)) {
            SourceEditSession.checkpoint(intent, editor.text.toString())
        }
        super.onPause()
    }

    override fun onDestroy() {
        softKeyboardTool.dismiss()
        super.onDestroy()
        editorSearcher.stopSearch()
        editor.release()
    }

    /**
     * 使用super.finish(),防止循环回调
     * */
    private fun fieldResult() = Intent().apply {
        putExtra("fieldKey", this@CodeEditActivity.intent.getStringExtra("fieldKey"))
        putExtra("fieldTab", this@CodeEditActivity.intent.getIntExtra("fieldTab", 0))
    }

    private fun save(check: Boolean) {
        if (!viewModel.writable) return super.finish()
        val text = editor.text.toString()
        val cursorPos = editor.cursor?.left ?: 0
        when {
            text == viewModel.initialText -> {
                if (cursorPos > 0) {
                    val result = fieldResult().apply {
                        putExtra("cursorPosition", cursorPos)
                    }
                    setResult(RESULT_OK, result)
                }
                super.finish()
            }
            check -> {
                alert(R.string.editor_unsaved) {
                    positiveButton(R.string.editor_continue)
                    negativeButton(R.string.editor_discard) {
                        if (cursorPos > 0) {
                            val result = fieldResult().apply {
                                putExtra("cursorPosition", cursorPos)
                            }
                            setResult(RESULT_OK, result)
                        }
                        super.finish()
                    }
                }
            }
            else -> {
                val result = fieldResult().apply {
                    SourceEditSession.result(this@CodeEditActivity.intent, this, text)
                    putExtra("cursorPosition", cursorPos)
                }
                setResult(RESULT_OK, result)
                super.finish()
            }
        }
    }

    override fun upEdit(fontSize: Int?, autoComplete: Boolean?, autoWarp: Boolean?, editNonPrintable: Int?) {
        if (fontSize != null) {
            editor.setTextSize(fontSize.toFloat())
        }
        if (autoComplete != null) {
            viewModel.language?.isAutoCompleteEnabled = autoComplete
            editor.setEditorLanguage(viewModel.language)
        }
        if (autoWarp != null) {
            editor.isWordwrap = autoWarp
        }
        if (editNonPrintable != null) {
            editor.nonPrintablePaintingFlags = editNonPrintable
        }
    }

    override fun initTheme() {
        super.initTheme()
        if (!isInitialized) {
            viewModel.initSora()
            isInitialized = true
        }
        val index = if (isDark) {
            AppConfig.editThemeDark
        } else {
            AppConfig.editTheme
        }
        upTheme(index)
        themeIndex = index
    }

    override fun upTheme(index: Int) {
        if (themeIndex != index) {
            viewModel.loadTextMateThemes(index)
            editor.setEditorLanguage(viewModel.language) //每次更改颜色后需要再执行一次语言设置,防止切换主题后高亮颜色不正确
            themeIndex = index
        }
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.code_edit_activity, menu)
        menuSaveBtn = menu.findItem(R.id.menu_save).apply {
            isVisible = viewModel.writable
        }
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.menu_format_code)?.isVisible = viewModel.writable
        menu.findItem(R.id.menu_auto_wrap)?.isChecked = AppConfig.editAutoWrap
        return super.onPrepareOptionsMenu(menu)
    }

    private fun initSearch() = binding.run {
        listOf(btnPrevious, btnNext, btnCloseFind, btnCloseReplace).forEach {
            it.setColorFilter(secondaryTextColor)
        }
        WindowStyle.field(etFind)
        WindowStyle.field(etReplace)
        WindowStyle.action(btnReplace, WindowStyle.Action.LINK)
        WindowStyle.action(btnReplaceAll, WindowStyle.Action.PRIMARY)
        switchRegex.isChecked = isRegex
        switchRegex.setOnCheckedChangeListener { _, checked ->
            isRegex = checked
            runSearch()
        }
        etFind.setText(findText)
        etReplace.setText(replaceText)
        etFind.doAfterTextChanged {
            findText = it.toString()
            runSearch()
        }
        etReplace.doAfterTextChanged { replaceText = it.toString() }
        editor.subscribeEvent(PublishSearchResultEvent::class.java) { _, _ ->
            if (searchGroup.isVisible) updateSearchResults()
        }
        editor.subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
            if (searchGroup.isVisible && event.cause == SelectionChangeEvent.CAUSE_SEARCH) {
                updateSearchResults()
            }
        }
        btnCloseFind.setOnClickListener { closeSearch() }
        btnPrevious.setOnClickListener { editorSearcher.gotoPrevious() }
        btnNext.setOnClickListener { editorSearcher.gotoNext() }
        btnReplace.setOnClickListener {
            if (!replaceGroup.isVisible) {
                replaceGroup.isVisible = true
                updateSearchResults()
                etReplace.requestFocus()
            } else if (editorSearcher.hasQuery()) {
                editorSearcher.replaceCurrentMatch(etReplace.text.toString())
            }
        }
        btnCloseReplace.setOnClickListener {
            replaceGroup.isVisible = false
            updateSearchResults()
            etFind.requestFocus()
        }
        btnReplaceAll.setOnClickListener {
            val count = editorSearcher.matchedPositionCount
            val replacement = etReplace.text.toString()
            alert(getString(R.string.editor_replace_confirm, count)) {
                cancelButton()
                positiveButton(R.string.editor_replace_all) {
                    if (editorSearcher.hasQuery()) editorSearcher.replaceAll(replacement)
                }
            }
        }
    }

    private fun search() = binding.run {
        searchGroup.isVisible = true
        btnReplace.isVisible = viewModel.writable
        replaceGroup.isVisible = false
        etFind.requestFocus()
        etFind.selectAll()
        runSearch()
    }

    private fun closeSearch() {
        binding.searchGroup.isVisible = false
        editorSearcher.stopSearch()
        editor.requestFocus()
        editor.invalidate()
    }

    private fun runSearch() {
        if (!binding.searchGroup.isVisible) return
        val text = binding.etFind.text.toString()
        editorSearcher.stopSearch()
        editor.invalidate()
        updateSearchResults()
        if (text.isEmpty()) return
        val mode = if (isRegex) SearchOptions.TYPE_REGULAR_EXPRESSION else SearchOptions.TYPE_NORMAL
        try {
            editorSearcher.search(text, SearchOptions(mode, !isRegex, RegexBackrefGrammar.DEFAULT))
        } catch (_: PatternSyntaxException) {
            editorSearcher.stopSearch()
            updateSearchResults(invalid = true)
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateSearchResults(invalid: Boolean = false) = binding.run {
        val total = if (editorSearcher.hasQuery()) editorSearcher.matchedPositionCount else 0
        val current = if (total > 0) editorSearcher.currentMatchedPositionIndex + 1 else 0
        tvSearchResult.text = when {
            invalid -> getString(R.string.editor_invalid_regex)
            current > 0 -> "$current/$total"
            else -> total.toString()
        }
        btnPrevious.isEnabled = total > 0
        btnNext.isEnabled = total > 0
        btnPrevious.alpha = if (total > 0) 1f else .4f
        btnNext.alpha = btnPrevious.alpha
        btnReplace.isEnabled = !replaceGroup.isVisible || total > 0
        btnReplaceAll.isVisible = replaceGroup.isVisible && viewModel.writable
        btnReplaceAll.isEnabled = total > 0
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_search -> search()
            R.id.menu_save -> save(false)
            R.id.menu_format_code -> if (viewModel.writable) viewModel.formatCode(editor)
            R.id.menu_change_theme -> showDialogFragment(ChangeThemeDialog())
            R.id.menu_config_settings -> showDialogFragment(SettingsDialog())
            R.id.menu_auto_wrap -> {
                item.isChecked = !AppConfig.editAutoWrap
                upEdit(autoWarp = !AppConfig.editAutoWrap)
                putPrefBoolean(PreferKey.editAutoWrap, !AppConfig.editAutoWrap)
            }
            R.id.menu_log -> showDialogFragment<AppLogDialog>()
        }
        return super.onCompatOptionsItemSelected(item)
    }

    override fun finish() {
        if (binding.searchGroup.isVisible) closeSearch() else save(true)
    }

    override fun helpActions(): List<SelectItem<String>> {
        return arrayListOf(
            SelectItem("书源教程", "ruleHelp"),
            SelectItem("订阅源教程", "rssRuleHelp"),
            SelectItem("js教程", "jsHelp"),
            SelectItem("正则教程", "regexHelp")
        )
    }

    override fun onHelpActionSelect(action: String) {
        when (action) {
            "ruleHelp" -> showHelp("ruleHelp")
            "rssRuleHelp" -> showHelp("rssRuleHelp")
            "jsHelp" -> showHelp("jsHelp")
            "regexHelp" -> showHelp("regexHelp")
        }
    }

    override fun sendText(text: String) {
        val view = window.decorView.findFocus()
        if (view is TextInputEditText) {
            var start = view.selectionStart
            var end = view.selectionEnd
            if (start > end) {
                val temp = start
                start = end
                end = temp
            }
            if (text.isNotEmpty()) {
                val edit = view.editableText//获取EditText的文字
                if (start < 0 || start >= edit.length) {
                    edit.append(text)
                } else {
                    edit.replace(start, end, text)//光标所在位置插入文字
                }
            }
        }
        else if (viewModel.writable) {
            editor.insertText(text, text.length)
        }
    }

    override fun onUndoClicked() {
        val input = currentFocus as? TextInputEditText
        if (input != null) input.onTextContextMenuItem(android.R.id.undo)
        else if (viewModel.writable) editor.undo()
    }

    override fun onRedoClicked() {
        val input = currentFocus as? TextInputEditText
        if (input != null) input.onTextContextMenuItem(android.R.id.redo)
        else if (viewModel.writable) editor.redo()
    }
}
