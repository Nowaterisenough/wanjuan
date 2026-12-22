package io.wanjuan.app.ui.book.read

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.wanjuan.app.R
import io.wanjuan.app.help.book.isImage
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.ui.book.read.page.drawReaderUnderlines
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import java.util.Locale
import kotlin.math.roundToInt

/** Keep the parent panel and its scroll position while editing a single group. */
private fun ReadMenuWorkbench.quickSheet(
    title: String, more: (() -> Unit)? = null,
    build: (LinearLayout, BottomSheetDialog) -> Unit
) {
    detailDialog?.dismiss()
    val dialog = BottomSheetDialog(context)
    val panel = column().apply {
        val radius = dp(29).toFloat()
        background = rounded(palette.surface, 0).apply {
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            if (!ReadBookConfig.readerNight) setStroke(dp(1), Color.WHITE)
        }
        setPadding(dp(22), dp(16), dp(22), dp(24))
    }
    val header = row()
    header.addView(text(title, 19, bold = true), LayoutParams(0, -2, 1f))
    if (more != null) header.addView(icon(R.drawable.ic_lucide_more_horizontal, "更多$title", palette.text) {
        dialog.dismiss()
        more()
    }, LayoutParams(dp(44), dp(44)))
    header.addView(icon(R.drawable.ic_lucide_x, "关闭", palette.text) { dialog.dismiss() }.apply {
        background = rounded(palette.well, 22)
    }, LayoutParams(dp(44), dp(44)))
    panel.addView(header, LayoutParams(-1, dp(44)).apply { bottomMargin = dp(16) })
    val body = column()
    build(body, dialog)
    panel.addView(ScrollView(context).apply { addView(body) }, LayoutParams(-1, -2, 1f))
    dialog.setContentView(panel)
    dialog.window?.setDimAmount(.08f)
    dialog.behavior.apply {
        maxHeight = (resources.displayMetrics.heightPixels * .85f).toInt()
        skipCollapsed = true
        state = BottomSheetBehavior.STATE_EXPANDED
    }
    dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.background = ColorDrawable(Color.TRANSPARENT)
    dialog.setOnDismissListener {
        if (detailDialog === dialog) {
            detailDialog = null
            if (isAttachedToWindow) refresh()
        }
    }
    detailDialog = dialog
    dialog.show()
}

internal fun ReadMenuWorkbench.showScopeSheet() = quickSheet("外观范围", { show(Page.SCOPE) }) { body, dialog ->
    body.addView(choiceBar(listOf("默认外观", "仅本书"), if (ReadBookConfig.hasBookAppearance) 1 else 0) {
        ReadBookConfig.switchAppearanceScope(it == 1)
        changed()
        dialog.dismiss()
    })
}

internal fun ReadMenuWorkbench.typographySample(body: LinearLayout): () -> Unit {
    val full = "山光悦鸟性，潭影空人心。\n万籁此都寂，但余钟磬音。"
    val short = "山光悦鸟性\n潭影空人心"
    val sample = object : TextView(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val saved = canvas.save()
            canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
            layout?.drawReaderUnderlines(canvas)
            canvas.restoreToCount(saved)
        }
    }.apply {
        text = full
        textSize = ReadBookConfig.textSize.coerceIn(14, 21).toFloat()
        includeFontPadding = false
        setTextColor(palette.text)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = rounded(palette.well, 16)
    }
    body.addView(sample, LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    fun updateSample() {
        val weight = BuiltInReadFonts.targetWeight(ReadBookConfig.textWeight)
        sample.typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(ChapterProvider.typeface, weight, false)
        else Typeface.create(ChapterProvider.typeface, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        sample.letterSpacing = ReadBookConfig.letterSpacing
        val available = if (sample.width == 0) (resources.displayMetrics.widthPixels - dp(76))
            else sample.width - sample.paddingLeft - sample.paddingRight
        val poem = if (sample.paint.measureText(full.substringBefore('\n')) <= available) full else short
        if (sample.text != poem) sample.text = poem
        sample.invalidate()
        val lineHeight = sample.textSize * ReadBookConfig.lineHeightPercent / 100f
        sample.setLineSpacing((lineHeight - sample.paint.fontSpacing).coerceAtLeast(0f), 1f)
    }
    updateSample()
    sample.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
        if (r - l != oldR - oldL) updateSample()
    }
    return ::updateSample
}

