package io.wanjuan.app.ui.book.read

import android.graphics.Color
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.glide.ImageLoader
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.utils.externalFiles
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Background(val label: String, val type: Int, val value: String) {
    val selected get() = ReadBookConfig.durConfig.run {
        type == curBgType() && if (type == 2) File(curBgStr()).name == value else curBgStr().equals(value, true)
    }
}

private fun asset(name: String) = Background(name.substringBeforeLast('.'), 1, name)

internal val currentPaperLabel: String get() = ReadBookConfig.durConfig.run {
    when (curBgType()) {
        0 -> "纯色"
        1 -> curBgStr().substringBeforeLast('.')
        else -> "自选图片"
    }
}

internal fun ReadMenuWorkbench.openBackground() {
    val config = ReadBookConfig.durConfig
    backgroundCategory = when {
        config.curBgType() == 2 || config.curBgStr() in ReaderBackgrounds.pictures -> 2
        else -> 1
    }
    show(Page.BACKGROUND)
}

internal fun ReadMenuWorkbench.applyReaderBackground(type: Int, value: String) {
    ReadBookConfig.durConfig.setCurBg(type, value)
    // An invisible background or a fully clipped tone makes a new selection look ineffective.
    if (ReadBookConfig.bgAlpha == 0) ReadBookConfig.bgAlpha = 100
    if (ReadBookConfig.bgBrightness == 0 || ReadBookConfig.bgBrightness == 100) ReadBookConfig.bgBrightness = 50
    changed(true, arrayListOf(1, 3))
}

internal fun ReadMenuWorkbench.backgroundStrip(body: LinearLayout) {
    val heading = row().apply {
        isFocusable = true
        setOnClickListener { openBackground() }
        addView(text("纸张与图片", 15), LayoutParams(0, dp(40), 1f))
        addView(text("全部", 13, palette.accentText))
        addView(icon(R.drawable.ic_lucide_chevron_right, "", palette.accentText, 15), LayoutParams(dp(18), dp(18)))
    }
    body.addView(heading)
    val config = ReadBookConfig.durConfig
    val choices = ReaderBackgrounds.paper.take(4).map(::asset).toMutableList()
    if (config.curBgType() != 0 && choices.none { it.selected }) {
        choices[3] = Background(currentPaperLabel, config.curBgType(), config.curBgStr())
    }
    val strip = row()
    choices.forEachIndexed { i, entry ->
        strip.addView(backgroundTile(entry, true), LayoutParams(0, -2, 1f).apply {
            if (i > 0) marginStart = dp(8)
        })
    }
    body.addView(strip, LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
}

internal fun ReadMenuWorkbench.buildBackground(body: LinearLayout) {
    body.addView(choiceBar(listOf("纯色", "纸张", "图片"), backgroundCategory) {
        backgroundCategory = it
        refresh()
    })
    val grid = column()
    body.addView(grid)
    when (backgroundCategory) {
        0 -> {
            val colors = if (AppConfig.isNightTheme) listOf("墨蓝" to "#131C29", "石墨" to "#282D35",
                "暖灰" to "#322B25", "静夜" to "#1E2524", "纯黑" to "#000000")
            else listOf("纸白" to "#F5F1E7", "暖纸" to "#F8F4E9", "青庭" to "#E3EEE4",
                "雾蓝" to "#DCE5E8", "纯白" to "#FFFFFF")
            backgroundGrid(grid, colors.map { Background(it.first, 0, it.second) })
            option(body, "自定义颜色") { advanced(Advanced.PAPER_COLOR) }
        }
        1 -> backgroundGrid(grid, ReaderBackgrounds.paper.map(::asset))
        2 -> {
            val imported = column()
            grid.addView(imported)
            backgroundGrid(grid, ReaderBackgrounds.pictures.map(::asset))
            scope.launch {
                val files = withContext(Dispatchers.IO) { ReaderBackgroundLibrary.files(context) }
                if (content !== body || page != Page.BACKGROUND) return@launch
                val selected = File(ReadBookConfig.durConfig.curBgStr()).name
                val entries = files.mapIndexed { i, file ->
                    Background("自选 ${i + 1}", 2, file.name)
                }.sortedByDescending { it.value == selected }
                backgroundGrid(imported, entries)
            }
        }
    }
    option(body, "背景设置", "颜色、透明度、样式") { show(Page.BACKGROUND_DETAILS) }
    commentColorRow(body)
}

private fun ReadMenuWorkbench.backgroundGrid(body: LinearLayout, items: List<Background>) {
    items.chunked(3).forEach { entries ->
        val line = row()
        repeat(3) { i ->
            val child = entries.getOrNull(i)?.let { backgroundTile(it, false) } ?: View(context)
            line.addView(child, LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(10) })
        }
        body.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }
}

private fun ReadMenuWorkbench.backgroundTile(entry: Background, compact: Boolean): View {
    val selected = entry.selected
    val tile = column().apply {
        isSelected = selected
        isFocusable = true
        contentDescription = entry.label
        setOnClickListener { applyReaderBackground(entry.type, entry.value) }
    }
    GlassStyle.pressFeedback(tile)
    val frame = FrameLayout(context).apply {
        background = rounded(if (selected) accent else palette.line, 11)
        val edge = if (selected) dp(2) else 1
        setPadding(edge, edge, edge, edge)
    }
    val image = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        background = rounded(if (entry.type == 0) Color.parseColor(entry.value) else palette.well, 10)
        clipToOutline = true
        if (entry.type != 0) {
            val uri = if (entry.type == 1) Uri.parse("file:///android_asset/bg/${entry.value}") else {
                val file = File(entry.value)
                Uri.fromFile(if (file.isAbsolute) file else File(context.externalFiles, "bg/${entry.value}"))
            }
            ImageLoader.load(context, uri).dontTransform().into(this)
        }
    }
    frame.addView(image, FrameLayout.LayoutParams(-1, -1))
    if (selected) frame.addView(icon(R.drawable.ic_lucide_check, "当前背景", Color.WHITE, 14).apply {
        background = rounded(0xff146252.toInt(), 10)
    }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP or Gravity.END).apply {
        topMargin = dp(3)
        marginEnd = dp(3)
    })
    tile.addView(frame, LayoutParams(-1, dp(if (compact) 42 else 66)))
    tile.addView(text(entry.label, 12, if (selected) palette.accentText else palette.text, selected).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }, LayoutParams(-1, dp(24)))
    return tile
}
