package io.wanjuan.app.ui.book.read

import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.help.glide.ImageLoader
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.toastOnUi

internal fun ReadMenuWorkbench.buildBackground(body: LinearLayout) {
    commentColorRow(body)
    val categories = row()
    listOf("纯色", "纸张", "图片").forEachIndexed { index, title ->
        categories.addView(text(title, Ui.TEXT_BODY, if (backgroundCategory == index) palette.accentText else palette.secondary).apply {
            gravity = Gravity.CENTER; if (backgroundCategory == index) background = rounded(palette.selected, Ui.RADIUS_CONTROL)
            setOnClickListener { backgroundCategory = index; refresh() }
        }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f))
    }
    body.addView(categories)
    val colors = if (AppConfig.isNightTheme) listOf("墨蓝" to "#131C29", "石墨" to "#282D35", "暖灰" to "#332D27", "深绿" to "#20332B", "纯黑" to "#000000")
        else listOf("纸白" to "#F5F1E7", "暖纸" to "#EEE5D0", "青绿" to "#DCE5D4", "雾蓝" to "#DCE5E8", "纯白" to "#FFFFFF")
    val assets = if (backgroundCategory == 1) ReaderBackgrounds.paper else ReaderBackgrounds.pictures
    val entries = if (backgroundCategory == 0) colors.map { Triple(it.first, 0, it.second) } else assets.map { Triple(it.substringBeforeLast('.'), 1, it) }
    entries.chunked(3).forEach { items ->
        val line = row()
        items.forEach { (name, type, value) ->
            val selected = ReadBookConfig.durConfig.curBgType() == type && ReadBookConfig.durConfig.curBgStr().equals(value, true)
            val card = column().apply { setOnClickListener { ReadBookConfig.durConfig.setCurBg(type, value); changed(true) } }
            val preview = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(if (type == 0) Color.parseColor(value) else palette.well, 9, if (selected) accent else palette.line)
                clipToOutline = true
                contentDescription = name
                if (type == 1) ImageLoader.load(context, "file:///android_asset/bg/$value".toUri()).into(this)
                if (AppConfig.isNightTheme && type == 1) alpha = .65f
            }
            card.addView(preview, LayoutParams(-1, dp(Ui.CONTROL_NORMAL)))
            card.addView(text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION, if (selected) palette.accentText else palette.secondary).apply { gravity = Gravity.CENTER; maxLines = 1 }, LayoutParams(-1, dp(23)))
            line.addView(card, LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        }
        repeat(3 - items.size) { line.addView(View(context), LayoutParams(0, 1, 1f)) }
        body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }
    actionRow(body, "自选图片与颜色", "更多调校") { show(Page.BACKGROUND_DETAILS) }
}

internal fun ReadMenuWorkbench.buildBackgroundDetails(body: LinearLayout) {
    actionRow(body, "选择图片或自定义颜色") { advanced(Advanced.BACKGROUND) }
    actionRow(body, "文字颜色") { advanced(Advanced.TEXT_COLOR) }
    slider(body, "透明度", ReadBookConfig.bgAlpha, 0, 100, { "$it%" }) { ReadBookConfig.bgAlpha = it; changed(flags = arrayListOf(3)) }
}

private fun ReadMenuWorkbench.commentColorRow(body: LinearLayout) {
    val summary = ThemeConfig.getCommentIndicatorColor(context)
        ?: context.getString(R.string.theme_color_follow_source)
    actionRow(body, context.getString(R.string.theme_comment_indicator), summary) {
        commentColorParent = page
        commentColorNight = AppConfig.isNightTheme
        show(Page.COMMENT_COLORS)
    }
}

