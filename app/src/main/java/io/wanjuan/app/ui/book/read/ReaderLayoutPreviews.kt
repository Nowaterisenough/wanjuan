package io.wanjuan.app.ui.book.read

import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import io.wanjuan.app.R
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.ui.book.read.ReadMarginPreviewView.Mode
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced

private val layoutEditors = listOf(
    Triple("正文边距", Mode.Body, Advanced.BODY),
    Triple("正文标题", Mode.Title, Advanced.TITLE),
    Triple("页眉", Mode.Header, Advanced.HEADER),
    Triple("页脚", Mode.Footer, Advanced.FOOTER)
)

private fun ReadMenuWorkbench.pageSample() = object : View(context) {
    override fun onDraw(canvas: Canvas) = callbacks.drawPagePreview(canvas, width, height)
}

private fun ReadMenuWorkbench.enlargePage() {
    detailDialog?.dismiss()
    val dialog = Dialog(context, android.R.style.Theme_Material_NoActionBar_Fullscreen)
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
    dialog.setContentView(pageSample().apply {
        contentDescription = "关闭版式预览"
        setOnClickListener { dialog.dismiss() }
    })
    dialog.setOnDismissListener { if (detailDialog === dialog) detailDialog = null }
    detailDialog = dialog
    dialog.show()
}

internal fun ReadMenuWorkbench.layoutOverview(parent: LinearLayout) {
    val group = row()
    val paper = FrameLayout(context).apply {
        contentDescription = "放大版式预览"
        isFocusable = true
        background = rounded(palette.well, 16)
        clipToOutline = true
        addView(pageSample(), FrameLayout.LayoutParams(-1, -1))
        addView(icon(R.drawable.ic_fullscreen, "", palette.text, 22).apply {
            background = rounded(palette.surface, 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(6)
            bottomMargin = dp(6)
        })
        setOnClickListener { enlargePage() }
    }
    GlassStyle.pressFeedback(paper)
    group.addView(paper, LayoutParams(0, -1, 1f).apply { marginEnd = dp(12) })
    val controls = column()
    layoutEditors.forEachIndexed { i, (label, mode, target) ->
        val card = row().apply {
            background = rounded(palette.well, 15)
            isFocusable = true
            contentDescription = label
            setOnClickListener { advanced(target) }
            addView(ReadMarginPreviewView(context).apply { showSettings(mode) },
                LayoutParams(dp(34), dp(44)).apply { marginStart = dp(10); marginEnd = dp(9) })
            val labelView = if (resources.configuration.screenWidthDp < 375) text(label, 14)
                else disclosureText(label, 14, palette.text)
            addView(labelView, LayoutParams(0, -1, 1f).apply { marginEnd = dp(8) })
        }
        GlassStyle.pressFeedback(card)
        controls.addView(card, LayoutParams(-1, 0, 1f).apply { if (i > 0) topMargin = dp(8) })
    }
    group.addView(controls, LayoutParams(0, -1, 1.12f))
    parent.addView(group, LayoutParams(-1, dp(284)).apply { topMargin = dp(8); bottomMargin = dp(8) })
}

internal fun ReadMenuWorkbench.layoutShortcuts(
    parent: LinearLayout, beforeEdit: () -> Unit = {}
): () -> Unit {
    val line = row()
    val previews = layoutEditors.mapIndexed { i, (label, mode, target) ->
        val preview = ReadMarginPreviewView(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            showSettings(mode)
        }
        val card = column().apply {
            gravity = Gravity.CENTER
            background = rounded(palette.well, 15)
            contentDescription = label
            isFocusable = true
            setOnClickListener {
                beforeEdit()
                advanced(target)
            }
            addView(preview, LayoutParams(-1, dp(48)))
            addView(text(label, 12).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            }, LayoutParams(-1, dp(21)).apply { topMargin = dp(3) })
        }
        GlassStyle.pressFeedback(card)
        line.addView(card, LayoutParams(0, dp(84), 1f).apply {
            if (i > 0) marginStart = dp(8)
        })
        preview to mode
    }
    parent.addView(line, LayoutParams(-1, -2).apply { topMargin = dp(8) })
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
    update(mode, top, bottom, left, right, titleSize, titleMode, divider, slots)
}
