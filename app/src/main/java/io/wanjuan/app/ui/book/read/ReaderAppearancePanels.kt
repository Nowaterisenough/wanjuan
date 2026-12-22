package io.wanjuan.app.ui.book.read

import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import io.wanjuan.app.R
import io.wanjuan.app.constant.PageAnim
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.font.ReaderFontLibrary
import io.wanjuan.app.utils.toastOnUi
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ReadMenuWorkbench.buildAppearanceTab(index: Int, body: LinearLayout) {
    when (index) {
        0 -> {
            val size = ReadBookConfig.textSize
            val sizeRow = control(body)
            fun sizeStep(label: String, amount: Int) = icon(
                if (amount < 0) R.drawable.ic_reader_minus else R.drawable.ic_reader_plus,
                label, palette.text
            ) {
                ReadBookConfig.textSize = (ReadBookConfig.textSize + amount).coerceIn(5, 70)
                changed(true)
            }
            sizeRow.addView(sizeStep("减小字号", -1), LayoutParams(dp(44), dp(44)))
            val value = text(size.toString(), color = palette.accentText)
            sizeRow.addView(readerSlider("字号", size, minOf(size, 12), maxOf(size, 40),
                preview = { value.text = it.toString() }) {
                ReadBookConfig.textSize = it
                changed()
            }, LayoutParams(0, dp(46), 1f))
            sizeRow.addView(value)
            sizeRow.addView(sizeStep("增大字号", 1), LayoutParams(dp(44), dp(44)))
            val fonts = listOf("宋体", "黑体", "楷体", "等宽")
            val systemFonts = listOf(1, 0, -1, 2)
            val selected = when {
                ReadBookConfig.textFont.isBlank() -> systemFonts.indexOf(ReadBookConfig.systemTypeface)
                kaiFont.containsMatchIn(ReadBookConfig.textFont) -> 2
                else -> -1
            }
            segmentedOption(body, "字体", fonts, selected) { index ->
                if (index == 2) selectKaiFont() else {
                    ReadBookConfig.textFont = ""
                    ReadBookConfig.systemTypeface = systemFonts[index]
                    changed(true)
                }
            }
            val lineSpacings = listOf(16, 18, 22)
            segmentedOption(body, "行距", listOf("紧凑", "标准", "宽松"),
                lineSpacings.indexOf(ReadBookConfig.lineSpacingExtra)) {
                ReadBookConfig.lineSpacingExtra = lineSpacings[it]
                changed(true)
            }
            option(body, "文字细节", "字重、字距、行距") { showTypographySheet() }
        }
        1 -> {
            rangeOption(body, "首行缩进", ReadBookConfig.paragraphIndentSize, 0..8, format = { "$it 格" }) {
                ReadBookConfig.paragraphIndentSize = it
                changed()
            }
            marginOption(body)
            rangeOption(body, "段间距", ReadBookConfig.paragraphSpacing, 0..40) {
                ReadBookConfig.paragraphSpacing = it
                changed()
            }
            segmentedOption(body, "对齐", listOf("左对齐", "两端对齐"),
                if (ReadBookConfig.textFullJustify) 1 else 0) {
                ReadBookConfig.textFullJustify = it == 1
                changed(true)
            }
            option(body, "页面细节", "标题、页眉页脚") { showPageSheet() }
            option(body, "翻页设置") { showTurningSheet() }
        }
        2 -> {
            paperOptions(body)
            rangeOption(body, "背景亮度", ReadBookConfig.bgBrightness, 0..100, format = { "$it%" }) {
                ReadBookConfig.bgBrightness = it
                changed(flags = arrayListOf(1, 3))
            }
            rangeOption(body, "饱和度", ReadBookConfig.bgSaturation, 0..100, format = { "$it%" }) {
                ReadBookConfig.bgSaturation = it
                changed(flags = arrayListOf(1, 3))
            }
            option(body, "主题与配色") { showColorsSheet() }
        }
    }
}