internal fun ReadMenuWorkbench.buildThemes(body: LinearLayout) {
    val presets = if (AppConfig.isNightTheme) listOf(Triple("静夜", "#1E2528", "#BEC5C4"), Triple("石墨", "#292E32", "#CDD3D5"), Triple("暖夜", "#322B25", "#CFC1AB"))
        else listOf(Triple("暖纸", "#F1EBDD", "#464B44"), Triple("青庭", "#E7EDE5", "#47584A"), Triple("素白", "#F8FAF8", "#303934"))
    val cards = row()
    presets.forEach { (name, bg, ink) ->
        val selected = ReadBookConfig.durConfig.curBgType() == 0 && ReadBookConfig.durConfig.curBgStr().equals(bg, true)
        val card = column().apply {
            background = rounded(palette.well, Ui.RADIUS_CONTROL, if (selected) accent else palette.line)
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
        card.addView(text(if (selected) "$name ✓" else name, Ui.TEXT_CAPTION, if (selected) palette.accentText else palette.text).apply { gravity = Gravity.CENTER }, LayoutParams(-1, dp(24)))
        cards.addView(card, LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
    }
    body.addView(cards)
    actionRow(body, context.getString(R.string.read_menu_theme_mine), "${ReadMenuThemeSuiteStore.load(context).size} 个已保存") { show(Page.THEME_LIBRARY) }
    body.addView(text("颜色预设保留当前字体、字号和间距", Ui.TEXT_CAPTION, palette.secondary), LayoutParams(-1, dp(24)))
}

internal fun ReadMenuWorkbench.buildThemeLibrary(body: LinearLayout) {
    actionRow(body, "保存当前主题", "＋ 新建") { show(Page.SAVE) }
    val saved = ReadMenuThemeSuiteStore.load(context)
    if (saved.isEmpty()) note(body, "还没有保存的主题。调整好外观后，可保存为自己的阅读习惯。")
    saved.forEach { suite ->
        val line = row()
        line.addView(text(suite.name, Ui.TEXT_BODY).apply { minHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { suite.applyToReader(); changed(true) } }, LayoutParams(0, -2, 1f))
        line.addView(text("•••", Ui.TEXT_BODY, palette.secondary).apply { gravity = Gravity.CENTER; contentDescription = "管理${suite.name}"; setOnClickListener { manageTheme(suite) } }, LayoutParams(dp(Ui.CONTROL_NORMAL), dp(Ui.CONTROL_NORMAL)))
        body.addView(line)
    }
}

internal fun ReadMenuWorkbench.buildScope(body: LinearLayout) {
    note(body, "为本书单独保存字体、间距、背景和翻页方式；设为默认时，其他书籍已有的独立外观会保留。")
    button(body, "${if (ReadBookConfig.hasBookAppearance) "✓ " else ""}仅对本书生效") { ReadBookConfig.useBookAppearance(); changed(true) }
    button(body, "${if (!ReadBookConfig.hasBookAppearance) "✓ " else ""}设为默认阅读外观") { ReadBookConfig.useDefaultAppearance(promoteCurrent = true); changed(true) }
    addDivider(body)
    actionRow(body, "本书恢复为默认外观") {
        confirm("恢复默认外观？", "只清除本书的独立外观，保留全局默认配置。") { ReadBookConfig.useDefaultAppearance(); changed(true) }
    }
    note(body, "当前配置\n${ReadBookConfig.textSize} 号字 · 行间距 ${ReadBookConfig.lineSpacingExtra} · 段间距 ${ReadBookConfig.paragraphSpacing}")
    actionRow(body, "撤销本次菜单中的外观调整") {
        undoConfig?.let {
            ReadBookConfig.restoreAppearance(it)
            changed(true)
        }
    }
    button(body, "完成", true) { show(scopeParent) }
}

internal fun ReadMenuWorkbench.buildSave(body: LinearLayout) {
    note(body, "${ReadBookConfig.textSize} 号字 · 行间距 ${ReadBookConfig.lineSpacingExtra} · 段间距 ${ReadBookConfig.paragraphSpacing}\n保存当前实际配置，之后可重命名、复制或导出。")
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
    choose(suite.name, listOf("应用", "重命名", "复制", "导出分享", "删除")) { index ->
        when (index) {
            0 -> { suite.applyToReader(); changed(true) }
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
            3 -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "application/json"; putExtra(Intent.EXTRA_TEXT, GSON.toJson(suite)); putExtra(Intent.EXTRA_SUBJECT, suite.name) }, "导出阅读主题"))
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
