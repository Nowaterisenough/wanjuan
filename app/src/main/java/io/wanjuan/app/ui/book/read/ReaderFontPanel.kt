package io.wanjuan.app.ui.book.read

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.ui.font.ReaderFontLibrary
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val kaiFont = Regex("楷|kai", RegexOption.IGNORE_CASE)
private val systemFonts = listOf("宋体" to 1, "黑体" to 0, "等宽" to 2)

internal fun ReadMenuWorkbench.fontOptions(body: LinearLayout) {
    val current = ReadBookConfig.textFont
    val codes = listOf(1, 0, -1, 2)
    val selected = when {
        current.isBlank() -> codes.indexOf(ReadBookConfig.systemTypeface)
        kaiFont.containsMatchIn(current) -> 2
        else -> -1
    }
    segmentedOption(body, "字体", listOf("宋体", "黑体", "楷体", "等宽"), selected,
        typefaces = listOf(Typeface.SERIF, Typeface.DEFAULT, ChapterProvider.typeface.takeIf { selected == 2 },
            Typeface.MONOSPACE)) { index ->
        if (index != 2) {
            applyFont("", codes[index])
        } else {
            // Do not highlight a font until a usable file was selected.
            refresh()
            scope.launch {
                val fonts = withContext(Dispatchers.IO) {
                    ReaderFontLibrary.list(context, current).filter { kaiFont.containsMatchIn(it.name) }
                }
                if (page != Page.LAYOUT || current != ReadBookConfig.textFont) return@launch
                when (fonts.size) {
                    0 -> confirm("导入楷体", "请选择 TTF 或 OTF 格式的楷体文件。") { advanced(Advanced.FONT_IMPORT) }
                    1 -> applyFont(fonts.first().path)
                    else -> choose("楷体", fonts.map { it.name }) { applyFont(fonts[it].path) }
                }
            }
        }
    }
    val name = if (current.isBlank()) "字体库" else ReaderFontLibrary.name(context, current)
    option(body, "自定义字体", name) { show(Page.FONTS) }
}

private fun ReadMenuWorkbench.applyFont(path: String, system: Int = 0) {
    ReadBookConfig.textFont = path
    ReadBookConfig.systemTypeface = system
    changed(true, arrayListOf(2, 5, 6, 9, 11))
}

