package io.wanjuan.app.ui.book.read

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.View.MeasureSpec
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.children
import com.google.android.flexbox.FlexboxLayout
import io.wanjuan.app.R
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.PopupActionMenuBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.uiTypeface
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.isAbsUrl
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.share
import io.wanjuan.app.utils.toastOnUi

class TextActionMenu(private val context: Context, private val callBack: CallBack) :
    PopupWindow(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) {

    private val binding = PopupActionMenuBinding.inflate(LayoutInflater.from(context))
    private val extraItems = PopupMenu(context, binding.root).apply {
        inflate(R.menu.content_select_action)
    }.menu.children.filter { item -> SelectionAction.entries.none { it.menuId == item.itemId } }.toList()
    private var preferences = SelectionActions.load(context)
    private var expanded = false
    private var anchor: Anchor? = null

    private data class Anchor(val view: View, val height: Int, val center: Int, val top: Int, val bottom: Int)

    init {
        contentView = binding.root
        isTouchable = true
        isOutsideTouchable = false
        isFocusable = false
        elevation = 5f.dpToPx()
        setOnDismissListener { anchor = null }
    }

    fun upMenu() {
        preferences = SelectionActions.load(context)
        expanded = context.getPrefBoolean(PreferKey.expandTextMenu)
        if (isShowing) render()
    }

    fun show(view: View, windowHeight: Int, startX: Int, startTopY: Int,
             startBottomY: Int, endX: Int, endBottomY: Int) {
        preferences = SelectionActions.load(context)
        preferences.automatic?.let {
            runAction(it.menuId)
            return
        }
        anchor = Anchor(view, minOf(windowHeight, view.height), (startX + endX) / 2,
            startTopY, maxOf(startBottomY, endBottomY))
        expanded = context.getPrefBoolean(PreferKey.expandTextMenu)
        render()
    }

    private fun render() {
        val target = anchor ?: return
        val palette = ReaderSheetStyle.textReader(context)
        val radius = UiCorner.actionRadius(context)
        binding.root.background = UiCorner.opaqueRoundedStroke(palette.surface,
            UiCorner.scaledDp(14f), 1.dpToPx(), palette.stroke)
        binding.actions.removeAllViews()
        fun add(title: CharSequence, accent: Boolean = false, click: () -> Unit): TextView {
            val button = TextView(context).apply {
                text = title
                textSize = 14f
                typeface = context.uiTypeface()
                gravity = Gravity.CENTER
                setTextColor(if (accent) palette.selectedTextColor else palette.textColor)
                setPadding(9.dpToPx(), 4.dpToPx(), 9.dpToPx(), 4.dpToPx())
                minWidth = 44.dpToPx()
                minHeight = 42.dpToPx()
                isFocusable = true
                background = if (accent) WindowStyle.filledBackground(palette.panelStrong, radius)
                    else UiCorner.actionSelector(Color.TRANSPARENT, palette.panel, radius)
                setOnClickListener { click() }
            }
            binding.actions.addView(button, FlexboxLayout.LayoutParams(-2, -2))
            return button
        }
        preferences.enabled.forEach { action ->
            val button = add(context.getString(action.label)) { runAction(action.menuId) }
            if (action == SelectionAction.ALOUD) button.setOnLongClickListener {
                val continuous = AppConfig.contentSelectSpeakMod == 0
                AppConfig.contentSelectSpeakMod = if (continuous) 1 else 0
                context.toastOnUi(if (continuous) R.string.content_select_speak_from_selection
                    else R.string.content_select_speak_selected)
                true
            }
        }
        val more = add(if (expanded) context.getString(R.string.sel_less) else "•••", true) {
            expanded = !expanded
            render()
        }
        more.contentDescription = context.getString(if (expanded) R.string.sel_less else R.string.more_menu)
        if (expanded) {
            val first = binding.actions.childCount
            extraItems.forEach { item -> add(item.title ?: "") { runAction(item.itemId) } }
            val tools = textTools()
            if (tools.isNotEmpty()) add(context.getString(R.string.sel_tools)) { chooseTool(tools) }
            if (binding.actions.childCount > first) {
                val params = binding.actions.getChildAt(first).layoutParams as FlexboxLayout.LayoutParams
                params.isWrapBefore = true
            }
        }
        binding.root.scrollTo(0, 0)
        place(target)
    }

    private fun place(target: Anchor) {
        val margin = 8.dpToPx()
        val view = target.view
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val visible = Rect()
        view.getWindowVisibleDisplayFrame(visible)
        val top = maxOf(0, visible.top - location[1]) + margin
        val bottom = minOf(target.height, visible.bottom - location[1]) - margin
        val limit = (view.width - margin * 2).coerceAtLeast(1)
        val above = target.top - margin - top
        val below = bottom - target.bottom - margin
        val maxHeight = maxOf(above, below, 96.dpToPx()).coerceAtMost((bottom - top).coerceAtLeast(1))
        contentView.measure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
        val w = contentView.measuredWidth.coerceAtMost(limit)
        val h = contentView.measuredHeight.coerceAtMost(maxHeight)
        val x = (target.center - w / 2).coerceIn(margin, maxOf(margin, view.width - w - margin))
        val y = if (above >= h || above > below) target.top - margin - h else target.bottom + margin
        view.getLocationInWindow(location)
        val left = x + location[0]
        val offset = y.coerceIn(top, maxOf(top, bottom - h)) + location[1]
        if (isShowing) update(left, offset, w, h)
        else {
            width = w
            height = h
            showAtLocation(view, Gravity.TOP or Gravity.LEFT, left, offset)
        }
    }

    private fun runAction(id: Int) {
        try {
            if (callBack.onMenuItemSelected(id)) return
            when (id) {
                R.id.menu_copy -> context.sendToClip(callBack.selectedText)
                R.id.menu_share_str -> context.share(callBack.selectedText)
                R.id.menu_browser -> {
                    val selection = callBack.selectedText
                    val intent = if (selection.isAbsUrl()) Intent(Intent.ACTION_VIEW, Uri.parse(selection))
                    else Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, selection)
                    context.startActivity(intent)
                }
            }
        } catch (e: Exception) {
            context.toastOnUi(e.localizedMessage ?: "ERROR")
        } finally {
            callBack.onMenuActionFinally()
        }
    }

    private fun textTools(): List<android.content.pm.ResolveInfo> = runCatching {
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"), 0)
            .filter { it.activityInfo.exported && it.activityInfo.enabled }
    }.getOrDefault(emptyList())

    private fun chooseTool(tools: List<android.content.pm.ResolveInfo>) {
        val selection = callBack.selectedText
        val labels = tools.map { it.loadLabel(context.packageManager) }.toTypedArray()
        callBack.onMenuActionFinally()
        AlertDialog.Builder(context).setTitle(R.string.sel_tools)
            .setItems(labels) { _, index ->
                val info = tools[index].activityInfo
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
                        .setClassName(info.packageName, info.name)
                        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                        .putExtra(Intent.EXTRA_PROCESS_TEXT, selection))
                }.onFailure { AppLog.put(context.getString(R.string.sel_tools), it, true) }
            }.setNegativeButton(R.string.cancel, null).show().also(ReaderUiStyle::styleDialog)
    }

    interface CallBack {
        val selectedText: String
        fun onMenuItemSelected(itemId: Int): Boolean
        fun onMenuActionFinally()
    }
}
