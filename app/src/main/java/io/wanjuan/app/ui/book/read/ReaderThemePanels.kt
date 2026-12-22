package io.wanjuan.app.ui.book.read

import android.content.Intent
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.appcompat.app.AlertDialog
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import androidx.core.content.FileProvider
import io.wanjuan.app.constant.AppConst
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.wanjuan.app.utils.toastOnUi

internal fun ReadMenuWorkbench.previewLabel(name: String, selected: Boolean) =
    text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION,
        if (selected) palette.selectedText else palette.text).apply {
        gravity = Gravity.CENTER
        maxLines = 1
    }

internal fun ReadMenuWorkbench.buildBackgroundDetails(body: LinearLayout) {
    actionRow(body, "自选图片") { advanced(Advanced.IMAGE_IMPORT) }
    actionRow(body, "纸张颜色") { advanced(Advanced.PAPER_COLOR) }
    actionRow(body, "文字颜色") { advanced(Advanced.TEXT_COLOR) }
    actionRow(body, "高级样式", "墨色、下划线、导入与导出") { advanced(Advanced.BACKGROUND) }
    slider(body, "不透明度", ReadBookConfig.bgAlpha, 0, 100, { "$it%" }) { ReadBookConfig.bgAlpha = it; changed(flags = arrayListOf(3)) }
}

internal fun ReadMenuWorkbench.commentColorRow(body: LinearLayout) {
    val summary = ThemeConfig.getCommentIndicatorColor(context)
        ?: context.getString(R.string.theme_color_follow_source)
    actionRow(body, context.getString(R.string.theme_comment_indicator), summary) {
        commentColorParent = page
        commentColorNight = ReadBookConfig.readerNight
        show(Page.COMMENT_COLORS)
    }
}