private val kaiFont = Regex("楷|kai", RegexOption.IGNORE_CASE)

private fun ReadMenuWorkbench.selectKaiFont() {
    val current = ReadBookConfig.textFont
    scope.launch {
        val fonts = withContext(Dispatchers.IO) {
            ReaderFontLibrary.list(context, current).filter { kaiFont.containsMatchIn(it.name) }
        }
        if (page != Page.LAYOUT) return@launch
        when (fonts.size) {
            0 -> confirm("导入楷体", "请选择 TTF 或 OTF 格式的楷体文件。") { advanced(Advanced.FONT_IMPORT) }
            1 -> selectReaderFont(fonts.first().path)
            else -> choose("楷体", fonts.map { it.name }) { selectReaderFont(fonts[it].path) }
        }
    }
}

internal fun ReadMenuWorkbench.paperOptions(body: LinearLayout) {
    val presets = listOf(
        Triple("素白", "#FCFCFC", "#303934"), Triple("暖纸", "#F8F4E9", "#2A302C"),
        Triple("青庭", "#E3EEE4", "#304839"), Triple("雾蓝", "#DCE5E8", "#243442"),
        Triple("静夜", "#1E2524", "#CACDC1")
    )
    val options = row()
    presets.forEachIndexed { i, (label, paper, ink) ->
        val selected = ReadBookConfig.durConfig.curBgType() == 0 &&
            ReadBookConfig.durConfig.curBgStr().equals(paper, true)
        val slot = column().apply {
            gravity = Gravity.CENTER
            contentDescription = label
            isSelected = selected
            isFocusable = true
            setOnClickListener { applyReaderColors(paper, ink) }
        }
        val swatch = FrameLayout(context).apply {
            background = rounded(Color.parseColor(paper), 20, palette.line)
            if (selected) addView(icon(R.drawable.ic_lucide_check, label, Color.parseColor(ink), 18),
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        }
        slot.addView(swatch, LayoutParams(dp(40), dp(40)))
        slot.addView(text(label, 12), LayoutParams(-2, -2).apply { topMargin = dp(5) })
        options.addView(slot, LayoutParams(dp(44), dp(81)))
        if (i != presets.lastIndex) options.addView(View(context), LayoutParams(0, 1, 1f))
    }
    body.addView(options)
}

private fun ReadMenuWorkbench.applyReaderColors(paper: String, ink: String) {
    ReadBookConfig.durConfig.setCurBg(0, paper)
    ReadBookConfig.durConfig.setCurTextColor(Color.parseColor(ink))
    ReadBookConfig.bgAlpha = 100
    ReadBookConfig.bgBrightness = 50
    ReadBookConfig.bgSaturation = 50
    changed(true)
}

internal fun ReadMenuWorkbench.buildTypography(body: LinearLayout) {
    slider(body, context.getString(R.string.read_style_font_weight), BuiltInReadFonts.targetWeight(ReadBookConfig.textWeight), 300, 900) {
        ReadBookConfig.textWeight = if (it <= 400) (it - 300) / 2 else 50 + (it - 400) / 10
        ReadBookConfig.textBold = 0
        changed()
    }
    slider(body, "字间距", (ReadBookConfig.letterSpacing * 10).roundToInt(), 0, 100,
        { String.format(Locale.ROOT, "%.1f", it / 10f) }) {
        ReadBookConfig.letterSpacing = it / 10f
        changed()
    }
    slider(body, "行间距", ReadBookConfig.lineSpacingExtra, 0, 100) {
        ReadBookConfig.lineSpacingExtra = it
        changed()
    }
}

private fun ReadMenuWorkbench.currentFontName() = if (ReadBookConfig.textFont.isBlank()) when (ReadBookConfig.systemTypeface) {
    1 -> "系统衬线"; 2 -> "系统等宽"; else -> "系统默认"
} else ReaderFontLibrary.name(context, ReadBookConfig.textFont)

internal fun ReadMenuWorkbench.buildLayoutDetails(body: LinearLayout) {
    actionRow(body, "正文边距", "上下左右") { advanced(Advanced.BODY) }
    actionRow(body, "正文标题", "字号与间距") { advanced(Advanced.TITLE) }
    actionRow(body, "页眉", "内容与边距") { advanced(Advanced.HEADER) }
    actionRow(body, "页脚", "内容与边距") { advanced(Advanced.FOOTER) }

}

private fun ReadMenuWorkbench.selectReaderFont(path: String) {
    if (path.isNotBlank()) {
        runCatching { ReaderFontLibrary.typeface(context, path) }.onFailure {
            context.toastOnUi("字体不可用，请重新导入"); return
        }
    }
    ReadBookConfig.textFont = path
    ReadBookConfig.systemTypeface = 0
    changed(true)
}

internal fun ReadMenuWorkbench.buildFonts(body: LinearLayout) {
    actionRow(body, "系统字体选项", currentFontName()) {
        choose("系统字体", listOf("系统默认", "系统衬线", "系统等宽")) {
            ReadBookConfig.textFont = ""; ReadBookConfig.systemTypeface = it; changed(true)
        }
    }
    fun addFont(name: String, detail: String, path: String) {
        val selected = ReadBookConfig.textFont == path && (path.isNotBlank() || ReadBookConfig.systemTypeface == 0)
        val line = row().apply {
            setPadding(dp(11), dp(6), dp(6), dp(6))
            isSelected = selected
            background = rounded(if (selected) palette.selected else palette.well, Ui.RADIUS_CONTROL, if (selected) accent else Color.TRANSPARENT)
        }
        val descriptionColor = if (selected) palette.selectedText else palette.secondary
        val sample = column().apply { setOnClickListener { selectReaderFont(path) } }
        val title = text(name, Ui.TEXT_BODY, if (selected) palette.selectedText else palette.text).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        sample.addView(title, LayoutParams(-1, dp(24)))
        sample.addView(text(detail, Ui.TEXT_CAPTION, descriptionColor), LayoutParams(-1, dp(20)))
        line.addView(sample, LayoutParams(0, -2, 1f))
        if (managingFonts && path.isNotBlank()) {
            line.addView(text("移出", Ui.TEXT_CAPTION, descriptionColor).apply { gravity = Gravity.CENTER; setOnClickListener {
                confirm("移出字体列表？", if (selected) "当前阅读将恢复系统默认字体；其他书籍及已存主题仍可使用这个字体。" else "其他书籍及已存主题仍可使用这个字体，可以通过恢复列表再次显示。") {
                    ReaderFontLibrary.hide(context, path)
                    if (selected) selectReaderFont("") else refresh()
                }
            } }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        } else line.addView(icon(R.drawable.ic_lucide_check, "选择$name", palette.selectedText) { selectReaderFont(path) }.apply {
            imageAlpha = if (selected) 255 else 0
        }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        body.addView(line, LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        if (path.isNotBlank()) scope.launch {
            val face = withContext(Dispatchers.IO) { runCatching { ReaderFontLibrary.typeface(context, path) }.getOrNull() }
            if (content === body) title.typeface = face ?: Typeface.DEFAULT
        }
    }
    addFont("系统默认", "跟随系统字体", "")
    scope.launch {
        val fonts = withContext(Dispatchers.IO) { ReaderFontLibrary.list(context, ReadBookConfig.textFont) }
        if (page != Page.FONTS || content !== body) return@launch
        fonts.forEach { addFont(it.name, "春夜微凉，星光落在书页间", it.path) }
        if (fonts.isEmpty()) body.addView(text("还没有导入字体，点击右上角「导入」添加。", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
        val actions = row()
        actions.addView(text("使用系统默认", Ui.TEXT_CAPTION, palette.accentText).apply { setOnClickListener { selectReaderFont("") } }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
        actions.addView(text(if (managingFonts) "完成管理" else "管理字体", Ui.TEXT_CAPTION, palette.secondary).apply { setOnClickListener { managingFonts = !managingFonts; refresh() } }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)))
        body.addView(actions)
        if (managingFonts) {
            actionRow(body, "恢复移出的字体") { ReaderFontLibrary.restoreHidden(context); refresh() }
            actionRow(body, "从文件夹选择字体") { advanced(Advanced.FONT) }
        }
    }
}

internal fun ReadMenuWorkbench.openTurning(bookOnly: Boolean) {
    editBookTurn = bookOnly
    turnParent = if (page == Page.SETTINGS || page == Page.TOOLS) page else Page.LAYOUT
    show(Page.TURN)
}

internal fun ReadMenuWorkbench.buildTurning(body: LinearLayout) {
    val book = ReadBook.book
    val override = book?.readConfig?.pageAnim
    val effectiveOverride = override != null && override >= 0
    val appearance = if (ReadBookConfig.hasBookAppearance) "本书外观" else "默认外观"
    choiceRow(body, "动画范围", listOf(appearance, "本书单独指定"), if (editBookTurn) 1 else 0) {
        editBookTurn = it == 1
        refresh()
    }
    val selectedMode = if (editBookTurn) book?.getPageAnim() ?: ReadBookConfig.pageAnim else ReadBookConfig.pageAnim

    val modes = listOf("覆盖" to PageAnim.coverPageAnim, "联动" to PageAnim.linkedCoverPageAnim, "平移" to PageAnim.slidePageAnim, "仿真" to PageAnim.simulationPageAnim, "滚动" to PageAnim.scrollPageAnim, "无动画" to PageAnim.noAnim)
    modes.chunked(3).forEach { values ->
        val line = row()
        values.forEach { (name, mode) ->
            val selected = selectedMode == mode
            val card = column().apply {
                gravity = Gravity.CENTER
                isSelected = selected
                background = rounded(if (selected) palette.selected else palette.well, Ui.RADIUS_CONTROL, if (selected) accent else palette.line)
                setOnClickListener {
                    if (editBookTurn) {
                        book?.setPageAnim(mode)
                    } else {
                        ReadBookConfig.pageAnim = mode
                        book?.setPageAnim(null)
                    }
                    ReadBook.saveRead()
                    changed(true)
                }
            }
            card.addView(View(context).apply {
                background = PageAnimPreviewDrawable(palette.surface, palette.secondary,
                    palette.text, accent, mode, selected, dp(1).toFloat(), dp(1).toFloat())
            }, LayoutParams(dp(Ui.CONTROL_LARGE), dp(30)).apply { topMargin = dp(4) })
            card.addView(previewLabel(name, selected), LayoutParams(-1, dp(25)))
            line.addView(card, LayoutParams(0, dp(58), 1f).apply { marginEnd = dp(8) })
        }
        body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }
    if (editBookTurn) {
        if (effectiveOverride || override == null && book?.isImage == true) {
            actionRow(body, "恢复跟随外观", appearance) {
                book?.setPageAnim(-1)
                ReadBook.saveRead()
                changed(true)
            }
        } else note(body, "当前跟随$appearance，选择动画后仅对本书生效。")
    } else if (effectiveOverride) {
        note(body, "本书已单独指定动画。选择新动画会同时取消本书的单独指定。")
    }
    slider(body, "动画速度 · $appearance", ReadBookConfig.animationSpeed, 0, 2000, { "${it}ms" }) { ReadBookConfig.animationSpeed = it; changed(flags = arrayListOf(4)) }
    val options = row()
    options.addView(disclosureText(if (autoRunning) "自动翻页 · 运行中" else context.getString(R.string.auto_next_page), color = palette.text).apply { setOnClickListener { show(Page.AUTO) } }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
    options.addView(disclosureText("按键与手势 · App 设置", Ui.TEXT_CAPTION).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setOnClickListener { callbacks.openReadingPreferences(PreferKey.volumeKeyPage) }
    }, LayoutParams(-2, dp(Ui.CONTROL_NORMAL)).apply { marginStart = dp(Ui.GAP) })
    body.addView(options)
}
