package io.wanjuan.app.ui.book.read

import android.graphics.Color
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
import java.util.Locale
import kotlin.math.roundToInt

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
            value.gravity = Gravity.CENTER
            value.setOnClickListener {
                numberDialog("字号", ReadBookConfig.textSize, 5, 70) {
                    ReadBookConfig.textSize = it
                    changed(true, arrayListOf(2, 5, 6, 9, 11))
                }
            }
            sizeRow.addView(value, LayoutParams(dp(34), dp(46)))
            sizeRow.addView(sizeStep("增大字号", 1), LayoutParams(dp(44), dp(44)))
            fontOptions(body)
            val lineSpacings = listOf(16, 18, 22)
            segmentedOption(body, "行距", listOf("紧凑", "标准", "宽松"),
                lineSpacings.indexOf(ReadBookConfig.lineSpacingExtra)) {
                ReadBookConfig.lineSpacingExtra = lineSpacings[it]
                changed(true)
            }
            option(body, "文字细节", "字重、字距、行距") { showTypographySheet() }
        }
        1 -> {
            val preview = layoutShortcuts(body)
            rangeOption(body, "首行缩进", ReadBookConfig.paragraphIndentSize, 0..8, format = { "$it 格" }) {
                ReadBookConfig.paragraphIndentSize = it
                preview()
                changed()
            }
            marginOption(body, update = preview)
            rangeOption(body, "段间距", ReadBookConfig.paragraphSpacing, 0..40) {
                ReadBookConfig.paragraphSpacing = it
                preview()
                changed()
            }
            segmentedOption(body, "对齐", listOf("左对齐", "两端对齐"),
                if (ReadBookConfig.textFullJustify) 1 else 0) {
                ReadBookConfig.textFullJustify = it == 1
                changed(true)
            }
            option(body, "页面细节", "边距、标题与页眉页脚") { showPageSheet() }
            option(body, "翻页设置") { showTurningSheet() }
        }
        2 -> {
            paperOptions(body)
            backgroundStrip(body)
            rangeOption(body, "背景亮度", ReadBookConfig.bgBrightness, 0..100, format = { "$it%" }) {
                ReadBookConfig.bgBrightness = it
                changed(flags = arrayListOf(1, 3))
            }
            rangeOption(body, "饱和度", ReadBookConfig.bgSaturation, 0..100, format = { "$it%" }) {
                ReadBookConfig.bgSaturation = it
                changed(flags = arrayListOf(1, 3))
            }
            rangeOption(body, "不透明度", ReadBookConfig.bgAlpha, 0..100, format = { "$it%" }) {
                ReadBookConfig.bgAlpha = it
                changed(flags = arrayListOf(3))
            }
            option(body, "主题与配色", "颜色、主题库") { showColorsSheet() }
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

internal fun ReadMenuWorkbench.buildLayoutDetails(body: LinearLayout) {
    layoutShortcuts(body, large = true)
    option(body, "统一边距", "上下、左右") { showPageSheet() }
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

    turningOptions(body, selectedMode) { mode ->
        if (editBookTurn) {
            book?.setPageAnim(mode)
        } else {
            ReadBookConfig.pageAnim = mode
            book?.setPageAnim(null)
        }
        ReadBook.saveRead()
        changed(true)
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

internal fun ReadMenuWorkbench.turningOptions(body: LinearLayout, current: Int, change: (Int) -> Unit) {
    val choices = listOf(
        "无动画" to PageAnim.noAnim, "平移" to PageAnim.slidePageAnim,
        "淡入" to PageAnim.fadePageAnim, "滑盖" to PageAnim.coverPageAnim,
        "联动" to PageAnim.linkedCoverPageAnim, "仿真" to PageAnim.simulationPageAnim,
        "滚动" to PageAnim.scrollPageAnim
    )
    val panels = column()
    body.addView(panels)
    fun render(selected: Int) {
        panels.removeAllViews()
        choices.chunked(4).forEach { group ->
            val line = row()
            group.forEachIndexed { index, (name, mode) ->
                val active = mode == selected
                val card = column().apply {
                    gravity = Gravity.CENTER
                    isSelected = active
                    isFocusable = true
                    background = rounded(if (active) context.getColor(R.color.reader_soft_action) else palette.well, 13)
                    setOnClickListener {
                        if (!active) {
                            render(mode)
                            change(mode)
                        }
                    }
                }
                card.addView(View(context).apply {
                    background = PageAnimPreviewDrawable(palette.surface, palette.secondary,
                        palette.text, accent, mode, active, dp(1).toFloat(), 1f)
                }, LayoutParams(dp(48), dp(31)).apply { topMargin = dp(5) })
                card.addView(text(name, 12, if (active) palette.accentText else palette.text, active).apply {
                    gravity = Gravity.CENTER
                }, LayoutParams(-1, dp(24)))
                line.addView(card, LayoutParams(0, dp(65), 1f).apply {
                    if (index > 0) marginStart = dp(7)
                })
            }
            panels.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(7) })
        }
    }
    render(current)
}
