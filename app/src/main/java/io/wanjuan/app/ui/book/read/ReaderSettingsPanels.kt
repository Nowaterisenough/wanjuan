package io.wanjuan.app.ui.book.read

import android.text.TextUtils
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefString

private fun ReadMenuWorkbench.settingsActions(body: LinearLayout, menu: Menu): Map<Int, List<MenuItem>> {
    val shortcuts = linkedMapOf(
        R.id.menu_add_bookmark to R.drawable.ic_bookmark,
        R.id.menu_edit_content to R.drawable.ic_edit,
        R.id.menu_download to R.drawable.ic_lucide_download,
        R.id.menu_update_toc to R.drawable.ic_lucide_refresh_cw
    )
    val visible = (0 until menu.size()).map(menu::getItem).filter { it.isVisible }
    val quick = row()
    shortcuts.forEach { (id, image) ->
        val item = visible.firstOrNull { it.itemId == id } ?: return@forEach
        val label = item.title.toString()
        val tile = column().apply {
            gravity = Gravity.CENTER
            background = rounded(palette.well, 10)
            isFocusable = true
            contentDescription = label
            setOnClickListener { menu.performIdentifierAction(id, 0) }
            addView(icon(image, label, palette.text).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(dp(26), dp(26)))
            addView(text(label, Ui.TEXT_CAPTION).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LayoutParams(-1, dp(22)))
        }
        quick.addView(tile, LayoutParams(0, dp(64), 1f).apply {
            if (quick.childCount > 0) marginStart = dp(6)
        })
    }
    if (quick.childCount > 0) {
        body.addView(quick, LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(8) })
    }
    // The book, source and sync state determine which menu items are available.
    return visible.filterNot {
        it.itemId in shortcuts || it.itemId == R.id.menu_read_search
    }.groupBy { item ->
        when (item.itemId) {
            R.id.menu_get_progress, R.id.menu_cover_progress -> R.string.reader_settings_sync
            R.id.menu_login, R.id.menu_change_source, R.id.menu_refresh -> R.string.reader_settings_source
            R.id.menu_reverse_content, R.id.menu_effective_replaces,
            R.id.menu_paragraph_rule_manage -> R.string.reader_settings_content
            R.id.menu_log, R.id.menu_help -> R.string.reader_settings_support
            else -> if (item.isCheckable) R.string.reader_settings_content else R.string.reader_settings_book
        }
    }
}

private fun ReadMenuWorkbench.settingsActionRow(body: LinearLayout, menu: Menu, item: MenuItem) {
    val title = item.title.toString()
    if (item.itemId == R.id.menu_page_anim) {
        actionRow(body, title, "仅本书") { openTurning(bookOnly = true) }
        return
    }
    if (item.isCheckable) {
        switchRow(body, title, item.isChecked) { menu.performIdentifierAction(item.itemId, 0) }
        return
    }
    val popup = when (item.itemId) {
        R.id.menu_refresh -> R.menu.book_read_refresh
        R.id.menu_change_source -> R.menu.book_read_change_source
        else -> null
    }
    val hint = when {
        popup != null -> "长按选择范围"
        item.itemId == R.id.menu_toc_regex -> "识别本书章节"
        else -> ""
    }
    actionRow(body, title, hint) {
        menu.performIdentifierAction(item.itemId, 0)
    }
    if (popup != null) body.getChildAt(body.childCount - 1).setOnLongClickListener {
        (callbacks as? ReadBookActivity)?.showSourceToolChoices(it, popup)
        true
    }
}