internal fun ReadMenuWorkbench.showTypographySheet() = quickSheet("文字细节", { show(Page.TYPOGRAPHY) }) { body, _ ->
    val updateSample = typographySample(body)
    typographyControls(body, detailed = false, updateSample = updateSample)
}

internal fun lineHeightLabel(percent: Int) =
    String.format(Locale.ROOT, "%.2f", percent / 100f).trimEnd('0').trimEnd('.') + "×"

internal fun ReadMenuWorkbench.typographyControls(
    body: LinearLayout, detailed: Boolean, updateSample: () -> Unit
) {
    val weight = BuiltInReadFonts.targetWeight(ReadBookConfig.textWeight)
    val increment = if (detailed || weight % 100 != 0) 1 else 100
    // The stored control devotes half its travel to the lighter weights (300–400).
    fun weightProgress(value: Int): Int {
        val target = value * increment
        return if (target <= 400) (target - 300 + 1) / 2 else 50 + (target - 400 + 5) / 10
    }
    rangeOption(body, "字重", weight / increment, (300 / increment)..(900 / increment),
        false, { BuiltInReadFonts.targetWeight(weightProgress(it)).toString() },
        numeric = detailed, diagram = Diagram.Weight) {
        ReadBookConfig.textWeight = weightProgress(it)
        ReadBookConfig.textBold = 0
        updateSample()
        changed(flags = arrayListOf(2, 5, 6, 9, 11))
    }
    val size = ReadBookConfig.textSize.coerceAtLeast(1)
    val spacing = (ReadBookConfig.letterSpacing * size * 10).roundToInt()
    val height = ReadBookConfig.lineHeightPercent
    rangeOption(body, "字距", spacing, 0..maxOf(spacing, if (detailed) 100 else 60),
        false, { String.format(Locale.ROOT, "%.1f", it / 10f) }, numeric = false, diagram = Diagram.Tracking) {
        ReadBookConfig.letterSpacing = it / (10f * size)
        updateSample()
        changed(flags = arrayListOf(2, 5, 6, 9, 11))
    }
    val step = if (detailed || height % 5 != 0) 1 else 5
    val limits = if (detailed) 100..300 else 130..250
    rangeOption(body, "行高", height / step, minOf(height, limits.first) / step..maxOf(height, limits.last) / step,
        false, { lineHeightLabel(it * step) }, numeric = false, diagram = Diagram.Leading) {
        ReadBookConfig.lineHeightPercent = it * step
        updateSample()
        changed(flags = arrayListOf(2, 5, 6, 9, 11))
    }
    if (ReadBook.book?.isImage != true) {
        segmentedOption(body, "下划线", underlineLabels, ReadBookConfig.underlineMode, divider = false,
            diagrams = underlineLabels.map { Diagram.Underline }) {
            ReadBookConfig.underlineMode = it
            updateSample()
            changed(flags = arrayListOf(6, 9, 11))
        }
    }
}

internal fun ReadMenuWorkbench.showPageSheet() = quickSheet("页面细节", { show(Page.LAYOUT_DETAILS) }) { body, dialog ->
    val preview = layoutShortcuts(body) { dialog.dismiss() }
    rangeOption(body, "上下边距", ReadBookConfig.paddingTop, 0..maxOf(48, ReadBookConfig.paddingTop),
        false, pairedValue = ReadBookConfig.paddingBottom, diagram = Diagram.VerticalInsets) {
        ReadBookConfig.paddingTop = it
        ReadBookConfig.paddingBottom = it
        preview()
        changed()
    }
    marginOption(body, false, preview)
    val titleSize = ReadBookConfig.textSize + ReadBookConfig.titleSize
    rangeOption(body, "标题字号", titleSize, minOf(18, titleSize)..maxOf(38, titleSize), false,
        diagram = Diagram.TitleSize) {
        ReadBookConfig.titleSize = it - ReadBookConfig.textSize
        preview()
        changed()
    }
    rangeOption(body, "标题间距", ReadBookConfig.titleBottomSpacing, 0..maxOf(45, ReadBookConfig.titleBottomSpacing),
        false, diagram = Diagram.TitleGap) {
        ReadBookConfig.titleBottomSpacing = it
        preview()
        changed()
    }
    for (header in listOf(true, false)) {
        val modes = tipDisplayModes(header)
        val display = if (header) ReadTipConfig::headerMode else ReadTipConfig::footerMode
        val label = if (header) R.string.read_menu_header else R.string.read_menu_footer
        segmentedOption(body, context.getString(label), tipDisplayLabels(context), modes.indexOf(display.get()),
            divider = false, diagrams = List(3) { if (header) Diagram.Header else Diagram.Footer }) {
            display.set(modes[it])
            preview()
            changed(flags = arrayListOf(2, 5))
        }
    }
    option(body, context.getString(R.string.settings_reader_display), "双页、中文换行") {
        dialog.dismiss()
        show(Page.ADVANCED_SETTINGS)
    }
}

