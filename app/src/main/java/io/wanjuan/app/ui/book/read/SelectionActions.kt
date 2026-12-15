package io.wanjuan.app.ui.book.read

import android.content.Context
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.getPrefStringSet

/** The selection toolbar and its editor must interpret old preferences in exactly the same way. */
internal enum class SelectionAction(val key: String, val menuId: Int, val label: Int) {
    REPLACE("replace", R.id.menu_replace, R.string.replace),
    COPY("copy", R.id.menu_copy, android.R.string.copy),
    BOOKMARK("bookmark", R.id.menu_bookmark, R.string.bookmark),
    ALOUD("aloud", R.id.menu_aloud, R.string.read_aloud),
    DICT("dict", R.id.menu_dict, R.string.dict),
    AI("ask_ai", R.id.menu_ask_ai, R.string.ask_ai)
}

internal data class SelectionActions(
    val enabled: Set<SelectionAction> = SelectionAction.entries.toSet(),
    val automatic: SelectionAction? = null
) {
    val canSave get() = enabled.isNotEmpty()

    fun toggle(action: SelectionAction): SelectionActions = if (action in enabled) {
        copy(enabled = enabled - action, automatic = automatic?.takeUnless { it == action })
    } else copy(enabled = enabled + action)

    fun openWith(action: SelectionAction?): SelectionActions =
        if (action == null) copy(automatic = null)
        else copy(enabled = enabled + action, automatic = action)

    companion object {
        fun load(context: Context): SelectionActions {
            val keys = context.getPrefStringSet(PreferKey.contentSelectActions, null)
            val quick = SelectionAction.entries.filterTo(linkedSetOf()) {
                keys == null || it.key in keys
            }.ifEmpty { setOf(SelectionAction.COPY) }
            val defaultKey = context.getPrefString(PreferKey.contentSelectDefaultOpen, "")
            val automatic = quick.firstOrNull {
                it.key == defaultKey && (it == SelectionAction.DICT || it == SelectionAction.AI)
            }
            return SelectionActions(quick, automatic)
        }
    }
}