internal fun ReadMenuWorkbench.buildSettings(body: LinearLayout) {
    option(body, "外观范围", scopeLabel) { showScopeSheet() }
    option(body, "翻页设置", "动画、自动翻页") { showTurningSheet() }
    segmentedOption(body, "点击翻页", listOf("默认", "左手", "右手", "关"), TouchAreaEditor.preset(context)) {
        TouchAreaEditor.applyPreset(context, it)
    }
    toggleOption(body, "章节缩略条", context.getPrefBoolean(PreferKey.showChapterMinimap, true)) {
        context.putPrefBoolean(PreferKey.showChapterMinimap, it)
    }
    toggleOption(body, "显示亮度条", context.getPrefBoolean(PreferKey.showBrightnessView, true)) {
        context.putPrefBoolean(PreferKey.showBrightnessView, it)
    }
    toggleOption(body, "选择文本", context.getPrefBoolean(PreferKey.textSelectAble, true)) {
        context.putPrefBoolean(PreferKey.textSelectAble, it)
        postEvent(PreferKey.textSelectAble, it)
    }
    option(body, "标题与页眉页脚") { showPageSheet() }
    option(body, "主题与配色") { showColorsSheet() }
}

internal fun ReadMenuWorkbench.buildReaderTools(body: LinearLayout) {
    val menu = callbacks.prepareReaderActions()
    val actions = menu?.let { settingsActions(body, it) }.orEmpty()
    var firstGroup = true
    fun group(title: Int, controls: (() -> Unit)? = null) {
        val items = actions[title].orEmpty()
        if (items.isEmpty() && controls == null) return
        if (!firstGroup) addDivider(body, margin = 6)
        firstGroup = false
        val heading = text(context.getString(title), Ui.TEXT_CAPTION, palette.secondary, bold = true)
        ViewCompat.setAccessibilityHeading(heading, true)
        body.addView(heading, LayoutParams(-1, dp(30)))
        controls?.invoke()
        if (menu != null) items.forEach { settingsActionRow(body, menu, it) }
    }

    group(R.string.reader_settings_book) {
        val scope = if (ReadBookConfig.hasBookAppearance) R.string.settings_reader_scope_book
            else R.string.settings_reader_scope_default
        actionRow(body, context.getString(R.string.settings_reader_scope), context.getString(scope)) { show(Page.SCOPE) }
    }
    group(R.string.reader_settings_content)
    group(R.string.reader_settings_source)
    group(R.string.reader_settings_sync)
    group(R.string.reader_settings_screen) {
        screenChoice(body, context.getString(R.string.screen_direction), PreferKey.screenOrientation,
            R.array.screen_direction_title, R.array.screen_direction_value) {
            (callbacks as? BaseReadBookActivity)?.setOrientation()
        }
        screenChoice(body, context.getString(R.string.settings_screen_timeout), PreferKey.keepLight,
            R.array.screen_time_out, R.array.screen_time_out_value) { postEvent(PreferKey.keepLight, true) }
        switchRow(body, context.getString(R.string.pt_hide_status_bar), ReadBookConfig.hideStatusBar) {
            context.putPrefBoolean(PreferKey.hideStatusBar, it)
            ReadBookConfig.hideStatusBar = it
            changed(flags = arrayListOf(0, 2, 5))
        }
        actionRow(body, context.getString(R.string.settings_area), "左右手与自定义") { show(Page.TOUCH) }
        actionRow(body, context.getString(R.string.settings_reader_display),
            context.getString(R.string.settings_display_hint)) { show(Page.ADVANCED_SETTINGS) }
    }
    group(R.string.reader_settings_support) {
        actionRow(body, context.getString(R.string.settings_reader),
            context.getString(R.string.settings_app_link)) { callbacks.openReadingPreferences(null) }
        actionRow(body, context.getString(R.string.settings_manage_replace), "全部书籍") { advanced(Advanced.REPLACE) }
    }
}

private fun ReadMenuWorkbench.screenChoice(
    body: LinearLayout, label: String, key: String,
    labelsRes: Int, valuesRes: Int, onChange: () -> Unit
) {
    val labels = resources.getStringArray(labelsRes)
    val values = resources.getStringArray(valuesRes)
    val index = values.indexOf(context.getPrefString(key, "0")).coerceAtLeast(0)
    actionRow(body, label, labels[index]) {
        choose(label, labels.toList()) {
            context.putPrefString(key, values[it])
            onChange()
            refresh()
        }
    }
}

internal fun ReadMenuWorkbench.buildTouch(body: LinearLayout) {
    val editor = TouchAreaEditor(context)
    touchEditor = editor
    body.addView(editor, -1, -2)
}