internal fun ReadMenuWorkbench.marginOption(body: LinearLayout, divider: Boolean = true, update: () -> Unit) =
    rangeOption(body, "左右边距", ReadBookConfig.paddingLeft, 0..maxOf(52, ReadBookConfig.paddingLeft),
        divider, pairedValue = ReadBookConfig.paddingRight, diagram = Diagram.HorizontalInsets) {
        ReadBookConfig.paddingLeft = it
        ReadBookConfig.paddingRight = it
        update()
        changed()
    }

internal fun ReadMenuWorkbench.showTurningSheet() =
    quickSheet("翻页设置", { openTurning(bookOnly = false) }) { body, dialog ->
        turningOptions(body, ReadBook.pageAnim()) { mode ->
            val book = ReadBook.book
            if ((book?.readConfig?.pageAnim ?: -1) >= 0) book?.setPageAnim(mode)
            else ReadBookConfig.pageAnim = mode
            ReadBook.saveRead()
            changed()
        }
        rangeOption(body, "翻页间隔", ReadBookConfig.autoReadSpeed, 2..60, false, { "$it 秒" }) {
            ReadBookConfig.autoReadSpeed = it
            callbacks.updateAutoPageConfig(false)
        }
        mainAction(body, if (autoRunning) "停止自动翻页" else "开始自动翻页") {
            if (!autoRunning) ReadBookConfig.autoReadMode = ReadBookConfig.AUTO_READ_MODE_TIMED
            dialog.dismiss()
            dismissMenu { callbacks.autoPage() }
        }
    }

internal fun ReadMenuWorkbench.showColorsSheet() =
    quickSheet("主题与配色", { show(Page.THEME) }) { body, dialog ->
        val config = ReadBookConfig.durConfig
        val paper = if (config.curBgType() == 0) runCatching { Color.parseColor(config.curBgStr()) }.getOrNull() else null
        val backgroundMode = when {
            paper != null -> 0
            config.curBgStr() == "山水墨影.jpg" -> 1
            else -> -1
        }
        segmentedOption(body, "背景", listOf("纯色", "山水"), backgroundMode, false) {
            when (it) {
                0 -> config.setCurBg(0, if (paper != null) String.format(Locale.ROOT, "#%06X", paper and 0xffffff)
                    else if (ReadBookConfig.readerNight) "#1E2524" else "#F8F4E9")
                1 -> config.setCurBg(1, "山水墨影.jpg")
            }
            changed()
        }
        option(body, "纸张与图片", currentPaperLabel) {
            dialog.dismiss()
            openBackground()
        }
        fun swatch(label: String, color: Int, target: Advanced) {
            val line = control(body, divider = false)
            line.addView(text(label, 15), LayoutParams(0, -2, 1f))
            line.addView(View(context).apply { background = rounded(color, 1, palette.secondary) },
                LayoutParams(dp(46), dp(21)))
            line.isFocusable = true
            line.setOnClickListener {
                dialog.dismiss()
                advanced(target)
            }
        }
        swatch("纸张颜色", paper ?: palette.surface, Advanced.PAPER_COLOR)
        swatch("文字颜色", config.curTextColor(), Advanced.TEXT_COLOR)
        val actions = row()
        actions.addView(text("保存当前主题", 15, palette.accentText, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            background = rounded(context.getColor(R.color.reader_soft_action), 22)
            setOnClickListener { dialog.dismiss(); show(Page.SAVE) }
        }, LayoutParams(-2, dp(44)))
        actions.addView(text("主题库", 15, palette.accentText).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setOnClickListener { dialog.dismiss(); show(Page.THEME_LIBRARY) }
        }, LayoutParams(0, dp(44), 1f))
        body.addView(actions, LayoutParams(-1, -2).apply { topMargin = dp(6) })
        ReadMenuThemeSuiteStore.load(context).forEach { theme ->
            option(body, theme.name) {
                theme.applyToReader()
                changed()
                dialog.dismiss()
            }
        }
    }