internal fun ReadMenuWorkbench.buildThemes(body: LinearLayout) {
    val presets = if (ReadBookConfig.readerNight) listOf(Triple("静夜", "#1E2528", "#BEC5C4"), Triple("石墨", "#292E32", "#CDD3D5"), Triple("暖夜", "#322B25", "#CFC1AB"))
        else listOf(Triple("暖纸", "#F1EBDD", "#464B44"), Triple("青庭", "#E7EDE5", "#47584A"), Triple("素白", "#F8FAF8", "#303934"))
    val cards = row()
    presets.forEach { (name, bg, ink) ->
        val selected = ReadBookConfig.durConfig.curBgType() == 0 && ReadBookConfig.durConfig.curBgStr().equals(bg, true)
        val card = column().apply {
            isSelected = selected
            background = rounded(if (selected) palette.selected else palette.well, Ui.RADIUS_CONTROL, if (selected) accent else palette.line)
            clipToOutline = true
            setOnClickListener {
                ReadBookConfig.durConfig.setCurBg(0, bg); ReadBookConfig.durConfig.setCurTextColor(Color.parseColor(ink))
                ReadBookConfig.bgAlpha = 100; ReadBookConfig.bgBrightness = 50; ReadBookConfig.bgSaturation = 50
                changed(true)
            }
        }
        card.addView(text("春夜\n夜色微凉\n星光落在书页", Ui.TEXT_CAPTION, Color.parseColor(ink)).apply {
            setBackgroundColor(Color.parseColor(bg)); setPadding(dp(9), dp(8), dp(9), dp(8)); setLineSpacing(dp(5).toFloat(), 1f)
        }, LayoutParams(-1, dp(64)))
        card.addView(previewLabel(name, selected), LayoutParams(-1, dp(24)))
        cards.addView(card, LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
    }
    body.addView(cards)
    actionRow(body, context.getString(R.string.read_menu_theme_mine), "${ReadMenuThemeSuiteStore.load(context).size} 个已保存") { show(Page.THEME_LIBRARY) }
    body.addView(text("颜色预设保留当前字体、字号和间距", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(24)))
}

internal fun ReadMenuWorkbench.buildThemeLibrary(body: LinearLayout) {
    actionRow(body, "保存当前主题", "＋ 新建") { show(Page.SAVE) }
    actionRow(body, "导入主题", "ZIP、JSON") { (callbacks as? ReadBookActivity)?.importTheme() }
    val saved = ReadMenuThemeSuiteStore.load(context)
    if (saved.isEmpty()) {
        note(body, "暂无已保存的主题")
        return
    }
    themeRows(body, saved, manage = true)
}

internal fun ReadMenuWorkbench.themeRows(
    body: LinearLayout, saved: List<ReadMenuThemeSuite>, manage: Boolean
) {
    val current = ReadMenuThemeSuite.captureCurrent("当前外观")
    val excerpt = ReaderExcerpt.current()
    saved.forEach { suite ->
        val active = suite.matches(current)
        val item = row()
        val preview = row().apply {
            isFocusable = true
            contentDescription = suite.name + if (active) "，已应用" else "，预览"
            setOnClickListener { compareTheme(suite) }
            addView(ReaderSampleView(context, scope, excerpt, ReaderSampleView.Mode.Theme, suite.previewOver(current)),
                LayoutParams(dp(90), dp(66)).apply { marginEnd = dp(13) })
            addView(column().apply {
                addView(text(suite.name, 15, if (active) palette.accentText else palette.text, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LayoutParams(-1, dp(26)))
                addView(text(if (active) "已应用" else suite.sections(), 12, palette.secondary),
                    LayoutParams(-1, dp(23)))
            }, LayoutParams(0, -2, 1f))
        }
        GlassStyle.pressFeedback(preview)
        item.addView(preview, LayoutParams(0, dp(82), 1f))
        if (manage) {
            item.addView(icon(R.drawable.ic_lucide_more_horizontal, "管理" + suite.name, palette.secondary, 19) {
                manageTheme(suite)
            }, LayoutParams(dp(44), dp(44)))
        } else {
            item.addView(icon(R.drawable.ic_lucide_chevron_right, "", palette.secondary, 16).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setOnClickListener { preview.performClick() }
            }, LayoutParams(dp(32), dp(44)))
        }
        body.addView(item)
    }
}

private fun ReadMenuThemeSuite.sections() = listOfNotNull(
    "排版".takeUnless { includeTypography == false },
    "纸张".takeUnless { includeBackground == false },
    "翻页".takeUnless { includeTurning == false }
).joinToString(" · ")

internal fun ReadMenuWorkbench.compareTheme(suite: ReadMenuThemeSuite) =
    quickSheet("主题对比") { body, dialog ->
        val current = ReadMenuThemeSuite.captureCurrent("当前外观")
        val excerpt = ReaderExcerpt.current()
        val proposed = suite.previewOver(current)
        val active = suite.matches(current)
        fun sample(name: String, value: ReadMenuThemeSuite): ReaderSampleView {
            val header = row()
            header.addView(text(name, 15, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LayoutParams(0, -1, 1f))
            val lineHeight = lineHeightLabel(value.lineHeightPercent ?: value.lineSpacingExtra * 10)
            header.addView(text("${value.textSize} 号 · $lineHeight", 12, palette.secondary))
            body.addView(header, LayoutParams(-1, dp(35)))
            return ReaderSampleView(context, scope, excerpt, ReaderSampleView.Mode.Theme, value).also {
                body.addView(it, LayoutParams(-1, dp(163)).apply { bottomMargin = dp(10) })
            }
        }
        sample(current.name, current)
        val target = sample(suite.name, proposed)
        if (suite.includeTurning != false) {
            val caption = readerPageAnimations.firstOrNull { it.second == suite.pageAnim }?.first ?: "默认"
            body.addView(text("翻页 · $caption", 13, palette.secondary), LayoutParams(-1, dp(29)))
        }
        val problem = text("字体不可用，请重新导入", 13, palette.secondary).apply { visibility = View.GONE }
        body.addView(problem)
        val apply = mainAction(body, if (active) "完成" else "应用主题") {
            if (!active) {
                suite.applyToReader()
                changed()
            }
            dialog.dismiss()
        }
        apply.isEnabled = suite.includeTypography == false || active
        target.onAvailability = { usable ->
            problem.visibility = if (usable) View.GONE else View.VISIBLE
            apply.isEnabled = usable || suite.includeTypography == false || active
            apply.alpha = if (apply.isEnabled) 1f else .45f
        }
    }

internal fun ReadMenuWorkbench.buildScope(body: LinearLayout) {
    note(body, "为本书单独保存字体、间距、背景和翻页方式；设为默认时，其他书籍已有的独立外观会保留。")
    val bookOnly = ReadBookConfig.hasBookAppearance
    button(body, if (bookOnly) "✓ 仅对本书生效" else "仅对本书生效", filled = bookOnly) {
        ReadBookConfig.switchAppearanceScope(true)
        changed(true)
    }
    button(body, if (bookOnly) "设为默认阅读外观" else "✓ 设为默认阅读外观", filled = !bookOnly) {
        ReadBookConfig.useDefaultAppearance(promoteCurrent = true)
        changed(true)
    }
    addDivider(body)
    actionRow(body, "本书恢复为默认外观") {
        confirm("恢复默认外观？", "只清除本书的独立外观，保留全局默认配置。") { ReadBookConfig.useDefaultAppearance(); changed(true) }
    }
    note(body, "当前配置\n${ReadBookConfig.textSize} 号字 · 行高 ${lineHeightLabel(ReadBookConfig.lineHeightPercent)} · 段间距 ${ReadBookConfig.paragraphSpacing}")
    actionRow(body, "撤销本次菜单中的外观调整") {
        undoConfig?.let {
            ReadBookConfig.restoreAppearance(it)
            changed(true)
        }
    }
    button(body, "完成", true) { show(scopeParent) }
}

internal fun ReadMenuWorkbench.buildSave(body: LinearLayout) {
    note(body, "${ReadBookConfig.textSize} 号字 · 行高 ${lineHeightLabel(ReadBookConfig.lineHeightPercent)} · 段间距 ${ReadBookConfig.paragraphSpacing}\n保存当前实际配置，之后可重命名、复制或导出。")
    section(body, context.getString(R.string.read_menu_theme_save_name))
    saveName = input("例如：午后阅读", context.getString(R.string.read_menu_theme_default_name, ReadMenuThemeSuiteStore.load(context).size + 1))
    body.addView(saveName, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
    switchRow(body, "包含字体与排版", saveTypography) { saveTypography = it }
    switchRow(body, "包含背景与文字颜色", saveBackground) { saveBackground = it }
    switchRow(body, "包含翻页偏好", saveTurning) { saveTurning = it }
    button(body, "保存主题", true) {
        val name = saveName?.text?.toString()?.trim().orEmpty()
        if (name.isBlank() || name.length > 40) { saveName?.error = "请输入 1 至 40 个字符"; return@button }
        if (!saveTypography && !saveBackground && !saveTurning) { context.toastOnUi("至少选择一类配置"); return@button }
        val suite = ReadMenuThemeSuite.captureCurrent(name).copy(includeTypography = saveTypography, includeBackground = saveBackground, includeTurning = saveTurning)
        ReadMenuThemeSuiteStore.save(context, suite)
        context.toastOnUi(context.getString(R.string.read_menu_theme_saved, name))
        show(Page.THEME)
    }
}

private fun ReadMenuWorkbench.manageTheme(suite: ReadMenuThemeSuite) {
    choose(suite.name, listOf("预览", "重命名", "复制", "导出分享", "删除")) { index ->
        when (index) {
            0 -> compareTheme(suite)
            1 -> {
                val name = input(context.getString(R.string.read_menu_theme_save_name), suite.name)
                val dialog = AlertDialog.Builder(context).setTitle(context.getString(R.string.read_menu_theme_rename)).setView(name).setPositiveButton("保存", null).setNegativeButton("取消", null).create()
                dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val value = name.text.toString().trim()
                    if (value.isEmpty() || value.length > 40) name.error = "请输入 1 至 40 个字符" else {
                        ReadMenuThemeSuiteStore.rename(context, suite, value); dialog.dismiss(); refresh()
                    }
                } }
                dialog.show()
                Ui.styleDialog(dialog)
            }
            2 -> { ReadMenuThemeSuiteStore.save(context, suite.copy(name = "${suite.name} 副本", createdAt = System.currentTimeMillis())); refresh() }
            3 -> scope.launch {
                val file = runCatching { withContext(Dispatchers.IO) { ReaderThemeArchive.export(context, suite) } }
                    .getOrElse { context.toastOnUi(it.localizedMessage ?: "导出失败"); return@launch }
                val uri = FileProvider.getUriForFile(context, AppConst.authority, file)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, suite.name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "导出阅读主题"))
            }
            4 -> confirm("删除主题？", suite.name) { ReadMenuThemeSuiteStore.delete(context, suite); refresh() }
        }
    }
}

internal object ReaderBackgrounds {
    val paper = listOf(
        "素白宣纸.jpg", "暖黄宣纸.png", "羊皮纸4.jpg", "新羊皮纸.jpg", "边彩画布.jpg",
        "山水墨影.jpg", "羊皮纸1.jpg", "羊皮纸2.jpg", "羊皮纸3.jpg"
    )
    val pictures = listOf(
        "午后沙滩.jpg", "宁静夜色.jpg", "护眼漫绿.jpg", "清新时光.jpg", "山水画.jpg",
        "明媚倾城.jpg", "深宫魅影.jpg"
    )
}
