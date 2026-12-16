package io.wanjuan.app.ui.source

import io.wanjuan.app.data.entities.ReplaceRule
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.MenuItem
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.StringRes
import io.wanjuan.app.R
import io.wanjuan.app.constant.AppPattern
import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.ui.widget.ModernActionPopup
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

internal enum class SourceStatus(@StringRes val label: Int) {
    ALL(R.string.settings_reset_filter),
    ENABLED(R.string.enabled),
    DISABLED(R.string.disabled),
    LOGIN(R.string.need_login),
    UNGROUPED(R.string.no_group),
    DISCOVERY_ON(R.string.enabled_explore),
    DISCOVERY_OFF(R.string.disabled_explore)
}

internal data class SourceFilter(
    val status: SourceStatus = SourceStatus.ALL,
    val group: String? = null
) {
    fun matches(source: BookSourcePart) = matches(
        source.enabled, source.hasLoginUrl, source.bookSourceGroup, source.enabledExplore
    )

    fun matches(rule: ReplaceRule) = matches(rule.isEnabled, false, rule.group, null)

    fun matches(source: RssSource) = matches(
        source.enabled, !source.loginUrl.isNullOrBlank(), source.sourceGroup, null
    )

    private fun matches(enabled: Boolean, login: Boolean, groups: String?, discovery: Boolean?): Boolean {
        val statusMatches = when (status) {
            SourceStatus.ALL -> true
            SourceStatus.ENABLED -> enabled
            SourceStatus.DISABLED -> !enabled
            SourceStatus.LOGIN -> login
            SourceStatus.UNGROUPED -> groups.isNullOrBlank() || groups.contains("未分组")
            SourceStatus.DISCOVERY_ON -> discovery == true
            SourceStatus.DISCOVERY_OFF -> discovery == false
        }
        return statusMatches && (group == null || groups?.split(AppPattern.splitGroupRegex)?.any { it.trim() == group } == true)
    }
}

class SourceFilterBar(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    private var popup: PopupWindow? = null
    private val statusButton = field(1.1f)
    private val groupButton = field(1f)
    private val addButton = field(.8f)
    internal var selection = SourceFilter()
        private set

    private fun field(weight: Float) = TextView(context).also {
        it.gravity = Gravity.CENTER
        it.textSize = 14f
        it.isSingleLine = true
        it.ellipsize = android.text.TextUtils.TruncateAt.END
        it.setPadding(6.dpToPx(), 0, 6.dpToPx(), 0)
        addView(it, LayoutParams(0, 48.dpToPx(), weight))
    }

    internal fun bind(
        state: Bundle?,
        books: Boolean,
        groups: () -> Collection<String>,
        manageGroups: () -> Unit,
        onAdd: (MenuItem) -> Boolean,
        rules: Boolean = false,
        onChanged: () -> Unit
    ) {
        val statuses = SourceStatus.entries.filter {
            when (it) {
                SourceStatus.DISCOVERY_ON, SourceStatus.DISCOVERY_OFF -> books
                SourceStatus.LOGIN -> !rules
                else -> true
            }
        }
        selection = SourceFilter(statuses.firstOrNull { it.name == state?.getString(STATUS) }
            ?: SourceStatus.ALL, state?.getString(GROUP))
        fun update(next: SourceFilter) {
            if (selection == next) return
            selection = next
            render()
            onChanged()
        }
        statusButton.setOnClickListener { anchor ->
            popup = ModernActionPopup.show(anchor, statuses.map { status ->
                ModernActionPopup.Action(context.getString(status.label), status == selection.status) {
                    update(selection.copy(status = status))
                }
            }, popup)
        }
        groupButton.setOnClickListener { anchor ->
            val actions = buildList {
                add(ModernActionPopup.Action(context.getString(R.string.settings_reset_group), selection.group == null) {
                    update(selection.copy(group = null))
                })
                add(ModernActionPopup.Action(context.getString(R.string.group_manage), invoke = manageGroups))
                groups().forEach { group ->
                    add(ModernActionPopup.Action(group, selection.group == group) {
                        update(selection.copy(group = group))
                    })
                }
            }
            popup = ModernActionPopup.show(anchor, actions, popup)
        }
        addButton.setOnClickListener {
            popup = ModernActionPopup.showFromMenu(it,
                when {
                    rules -> R.menu.add_replace_rules
                    books -> R.menu.add_book_sources
                    else -> R.menu.add_rss_sources
                }, popup, onClick = onAdd)
        }
        render()
    }

    fun save(out: Bundle) {
        out.putString(STATUS, selection.status.name)
        out.putString(GROUP, selection.group)
    }

    private fun render() {
        statusButton.text = context.getString(selection.status.label) + " ▾"
        groupButton.text = (selection.group ?: context.getString(R.string.settings_reset_group)) + " ▾"
        statusButton.styleFilter(selection.status != SourceStatus.ALL)
        groupButton.styleFilter(selection.group != null)
        addButton.text = "＋ " + context.getString(R.string.settings_import_source)
        addButton.styleFilter(false)
        addButton.setTextColor(WindowStyle.accent(context))
    }

    private fun TextView.styleFilter(active: Boolean) {
        isSelected = active
        val radius = UiCorner.actionRadius(context)
        if (active) {
            val fill = WindowStyle.selectionFill(context)
            background = WindowStyle.filledBackground(fill, radius)
            setTextColor(WindowStyle.onFill(fill))
        } else {
            background = UiCorner.actionSelector(Color.TRANSPARENT, context.getCompatColor(R.color.background_menu), radius)
            setTextColor(context.primaryTextColor)
        }
    }

    override fun onDetachedFromWindow() {
        popup?.dismiss()
        popup = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val STATUS = "sourceFilterStatus"
        const val GROUP = "sourceFilterGroup"
    }
}
