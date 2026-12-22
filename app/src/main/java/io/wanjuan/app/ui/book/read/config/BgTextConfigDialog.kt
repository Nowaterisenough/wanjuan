package io.wanjuan.app.ui.book.read.config

import android.annotation.SuppressLint
import android.content.DialogInterface
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.graphics.toColorInt
import androidx.core.view.isGone
import com.jaredrummler.android.colorpicker.ColorPickerDialog
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.databinding.DialogReadBgTextBinding
import io.wanjuan.app.databinding.ItemBgImageBinding
import io.wanjuan.app.help.DefaultData
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.http.newCallResponseBody
import io.wanjuan.app.help.http.okHttpClient
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.dialogs.selector
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.lib.theme.getPrimaryTextColor
import io.wanjuan.app.lib.theme.getSecondaryTextColor
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.Diagram
import io.wanjuan.app.ui.book.read.ReadMenuThemeSuite
import io.wanjuan.app.ui.book.read.ReaderSampleView
import io.wanjuan.app.ui.book.read.ReaderExcerpt
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.ui.book.read.illustrate
import io.wanjuan.app.ui.book.read.underlineLabels
import io.wanjuan.app.ui.book.read.ReadBookActivity
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.FileDoc
import io.wanjuan.app.utils.FileUtils
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.MD5Utils
import io.wanjuan.app.utils.compress.ZipUtils
import io.wanjuan.app.utils.createFileIfNotExist
import io.wanjuan.app.utils.createFileReplace
import io.wanjuan.app.utils.createFolderReplace
import io.wanjuan.app.utils.delete
import io.wanjuan.app.utils.externalCache
import io.wanjuan.app.utils.externalFiles
import io.wanjuan.app.utils.find
import io.wanjuan.app.utils.getFile
import io.wanjuan.app.utils.inputStream
import io.wanjuan.app.utils.longToast
import io.wanjuan.app.utils.openInputStream
import io.wanjuan.app.utils.openOutputStream
import io.wanjuan.app.utils.outputStream
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.printOnDebug
import io.wanjuan.app.utils.readBytes
import io.wanjuan.app.utils.readUri
import io.wanjuan.app.utils.stackTraceStr
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import splitties.init.appCtx
import java.io.File
import java.io.FileOutputStream
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.help.http.addHeaders
import io.wanjuan.app.help.http.newCallResponse
import io.wanjuan.app.model.analyzeRule.AnalyzeUrl
import kotlinx.coroutines.launch

class BgTextConfigDialog : BaseDialogFragment(R.layout.dialog_read_bg_text) {

    companion object {
        const val TEXT_COLOR = 121
        const val BG_COLOR = 122
        const val TEXT_ACCENT_COLOR = 123
    }

