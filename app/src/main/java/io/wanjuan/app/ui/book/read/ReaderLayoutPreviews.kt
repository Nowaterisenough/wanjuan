package io.wanjuan.app.ui.book.read

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.book.read.ReadMarginPreviewView.Mode
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced

/** Every preview is also the entry point to its full editor. */
internal fun ReadMenuWorkbench.layoutShortcuts(
    parent: LinearLayout,
    large: Boolean = false,
    beforeEdit: () -> Unit = {}
): () -> Unit {
    val items = listOf(
        Triple("正文边距", Mode.Body, Advanced.BODY),
        Triple("正文标题", Mode.Title, Advanced.TITLE),
        Triple("页眉", Mode.Header, Advanced.HEADER),
        Triple("页脚", Mode.Footer, Advanced.FOOTER)
    )
    val previews = mutableListOf<Pair<ReadMarginPreviewView, Mode>>()
    items.chunked(if (large) 2 else 4).forEach { group ->
        val line = row()
        group.forEachIndexed { i, (label, mode, target) ->
            val preview = ReadMarginPreviewView(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                showSettings(mode)
            }
            previews.add(preview to mode)
            val card = column().apply {
                gravity = Gravity.CENTER
                background = rounded(palette.well, 15)
                contentDescription = label
                isFocusable = true
                setOnClickListener {
                    beforeEdit()
                    advanced(target)
                }
                addView(preview, LayoutParams(-1, dp(if (large) 95 else 48)))
                addView(text(label, if (large) 14 else 12).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                }, LayoutParams(-1, dp(if (large) 26 else 21)).apply { topMargin = dp(3) })
            }
            GlassStyle.pressFeedback(card)
            line.addView(card, LayoutParams(0, dp(if (large) 138 else 84), 1f).apply {
                if (i > 0) marginStart = dp(8)
            })
        }
        parent.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    return { previews.forEach { (preview, mode) -> preview.showSettings(mode) } }
}

internal fun ReadMarginPreviewView.showSettings(mode: Mode) = with(ReadBookConfig) {
    val top: Int
    val bottom: Int
    val left: Int
    val right: Int
    val divider: Boolean
    val slots: List<Int>
    when (mode) {
        Mode.Body, Mode.Title -> {
            top = if (mode == Mode.Title) titleTopSpacing else paddingTop
            bottom = if (mode == Mode.Title) titleBottomSpacing else paddingBottom
            left = paddingLeft
            right = paddingRight
            divider = false
            slots = emptyList()
        }
        Mode.Header -> {
            top = headerPaddingTop
            bottom = headerPaddingBottom
            left = headerPaddingLeft
            right = headerPaddingRight
            divider = showHeaderLine
            slots = with(ReadTipConfig) { listOf(tipHeaderLeft, tipHeaderMiddle, tipHeaderRight) }
        }
        Mode.Footer -> {
            top = footerPaddingTop
            bottom = footerPaddingBottom
            left = footerPaddingLeft
            right = footerPaddingRight
            divider = showFooterLine
            slots = with(ReadTipConfig) { listOf(tipFooterLeft, tipFooterMiddle, tipFooterRight) }
        }
    }
    update(mode, top, bottom, left, right, titleSize, titleMode, divider, slots.map { it != ReadTipConfig.none })
}