internal fun ReadMenuWorkbench.buildFonts(body: LinearLayout) {
    val current = ReadBookConfig.textFont
    val system = systemFonts.indexOfFirst { it.second == ReadBookConfig.systemTypeface }
    segmentedOption(body, "系统字体", systemFonts.map { it.first }, if (current.isBlank()) system else -1,
        typefaces = listOf(Typeface.SERIF, Typeface.DEFAULT, Typeface.MONOSPACE)) {
        applyFont("", systemFonts[it].second)
    }
    val header = control(body, false)
    header.addView(text("我的字体", 15, bold = true), LayoutParams(0, -2, 1f))
    val compare = text("对比", 14, palette.accentText).apply {
        gravity = Gravity.CENTER
        isFocusable = true
        isVisible = !managingFonts
        contentDescription = "字体对比"
        setOnClickListener { compareFonts() }
    }
    header.addView(compare, LayoutParams(dp(50), dp(46)))
    val manage = text(if (managingFonts) "完成" else "管理", 14, palette.accentText).apply {
        gravity = Gravity.CENTER
        setOnClickListener { managingFonts = !managingFonts; refresh() }
    }
    header.addView(manage, LayoutParams(dp(48), dp(46)))
    if (managingFonts) {
        option(body, "恢复移出的字体") { ReaderFontLibrary.restoreHidden(context); refresh() }
    }
    val list = column()
    body.addView(list)
    option(body, "从文件夹选择") { advanced(Advanced.FONT) }
    scope.launch {
        val fonts = withContext(Dispatchers.IO) { ReaderFontLibrary.list(context, current) }
        if (page != Page.FONTS || content !== body) return@launch
        manage.isVisible = fonts.isNotEmpty() || managingFonts || ReaderFontLibrary.hasHiddenFonts(context)
        if (fonts.isEmpty()) {
            val add = column().apply {
                gravity = Gravity.CENTER
                background = rounded(palette.well, 18)
                isFocusable = true
                setOnClickListener { advanced(Advanced.FONT_IMPORT) }
                addView(icon(R.drawable.ic_lucide_plus, "", accent, 22), LayoutParams(dp(28), dp(28)))
                addView(text("添加本地字体", 15, palette.accentText, true), LayoutParams(-2, -2))
                addView(text("TTF · OTF", 12, palette.secondary), LayoutParams(-2, dp(23)))
            }
            GlassStyle.pressFeedback(add)
            list.addView(add, LayoutParams(-1, dp(116)).apply { bottomMargin = dp(8) })
        }
        fonts.sortedByDescending { it.path == current }.forEach { font ->
            list.addView(fontRow(font, font.path == current), LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }
}

private fun ReadMenuWorkbench.fontRow(font: ReaderFontLibrary.Font, selected: Boolean): LinearLayout {
    val card = row().apply {
        minimumHeight = dp(78)
        background = rounded(if (selected) context.getColor(R.color.reader_soft_action) else palette.well, 16,
            if (selected) accent else android.graphics.Color.TRANSPARENT)
        isSelected = selected
        setPadding(dp(15), dp(9), dp(10), dp(9))
    }
    val sample = text("山川异域，风月同天。 Aa 123", 17).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    val name = text(font.name, 13, if (selected) palette.accentText else palette.secondary, selected).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    card.addView(column().apply {
        addView(name, LayoutParams(-1, dp(23)))
        addView(sample, LayoutParams(-1, dp(32)))
    }, LayoutParams(0, -2, 1f))
    if (managingFonts) {
        card.addView(text("移出", 14, palette.accentText).apply {
            gravity = Gravity.CENTER
            setOnClickListener {
                val message = if (selected) "本书将使用系统字体。已保存的主题仍可使用该字体。" else "已保存的主题仍可使用该字体。"
                confirm("移出「${font.name}」？", message) {
                    ReaderFontLibrary.hide(context, font.path)
                    if (selected) applyFont("") else refresh()
                }
            }
        }, LayoutParams(dp(48), dp(48)))
    } else {
        card.addView(icon(R.drawable.ic_lucide_check, "已选", accent).apply {
            isVisible = selected
        }, LayoutParams(dp(30), dp(30)))
        card.isFocusable = true
        GlassStyle.pressFeedback(card)
    }
    val owner = content
    scope.launch {
        val face = withContext(Dispatchers.IO) {
            runCatching { ReaderFontLibrary.typeface(context, font.path) }.getOrNull()
        }
        if (page != Page.FONTS || content !== owner) return@launch
        if (face != null) sample.typeface = face else sample.text = "字体不可用，请重新导入"
        if (!managingFonts) card.setOnClickListener {
            if (face != null) applyFont(font.path) else context.toastOnUi("字体不可用，请重新导入")
        }
    }
    return card
}

private data class FontChoice(val name: String, val path: String = "", val system: Int = 0) {
    fun active(style: ReadMenuThemeSuite) =
        path == style.textFont.orEmpty() && (path.isNotEmpty() || system == style.systemTypeface)
}

private fun ReadMenuWorkbench.compareFonts() {
    val owner = content
    val current = ReadMenuThemeSuite.captureCurrent("当前外观")
    scope.launch {
        val files = withContext(Dispatchers.IO) { ReaderFontLibrary.list(context, current.textFont.orEmpty()) }
        if (page != Page.FONTS || content !== owner) return@launch
        val choices = files.map { FontChoice(it.name, it.path) } +
            systemFonts.map { (name, code) -> FontChoice(name, system = code) }
        quickSheet("字体对比") { body, dialog ->
            val excerpt = ReaderExcerpt.current()
            val pair = row()
            val first = choices.firstOrNull { it.active(current) } ?: choices.first()
            val selected = mutableListOf(first, choices.first { it != first })
            selected.indices.forEach { side ->
                val card = column()
                val name = disclosureText("", 14, palette.text, dropdown = true).apply {
                    isFocusable = true
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                }
                val sample = ReaderSampleView(context, scope, excerpt, ReaderSampleView.Mode.Font, current)
                val action = text("", 14, palette.accentText, true).apply {
                    isFocusable = true
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        val font = selected[side]
                        applyFont(font.path, font.system)
                        dialog.dismiss()
                    }
                }
                GlassStyle.pressFeedback(action)
                fun render(font: FontChoice) {
                    selected[side] = font
                    name.text = font.name
                    name.contentDescription = (if (side == 0) "左侧字体" else "右侧字体") + "，" + font.name
                    action.isEnabled = false
                    fun ready(available: Boolean) {
                        val active = font.active(current)
                        action.text = when {
                            !available -> "字体不可用"
                            active -> "正在使用"
                            else -> "使用此字体"
                        }
                        action.isEnabled = available && !active
                        action.setTextColor(if (action.isEnabled) palette.accentText else palette.secondary)
                        action.background = rounded(if (action.isEnabled) palette.selected else palette.well, 22)
                        action.contentDescription = action.text.toString() + "，" + font.name
                    }
                    sample.onAvailability = ::ready
                    sample.bind(current.copy(textFont = font.path, systemTypeface = font.system))
                }
                name.setOnClickListener {
                    val candidates = choices.filter { it !in selected }
                    choose("选择字体", candidates.map { it.name }) { render(candidates[it]) }
                }
                card.addView(name, LayoutParams(-1, dp(45)))
                card.addView(sample, LayoutParams(-1, dp(245)))
                card.addView(action, LayoutParams(-1, dp(44)).apply { topMargin = dp(14) })
                pair.addView(card, LayoutParams(0, -2, 1f).apply { if (side == 1) marginStart = dp(12) })
                render(selected[side])
            }
            body.addView(pair)
        }
    }
}