    private val binding by viewBinding(DialogReadBgTextBinding::bind)
    private var after: ReaderSampleView? = null
    private val configFileName = "readConfig.zip"
    private val adapter by lazy { BgAdapter(requireContext(), secondaryTextColor) }
    private var primaryTextColor = 0
    private var secondaryTextColor = 0
    private val importFormNet = "网络导入"
    private val selectBgImage = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            setBgFromUri(uri)
        }
    }
    private val selectExportDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            exportConfig(uri)
        }
    }
    private val selectImportDoc = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            if (uri.path == "/$importFormNet") {
                importNetConfigAlert()
            } else {
                importConfig(uri)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.run {
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawableResource(android.R.color.transparent)
            decorView.setPadding(0, 0, 0, 0)
            val attr = attributes
            attr.dimAmount = 0.0f
            attr.gravity = Gravity.BOTTOM
            attributes = attr
            val height = (resources.displayMetrics.heightPixels * .86f).toInt().coerceAtMost(760.dpToPx())
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height)
        }
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        (activity as ReadBookActivity).bottomDialog++
        ReaderUiStyle.styleLabels(view)
        initView()
        initData()
        initEvent()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        ReadBookConfig.save()
        (activity as ReadBookActivity).bottomDialog--
    }

    override fun onDestroyView() {
        after = null
        super.onDestroyView()
    }

    override fun observeLiveBus() {
        observeEvent<ArrayList<Int>>(EventBus.UP_CONFIG) { flags ->
            if (view == null) return@observeEvent
            // Shadow and underline changes already update both the slider and the sample locally.
            if (1 in flags || (2 in flags && (9 !in flags || 11 in flags))) refreshPreview()
        }
    }

    private fun refreshPreview() = with(binding) {
        val style = ReadMenuThemeSuite.captureCurrent("")
        after?.bind(style)
        val colors = ReaderSheetStyle.textReader(requireContext())
        fun swatch(button: TextView, color: Int) {
            val chip = ReaderUiStyle.rounded(button.context, color, 9, colors.stroke).apply {
                setBounds(0, 0, 17.dpToPx(), 17.dpToPx())
            }
            val inset = if (resources.configuration.screenWidthDp < 365) 5.dpToPx() else 10.dpToPx()
            button.setPadding(inset, 0, inset, 0)
            button.setCompoundDrawablesRelative(chip, null, null, null)
            button.compoundDrawablePadding = 5.dpToPx()
        }
        swatch(tvTextColor, style.textColor)
        swatch(tvBgColor, style.backgroundColor)
        swatch(tvTextAccentColor, style.textAccent ?: style.textColor)
        sbBgAlpha.progress = style.bgAlpha
    }

    private fun refreshEffects() {
        after?.setEffects(ReadBookConfig.bgAlpha, ReadBookConfig.paperInkStrength, ReadBookConfig.underlineMode)
    }

    private fun initView() = binding.run {
        val palette = ReaderSheetStyle.textReader(requireContext())
        primaryTextColor = palette.textColor
        secondaryTextColor = palette.secondaryTextColor
        rootView.background = ReaderSheetStyle.topSheetDrawable(palette)
        rootView.clipToOutline = true
        styleTitle.textSize = 19f
        beforeLabel.textSize = 13f
        afterLabel.textSize = 13f
        listOf(styleTitle, tvNameTitle, tvName, swDarkStatusIcon, swScrollFollowBg, tvBgImage)
            .forEach { it.setTextColor(palette.textColor) }
        beforeLabel.setTextColor(palette.secondaryTextColor)
        afterLabel.setTextColor(palette.accentTextColor)
        ivEdit.setColorFilter(secondaryTextColor, PorterDuff.Mode.SRC_IN)
        tvRestore.setTextColor(palette.secondaryTextColor)
        done.setTextColor(palette.accentTextColor)
        done.setOnClickListener { dismiss() }
        val excerpt = ReaderExcerpt.current()
        val initial = ReadMenuThemeSuite.captureCurrent("")
        val compact = resources.configuration.screenHeightDp < 600
        previewRow.layoutParams = previewRow.layoutParams.apply { height = (if (compact) 76 else 115).dpToPx() }
        repeat(2) { side ->
            val sample = ReaderSampleView(requireContext(), viewLifecycleOwner.lifecycleScope, excerpt,
                ReaderSampleView.Mode.Paper, initial)
            previewRow.addView(sample, LinearLayout.LayoutParams(0, -1, 1f).apply {
                if (side == 1) marginStart = 10.dpToPx()
            })
            if (side == 1) after = sample
        }
        listOf(tvTextColor, tvBgColor, tvTextAccentColor, ivImport, ivExport, ivDelete).forEach {
            it.background = ReaderUiStyle.rounded(it.context, palette.panel, 15)
            it.setTextColor(palette.textColor)
            it.textSize = if (resources.configuration.screenWidthDp < 365) 12f else 14f
            GlassStyle.pressFeedback(it)
        }
        sbBgAlpha.styleForPreview()
        sbBgAlpha.valueFormat = { "$it%" }
        dsbTextShadow.styleForPreview()
        listOf(dsbTextShadow, sbBgAlpha).forEach { slider ->
            slider.findViewById<TextView>(R.id.tv_seek_title).setTextColor(palette.textColor)
            slider.findViewById<TextView>(R.id.tv_seek_value).setTextColor(palette.accentTextColor)
            listOf(R.id.iv_seek_plus, R.id.iv_seek_reduce).forEach {
                slider.findViewById<android.widget.ImageView>(it).setColorFilter(palette.textColor)
            }
        }
        dsbTextShadow.valueFormat = {
            if (it == 0) getString(R.string.jf_convert_o) else "$it%"
        }
        underlineRow.isGone = ReadBook.book?.isImage == true
        recyclerView.adapter = adapter
        adapter.addHeaderView {
            ItemBgImageBinding.inflate(layoutInflater, it, false).apply {
                tvName.setTextColor(secondaryTextColor)
                tvName.text = getString(R.string.select_image)
                ivBg.setImageResource(R.drawable.ic_image)
                ivBg.setColorFilter(primaryTextColor, PorterDuff.Mode.SRC_IN)
                root.setOnClickListener {
                    selectBgImage.launch {
                        mode = HandleFileContract.IMAGE
                    }
                }
            }
        }
        requireContext().assets.list("bg")?.let {
            adapter.setItems(it.toList())
        }
    }

    private fun showUnderlineOptions() {
        val selected = ReadBookConfig.underlineMode
        ReaderUiStyle.segments(binding.underlineOptions, underlineLabels, selected) { mode ->
            if (mode != selected) {
                ReadBookConfig.underlineMode = mode
                refreshEffects()
                showUnderlineOptions()
                postEvent(EventBus.UP_CONFIG, arrayListOf(6, 9, 11))
            }
        }
        binding.underlineOptions.illustrate(underlineLabels.map { Diagram.Underline }, selected)
    }

    @SuppressLint("InflateParams")
    private fun initData() = with(ReadBookConfig.durConfig) {
        binding.tvName.text = name.ifBlank { "文字" }
        binding.swDarkStatusIcon.isChecked = curStatusIconDark()
        binding.swScrollFollowBg.isChecked = curReadScrollFollowBackground()
        if (!binding.underlineRow.isGone) showUnderlineOptions()
        binding.sbBgAlpha.progress = bgAlpha
        binding.dsbTextShadow.progress = ReadBookConfig.paperInkStrength
        refreshPreview()
    }

    @SuppressLint("InflateParams")
    private fun initEvent() {
        binding.ivEdit.setOnClickListener {
            alert(R.string.style_name) {
                val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                    editView.hint = getString(R.string.style_name)
                    editView.setText(ReadBookConfig.durConfig.name)
                }
                customView { alertBinding.root }
                okButton {
                    alertBinding.editView.text?.toString()?.let {
                        binding.tvName.text = it
                        ReadBookConfig.durConfig.name = it
                    }
                }
                cancelButton()
            }
        }
        binding.tvRestore.setOnClickListener {
            val defaultConfigs = DefaultData.readConfigs
            val layoutNames = defaultConfigs.map { it.name }
            context?.selector("选择预设布局", layoutNames) { _, i ->
                if (i >= 0) {
                    ReadBookConfig.durConfig = defaultConfigs[i].copy()
                    initData()
                    postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 5))
                }
            }
        }
        binding.swDarkStatusIcon.setOnCheckedChangeListener { _, isChecked ->
            ReadBookConfig.durConfig.setCurStatusIconDark(isChecked)
            (activity as? ReadBookActivity)?.upSystemUiVisibility()
        }
        binding.swScrollFollowBg.setOnCheckedChangeListener { _, isChecked ->
            ReadBookConfig.durConfig.setCurReadScrollFollowBackground(isChecked)
            postEvent(EventBus.UP_CONFIG, arrayListOf(1, 5))
        }
        val updateTextShadow: (Int) -> Unit = {
            ReadBookConfig.paperInkStrength = it
            refreshEffects()
            postEvent(EventBus.UP_CONFIG, arrayListOf(2, 9, 6))
        }
        binding.dsbTextShadow.onChanging = updateTextShadow
        binding.dsbTextShadow.onChanged = updateTextShadow
        binding.tvTextColor.setOnClickListener {
            ColorPickerDialog.newBuilder()
                .setColor(ReadBookConfig.textColor)
                .setShowAlphaSlider(false)
                .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
                .setDialogId(TEXT_COLOR)
                .show(requireActivity())
        }
        binding.tvTextAccentColor.setOnClickListener {
            ColorPickerDialog.newBuilder()
                .setColor(ReadBookConfig.textAccentColor)
                .setShowAlphaSlider(false)
                .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
                .setDialogId(TEXT_ACCENT_COLOR)
                .show(requireActivity())
        }
        binding.tvBgColor.setOnClickListener {
            val bgColor = with(ReadBookConfig.durConfig) {
                if (curBgType() == 0) curBgStr().toColorInt() else ReadBookConfig.bgMeanColor
            }
            ColorPickerDialog.newBuilder()
                .setColor(bgColor)
                .setShowAlphaSlider(false)
                .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
                .setDialogId(BG_COLOR)
                .show(requireActivity())
        }
        binding.tvBgColor.apply {
            TooltipCompat.setTooltipText(this, text)
        }
        binding.ivImport.setOnClickListener {
            selectImportDoc.launch {
                mode = HandleFileContract.FILE
                title = getString(R.string.import_str)
                allowExtensions = arrayOf("zip")
                otherActions = arrayListOf(SelectItem(importFormNet, -1))
            }
        }
        binding.ivExport.setOnClickListener {
            selectExportDir.launch {
                title = getString(R.string.export_str)
            }
        }
        binding.ivDelete.setOnClickListener {
            if (ReadBookConfig.deleteDur()) {
                postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 5))
                dismissAllowingStateLoss()
            } else {
                toastOnUi("至少保留一种样式")
            }
        }
        val updateOpacity: (Int) -> Unit = {
            ReadBookConfig.bgAlpha = it
            refreshEffects()
            postEvent(EventBus.UP_CONFIG, arrayListOf(3))
        }
        binding.sbBgAlpha.onChanging = updateOpacity
        binding.sbBgAlpha.onChanged = updateOpacity
    }

    private fun exportConfig(uri: Uri) {
        val exportFileName = if (ReadBookConfig.config.name.isBlank()) {
            configFileName
        } else {
            "${ReadBookConfig.config.name}.zip"
        }
        execute {
            val exportFiles = arrayListOf<File>()
            val configDir = requireContext().externalCache.getFile("readConfig")
            configDir.createFolderReplace()
            val configFile = configDir.getFile("readConfig.json")
            configFile.createFileReplace()
            val config = ReadBookConfig.getExportConfig()
            val fontPath = ReadBookConfig.textFont
            if (fontPath.isNotEmpty() && BuiltInReadFonts.assetPath(fontPath) == null) {
                val fontDoc = FileDoc.fromFile(fontPath)
                val fontName = fontDoc.name
                val fontInputStream = fontDoc.openInputStream().getOrNull()
                fontInputStream?.use {
                    val fontExportFile = FileUtils.createFileIfNotExist(configDir, fontName)
                    fontExportFile.outputStream().use { out ->
                        it.copyTo(out)
                    }
                    config.textFont = fontName
                    exportFiles.add(fontExportFile)
                }
            }
            configFile.writeText(GSON.toJson(config))
            exportFiles.add(configFile)
            repeat(3) {
                val path = ReadBookConfig.durConfig.getBgPath(it) ?: return@repeat
                val bgExportFile = copyBgImage(path, configDir) ?: return@repeat
                exportFiles.add(bgExportFile)
            }
            val configZipPath = FileUtils.getPath(requireContext().externalCache, configFileName)
            if (ZipUtils.zipFiles(exportFiles, File(configZipPath))) {
                val exportDir = FileDoc.fromDir(uri)
                exportDir.find(exportFileName)?.delete()
                val exportFileDoc = exportDir.createFileIfNotExist(exportFileName)
                exportFileDoc.openOutputStream().getOrThrow().use { out ->
                    File(configZipPath).inputStream().use {
                        it.copyTo(out)
                    }
                }
            }
        }.onSuccess {
            toastOnUi("导出成功, 文件名为 $exportFileName")
        }.onError {
            it.printOnDebug()
            AppLog.put("导出失败:${it.localizedMessage}", it)
            longToast("导出失败:${it.localizedMessage}")
        }
    }

    private fun copyBgImage(path: String, configDir: File): File? {
        val bgName = FileUtils.getName(path)
        val bgFile = File(path)
        if (bgFile.exists()) {
            val bgExportFile = File(FileUtils.getPath(configDir, bgName))
            if (!bgExportFile.exists()) {
                bgFile.copyTo(bgExportFile)
                return bgExportFile
            }
        }
        return null
    }

    @SuppressLint("InflateParams")
    private fun importNetConfigAlert() {
        alert("输入地址") {
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater)
            customView { alertBinding.root }
            okButton {
                alertBinding.editView.text?.toString()?.let { url ->
                    importNetConfig(url)
                }
            }
            cancelButton()
        }
    }

    private fun importNetConfig(url: String) {
        execute {
            okHttpClient.newCallResponseBody {
                url(url)
            }.bytes().let {
                importConfig(it)
            }
        }.onError {
            longToast(it.stackTraceStr)
        }
    }

    private fun importConfig(uri: Uri) {
        execute {
            importConfig(uri.readBytes(requireContext()))
        }.onError {
            it.printOnDebug()
            longToast("导入失败:${it.localizedMessage}")
        }
    }

    private fun importConfig(byteArray: ByteArray) {
        execute {
            ReadBookConfig.import(byteArray)
        }.onSuccess {
            ReadBookConfig.durConfig = it
            if (view != null) initData()
            postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 5))
            toastOnUi("导入成功")
        }.onError {
            it.printOnDebug()
            longToast("导入失败:${it.localizedMessage}")
        }
    }

    private fun setBgFromUri(uri: Uri) {
        if (uri.scheme?.lowercase() in listOf("http", "https")) {
            lifecycleScope.launch {
                kotlin.runCatching {
                    appCtx.toastOnUi("下载图片中...")
                    val analyzeUrl = AnalyzeUrl(uri.toString())
                    val url = analyzeUrl.urlNoQuery
                    var file = requireContext().externalFiles
                    val res = okHttpClient.newCallResponse(0) {
                        addHeaders(analyzeUrl.headerMap)
                        url(url)
                    }
                    val contentType = res.header("Content-Type") ?: "image/jpeg"
                    val imageType = when {
                        contentType.contains("png", ignoreCase = true) -> "png"
                        contentType.contains("gif", ignoreCase = true) -> "gif"
                        contentType.contains("webp", ignoreCase = true) -> "webp"
                        else -> "jpg"
                    }
                    val suffix = if (url.contains(".9.png", true)) {
                        ".9.png"
                    } else {
                        ".$imageType"
                    }
                    val fileName = MD5Utils.md5Encode(url) + suffix
                    file = FileUtils.createFileIfNotExist(file, "bg", fileName)
                    res.body.byteStream().use { inputStream ->
                        FileOutputStream(file).use { outputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }
                    ReadBookConfig.durConfig.setCurBg(2, fileName)
                    postEvent(EventBus.UP_CONFIG, arrayListOf(1))
                }.onSuccess {
                    appCtx.toastOnUi("设定成功")
                }.onFailure {
                    appCtx.toastOnUi(it.localizedMessage)
                }
            }
            return
        }
        readUri(uri) { fileDoc, inputStream ->
            kotlin.runCatching {
                var file = requireContext().externalFiles
                val suffix = if (fileDoc.name.contains(".9.png", true)) {
                    ".9.png"
                } else {
                    "." + fileDoc.name.substringAfterLast(".")
                }
                val fileName = uri.inputStream(requireContext()).getOrThrow().use {
                    MD5Utils.md5Encode(it) + suffix
                }
                file = FileUtils.createFileIfNotExist(file, "bg", fileName)
                FileOutputStream(file).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
                ReadBookConfig.durConfig.setCurBg(2, fileName)
                postEvent(EventBus.UP_CONFIG, arrayListOf(1))
            }.onFailure {
                appCtx.toastOnUi(it.localizedMessage)
            }
        }
    }
}
