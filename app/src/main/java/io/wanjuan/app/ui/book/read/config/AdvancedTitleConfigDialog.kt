package io.wanjuan.app.ui.book.read.config

import android.app.Activity.RESULT_OK
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.help.config.AdvancedTitleConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.http.newCallResponseBody
import io.wanjuan.app.help.http.okHttpClient
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.ReadMenu
import io.wanjuan.app.ui.code.CodeEditActivity
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.readText
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdvancedTitleConfigDialog : DialogFragment() {

    private val currentBook: Book?
        get() = ReadBook.book
    private var draftPreview: TitleAnimationPreview? = null
    private var onTemplateChanged: (() -> Unit)? = null
    private var currentJson: String = AdvancedTitleConfig.lottieJson.orEmpty()
        set(value) {
            field = value
            onTemplateChanged?.invoke()
        }
    private var jsonCursorPosition: Int = 0
    private val importFromNet by lazy { getString(R.string.advanced_title_import_from_net) }

    private val jsonEditLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringExtra("text")?.let { text ->
                currentJson = text
                jsonCursorPosition = result.data?.getIntExtra("cursorPosition", text.length) ?: text.length
            }
        }
    }

    private val importJson = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            if (uri.path == "/$importFromNet") {
                importNetJsonAlert()
            } else {
                runCatching {
                    uri.readText(requireContext())
                }.onSuccess { text ->
                    currentJson = text
                    jsonCursorPosition = text.length
                }.onFailure { error ->
                    context?.toastOnUi(
                        getString(R.string.advanced_title_import_failed, error.localizedMessage.orEmpty())
                    )
                }
            }
        }
    }

    private val exportJson = registerForActivityResult(HandleFileContract()) {
        val uri = it.uri
        if (uri != null) {
            val url = uri.toString()
            if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                context?.alert(R.string.advanced_title_upload_success) {
                    setMessage(url)
                    positiveButton(R.string.copy_text) {
                        requireContext().sendToClip(url)
                        context?.toastOnUi(getString(R.string.copy_complete))
                    }
                    negativeButton(R.string.cancel)
                }
            } else {
                context?.toastOnUi(getString(R.string.advanced_title_exported))
            }
        }
    }

    override fun onDestroyView() {
        draftPreview?.release()
        draftPreview = null
        onTemplateChanged = null
        super.onDestroyView()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (resources.displayMetrics.heightPixels * 0.84f).toInt()
            )
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val book = currentBook
        val globalRule = AdvancedTitleConfig.globalRule
        val bookRule = AdvancedTitleConfig.bookRule(book)
        val startRule = bookRule ?: globalRule

        val colors = ReaderSheetStyle.textReader(context)
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dpToPx(), 16.dpToPx(), 20.dpToPx(), 10.dpToPx())
        }

        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun label(text: String) = TextView(context).apply {
            this.text = text
            textSize = 14f
            setTextColor(colors.textColor)
            setPadding(0, 6.dpToPx(), 0, 6.dpToPx())
        }

        fun edit(text: String, minLines: Int = 1) = EditText(context).apply {
            setText(text)
            setTextColor(colors.textColor)
            setHintTextColor(colors.secondaryTextColor)
            background = ReaderUiStyle.rounded(context, colors.panel, 13)
            textSize = 14f
            minHeight = 42.dpToPx()
            setPadding(12.dpToPx(), 5.dpToPx(), 12.dpToPx(), 5.dpToPx())
            this.minLines = minLines
            maxLines = if (minLines > 1) 8 else 2
            setSingleLine(minLines == 1)
        }

        fun button(text: String) = TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            background = ReaderUiStyle.rounded(context, colors.panel, 18)
            setPadding(6.dpToPx(), 8.dpToPx(), 6.dpToPx(), 8.dpToPx())
            minHeight = 44.dpToPx()
            isFocusable = true
            GlassStyle.pressFeedback(this)
            textSize = 14f
            setTextColor(colors.accentTextColor)
        }

        fun sectionGap(heightDp: Int = 8) = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heightDp.dpToPx()
            )
        }

        var bookOnly = bookRule != null
        var useRegex = startRule.mode == AdvancedTitleConfig.SPLIT_REGEX
        var delimiter = startRule.delimiter
        var regex = startRule.regex
        val ruleEdit = edit("")
        fun showRule() {
            ruleEdit.hint = if (useRegex) AdvancedTitleConfig.DEFAULT_REGEX else "空格"
            ruleEdit.setText(if (useRegex) regex else delimiter.takeUnless { it == " " }.orEmpty())
            ruleEdit.setSelection(ruleEdit.text?.length ?: 0)
        }
        showRule()
        val sampleEdit = edit(ReadBook.curTextChapter?.title?.takeIf(String::isNotBlank)
            ?: getString(R.string.advanced_title_sample_default))
        val heightFactorEdit = edit(AdvancedTitleConfig.heightFactor.toString()).apply {
            hint = getString(R.string.advanced_title_height_factor_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
        }
        val titleSizeProgress = (ReadBookConfig.textSize + ReadBookConfig.titleSize).coerceAtLeast(1)
        val minimumSize = minOf(18, titleSizeProgress)
        val preview = TitleAnimationPreview(context, lifecycleScope)
        draftPreview = preview
        fun resizePreview(size: Int) {
            preview.resize(size, heightFactorEdit.text.toString().toIntOrNull() ?: AdvancedTitleConfig.DEFAULT_HEIGHT_FACTOR)
        }
        resizePreview(titleSizeProgress)
        val titleSizeValue = TextView(context).apply {
            text = titleSizeProgress.toString()
            gravity = Gravity.END
            setTextColor(colors.accentTextColor)
        }
        val titleSizeSeekBar = SeekBar(context).apply {
            max = maxOf(38, titleSizeProgress) - minimumSize
            progress = titleSizeProgress - minimumSize
            contentDescription = getString(R.string.title_font_size)
            ReaderUiStyle.styleSlider(this)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    titleSizeValue.text = (minimumSize + progress).toString()
                    resizePreview(minimumSize + progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        }
        val openEditorButton = button(getString(R.string.advanced_title_open_editor)).apply {
            setOnClickListener { openJsonEditor() }
        }

        fun buildRule(): AdvancedTitleConfig.SplitRule {
            val input = ruleEdit.text.toString()
            if (useRegex) regex = input else delimiter = input.ifEmpty { " " }
            return AdvancedTitleConfig.SplitRule(
                if (useRegex) AdvancedTitleConfig.SPLIT_REGEX else AdvancedTitleConfig.SPLIT_DELIMITER,
                delimiter, regex
            )
        }

        var removed: String? = null
        val example = button("").apply {
            background = null
            setOnClickListener {
                if (currentJson.isNotBlank()) {
                    removed = currentJson
                    currentJson = ""
                } else {
                    currentJson = removed ?: resources.openRawResource(R.raw.reader_title_hills)
                        .bufferedReader().use { it.readText() }
                    removed = null
                }
            }
        }
        fun updatePreview() {
            example.text = when {
                currentJson.isNotBlank() -> "移除动画"
                removed != null -> "恢复动画"
                else -> "载入示例"
            }
            val parts = AdvancedTitleConfig.split(sampleEdit.text.toString(), buildRule())
            preview.render(currentJson, book, parts)
        }

        heightFactorEdit.doAfterTextChanged { resizePreview(minimumSize + titleSizeSeekBar.progress) }
        listOf(ruleEdit, sampleEdit).forEach { it.doAfterTextChanged { updatePreview() } }

        fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fun rowLabel(value: String) = label(value).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        panel.addView(row().apply {
            addView(rowLabel(getString(R.string.advanced_title_dialog_title)).apply {
                textSize = 18f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            addView(example)
        })
        panel.addView(sectionGap())
        // Leave enough space for the keyboard and controls in landscape.
        val top = if (resources.configuration.screenHeightDp >= 610) panel else root
        top.addView(preview, LinearLayout.LayoutParams(-1, -2))
        root.addView(row().apply {
            addView(label(getString(R.string.title_font_size)))
            addView(titleSizeSeekBar, LinearLayout.LayoutParams(0, 46.dpToPx(), 1f))
            addView(titleSizeValue, LinearLayout.LayoutParams(38.dpToPx(), -2))
        })
        val scopeOptions = row()
        fun bindScope() {
            ReaderUiStyle.segments(scopeOptions, listOf("全局", "仅本书"), if (bookOnly) 1 else 0) {
                bookOnly = it == 1
                bindScope()
            }
        }
        bindScope()
        if (book != null) root.addView(row().apply {
            addView(rowLabel("规则范围"))
            addView(scopeOptions, LinearLayout.LayoutParams(164.dpToPx(), -2))
        })
        root.addView(sectionGap())
        val ruleOptions = row()
        fun bindRule() {
            ReaderUiStyle.segments(ruleOptions, listOf("分隔符", "正则"), if (useRegex) 1 else 0) {
                if (useRegex != (it == 1)) {
                    useRegex = it == 1
                    showRule()
                    bindRule()
                }
            }
        }
        bindRule()
        root.addView(row().apply {
            addView(rowLabel(getString(R.string.advanced_title_rule_label)))
            addView(ruleOptions, LinearLayout.LayoutParams(164.dpToPx(), -2))
        })
        root.addView(sectionGap())
        root.addView(ruleEdit)
        root.addView(sectionGap())
        root.addView(row().apply {
            addView(label("样例标题"), LinearLayout.LayoutParams(78.dpToPx(), -2))
            addView(sampleEdit, LinearLayout.LayoutParams(0, -2, 1f))
        })
        root.addView(sectionGap())
        root.addView(row().apply {
            addView(rowLabel("标题高度系数"))
            addView(heightFactorEdit, LinearLayout.LayoutParams(78.dpToPx(), -2))
        })
        root.addView(sectionGap())
        root.addView(row().apply {
            addView(rowLabel(getString(R.string.advanced_title_json_label)))
            addView(openEditorButton)
        })
        root.addView(label(getString(R.string.advanced_title_json_hint)).apply {
            textSize = 12f
            setTextColor(colors.secondaryTextColor)
        })
        root.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(button(getString(R.string.import_str)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                (layoutParams as LinearLayout.LayoutParams).marginEnd = 6.dpToPx()
                setOnClickListener {
                    importJson.launch {
                        mode = HandleFileContract.FILE
                        title = getString(R.string.advanced_title_import_title)
                        allowExtensions = arrayOf("json")
                        otherActions = arrayListOf(SelectItem(importFromNet, -1))
                    }
                }
            })
            addView(button(getString(R.string.export_str)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                (layoutParams as LinearLayout.LayoutParams).marginStart = 6.dpToPx()
                setOnClickListener {
                    val json = currentJson.trim()
                    exportJson.launch {
                        mode = HandleFileContract.EXPORT
                        fileData = HandleFileContract.FileData(
                            "advancedTitle.json",
                            json.toByteArray(),
                            "application/json"
                        )
                    }
                }
            })
        })
        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 10.dpToPx(), 0, 6.dpToPx())
            addView(button(getString(R.string.restore_default)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 8.dpToPx(), 0)
                setOnClickListener {
                    AdvancedTitleConfig.globalRule = AdvancedTitleConfig.SplitRule()
                    AdvancedTitleConfig.lottieJson = null
                    AdvancedTitleConfig.lottiePath = null
                    AdvancedTitleConfig.heightFactor = AdvancedTitleConfig.DEFAULT_HEIGHT_FACTOR
                    book?.let {
                        AdvancedTitleConfig.setBookRule(it, null)
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { it.save() }
                        }
                    }
                    activity?.findViewById<ReadMenu>(R.id.read_menu)?.refreshLayoutEditor()
                    postEvent(EventBus.UP_CONFIG, arrayListOf(5, 8))
                    dismissAllowingStateLoss()
                }
            })
            addView(button(getString(R.string.cancel)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { dismissAllowingStateLoss() }
            })
            addView(button(getString(R.string.confirm)).apply {
                val fill = WindowStyle.selectionFill(context)
                background = ReaderUiStyle.rounded(context, fill, 22)
                setTextColor(WindowStyle.onFill(fill))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                (layoutParams as LinearLayout.LayoutParams).setMargins(8.dpToPx(), 0, 0, 0)
                setOnClickListener {
                    val rule = buildRule()
                    val json = currentJson.trim()
                    if (json.isNotEmpty() && !preview.valid) {
                        context.toastOnUi(getString(R.string.advanced_title_invalid_json))
                        return@setOnClickListener
                    }
                    AdvancedTitleConfig.lottieJson = json
                    AdvancedTitleConfig.lottiePath = null
                    ReadBookConfig.titleMode = AdvancedTitleConfig.TITLE_MODE_ADVANCED
                    ReadBookConfig.titleSize = minimumSize + titleSizeSeekBar.progress - ReadBookConfig.textSize
                    ReadBookConfig.save()
                    val parsedHeight = heightFactorEdit.text?.toString()?.trim()?.toIntOrNull()
                    AdvancedTitleConfig.heightFactor = (parsedHeight
                        ?: AdvancedTitleConfig.DEFAULT_HEIGHT_FACTOR).coerceIn(30, 120)
                    if (bookOnly && book != null) {
                        AdvancedTitleConfig.setBookRule(book, rule)
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { book.save() }
                        }
                    } else {
                        AdvancedTitleConfig.globalRule = rule
                        if (bookRule != null && book != null) {
                            AdvancedTitleConfig.setBookRule(book, null)
                            lifecycleScope.launch { withContext(Dispatchers.IO) { book.save() } }
                        }
                    }
                    activity?.findViewById<ReadMenu>(R.id.read_menu)?.refreshLayoutEditor()
                    postEvent(EventBus.UP_CONFIG, arrayListOf(5, 8))
                    dismissAllowingStateLoss()
                }
            })
        }

        updatePreview()

        val scrollView = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(ContextCompat.getColor(context, android.R.color.transparent))
            addView(
                root,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        onTemplateChanged = {
            updatePreview()
            scrollView.post { scrollView.smoothScrollTo(0, 0) }
        }
        if (currentJson.isBlank() && !AdvancedTitleConfig.lottiePath.isNullOrBlank()) {
            lifecycleScope.launch {
                val legacy = withContext(Dispatchers.IO) { AdvancedTitleConfig.templateSource() }
                if (draftPreview === preview && currentJson.isBlank() && legacy != null) currentJson = legacy
            }
        }
        panel.addView(scrollView, LinearLayout.LayoutParams(-1, 0, 1f))
        panel.addView(actionRow)
        panel.background = ReaderUiStyle.rounded(context, colors.surface, 26)
        panel.clipToOutline = true
        return AlertDialog.Builder(context)
            .setView(panel)
            .create()
    }

    private fun importNetJsonAlert() {
        context?.alert(R.string.advanced_title_input_url) {
            val input = EditText(requireContext()).apply { hint = "https://..." }
            customView { input }
            okButton {
                val url = input.text?.toString().orEmpty().trim()
                if (url.isNotEmpty()) importNetJson(url)
            }
            cancelButton()
        }
    }

    private fun importNetJson(url: String) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    okHttpClient.newCallResponseBody {
                        url(url)
                    }.use { body ->
                        body.string()
                    }
                }
            }.onSuccess { text ->
                currentJson = text
                jsonCursorPosition = text.length
            }.onFailure { error ->
                context?.toastOnUi(
                    getString(R.string.advanced_title_import_net_failed, error.localizedMessage.orEmpty())
                )
            }
        }
    }

    private fun openJsonEditor() {
        jsonEditLauncher.launch(Intent(requireActivity(), CodeEditActivity::class.java).apply {
            putExtra("text", currentJson)
            putExtra("title", getString(R.string.advanced_title_json_label))
            putExtra("cursorPosition", jsonCursorPosition.coerceIn(0, currentJson.length))
        })
    }
}
