package io.wanjuan.app.ui.book.read

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.wanjuan.app.R
import io.wanjuan.app.constant.PageAnim
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.BuiltInReadFonts
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.model.ReadBook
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
            if (!AppConfig.isNightTheme) setStroke(dp(1), Color.WHITE)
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

internal fun ReadMenuWorkbench.showTypographySheet() = quickSheet("文字细节", { show(Page.TYPOGRAPHY) }) { body, _ ->
    val weight = BuiltInReadFonts.targetWeight(ReadBookConfig.textWeight)
    rangeOption(body, "字重", weight / 100, 3..9, false, { (it * 100).toString() }) {
        ReadBookConfig.textWeight = if (it <= 4) (it - 3) * 50 else 50 + (it - 4) * 10
        ReadBookConfig.textBold = 0
        changed()
    }
    val size = ReadBookConfig.textSize.coerceAtLeast(1)
    rangeOption(body, "字距", (ReadBookConfig.letterSpacing * size * 10).roundToInt(), 0..60,
        false, { String.format(Locale.ROOT, "%.1f", it / 10f) }) {
        ReadBookConfig.letterSpacing = it / (10f * size)
        changed()
    }
    rangeOption(body, "行高", ReadBookConfig.lineSpacingExtra, 13..25, false,
        { String.format(Locale.ROOT, "%.1f×", it / 10f) }) {
        ReadBookConfig.lineSpacingExtra = it
        changed()
    }
}

internal fun ReadMenuWorkbench.showPageSheet() = quickSheet("页面细节", { show(Page.LAYOUT_DETAILS) }) { body, _ ->
    rangeOption(body, "上下边距", ReadBookConfig.paddingTop, 0..48, false) {
        ReadBookConfig.paddingTop = it
        ReadBookConfig.paddingBottom = it
        changed()
    }
    marginOption(body, false)
    rangeOption(body, "标题字号", ReadBookConfig.textSize + ReadBookConfig.titleSize, 18..38, false) {
        ReadBookConfig.titleSize = it - ReadBookConfig.textSize
        changed()
    }
    rangeOption(body, "标题间距", ReadBookConfig.titleBottomSpacing, 0..45, false) {
        ReadBookConfig.titleBottomSpacing = it
        changed()
    }
    toggleOption(body, "阅读页眉", ReadTipConfig.headerMode != 2, false) {
        ReadTipConfig.headerMode = if (it) 1 else 2
        changed()
    }
    toggleOption(body, "阅读页脚", ReadTipConfig.footerMode != 1, false) {
        ReadTipConfig.footerMode = if (it) 0 else 1
        changed()
    }
}

internal fun ReadMenuWorkbench.marginOption(body: LinearLayout, divider: Boolean = true) =
    rangeOption(body, "左右边距", ReadBookConfig.paddingLeft, 8..52, divider) {
        ReadBookConfig.paddingLeft = it
        ReadBookConfig.paddingRight = it
        changed()
    }

internal fun ReadMenuWorkbench.showTurningSheet() =
    quickSheet("翻页设置", { openTurning(bookOnly = false) }) { body, dialog ->
        val modes = listOf(PageAnim.noAnim, PageAnim.slidePageAnim, PageAnim.fadePageAnim, PageAnim.coverPageAnim)
        val mode = ReadBook.pageAnim()
        segmentedOption(body, "动画", listOf("无", "平移", "淡入", "滑盖"), modes.indexOf(mode), false) {
            val book = ReadBook.book
            if ((book?.readConfig?.pageAnim ?: -1) >= 0) book?.setPageAnim(modes[it])
            else ReadBookConfig.pageAnim = modes[it]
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
                    else if (AppConfig.isNightTheme) "#1E2524" else "#F8F4E9")
                1 -> config.setCurBg(1, "山水墨影.jpg")
            }
            changed()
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
        body.addView(text("保存当前主题", 15, palette.accentText, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            background = rounded(context.getColor(R.color.reader_soft_action), 22)
            setOnClickListener { dialog.dismiss(); show(Page.SAVE) }
        }, LayoutParams(-2, dp(44)).apply { topMargin = dp(6) })
        ReadMenuThemeSuiteStore.load(context).forEach { theme ->
            option(body, theme.name) {
                theme.applyToReader()
                changed()
                dialog.dismiss()
            }
        }
    }
