package io.wanjuan.app.ui.book.read

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.uiTypeface
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.utils.defaultSharedPreferences
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.postEvent

/** Shared by the first-read guide and the docked reader panel. Values match ReadView.click. */
internal class TouchAreaEditor(context: Context) : LinearLayout(context) {
    private val palette = ReaderSheetStyle.textReader(context)
    private val positions = context.getString(R.string.tap_positions).split(',')
    private val actions = linkedMapOf(
        0 to R.string.tap_menu, 2 to R.string.prev_page, 1 to R.string.next_page,
        4 to R.string.previous_chapter, 3 to R.string.next_chapter, 10 to R.string.chapter_list,
        5 to R.string.read_aloud_prev_paragraph, 6 to R.string.read_aloud_next_paragraph, 13 to R.string.tap_pause,
        7 to R.string.bookmark_add, 8 to R.string.edit_content, 11 to R.string.search_content,
        9 to R.string.tap_clean, 12 to R.string.tap_sync, -1 to R.string.non_action
    )
    private var zones = currentZones(context)
    private var custom = zones.takeUnless { it in presets } ?: savedCustom(context) ?: defaults
    private var previous: List<Int>? = null
    private var picking: Int? = null
    private var trial = false

    init {
        orientation = VERTICAL
        render()
    }

    fun handleBack(): Boolean {
        if (picking == null && !trial) return false
        picking = null
        trial = false
        render()
        return true
    }

    private fun applyLayout(next: List<Int>, remember: Boolean = true) {
        if (next != zones) {
            previous = zones.takeIf { remember }
            writeZones(context, next)
            zones = next
            if (next !in presets) custom = next
        }
        picking = null
        trial = false
        render()
    }

    private fun render() {
        removeAllViews()
        val index = picking
        if (index != null) {
            picker(index)
            return
        }
        val layouts = listOf(rightHand, leftHand, custom)
        val labels = listOf(R.string.tap_right, R.string.tap_left, R.string.tap_custom)
        ReaderUiStyle.segments(line(), labels.map { context.getString(it) },
            layouts.indexOf(zones).takeIf { it >= 0 } ?: 2) { applyLayout(layouts[it]) }
        val hint = hint(if (trial) R.string.tap_trial_hint else R.string.tap_hint)
        val buttons = mutableListOf<TextView>()
        for (r in 0..2) {
            val row = line()
            for (c in 0..2) {
                val i = r * 3 + c
                val action = zones[i]
                val title = context.getString(actions[action] ?: R.string.non_action)
                val description = positions[i] + " · " + title
                val zone = button(title, action == 0, 60) {
                    if (trial) {
                        hint.text = description
                        buttons.forEachIndexed { position, view -> view.isActivated = position == i }
                    } else {
                        picking = i
                        render()
                    }
                }
                zone.contentDescription = description
                buttons.add(zone)
                row.addView(zone, cell(c))
            }
        }
        val footer = line()
        footer.addView(button(context.getString(R.string.tap_restore), plain = true) { applyLayout(defaults) }, cell(0))
        footer.addView(button(context.getString(R.string.tap_undo), plain = true) {
            previous?.let { applyLayout(it, remember = false) }
        }.apply {
            isEnabled = previous != null
            if (!isEnabled) alpha = 0.45f
        }, cell(1))
        footer.addView(button(context.getString(if (trial) R.string.tap_trial_end else R.string.tap_trial), true) {
            trial = !trial
            render()
        }, cell(2, 1.6f))
    }

    private fun picker(index: Int) {
        val selected = zones[index]
        val onlyMenu = selected == 0 && zones.count { it == 0 } == 1
        val header = line()
        header.addView(TextView(context).apply {
            text = context.getString(R.string.tap_choose, positions[index])
            setTextColor(palette.textColor)
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
        }, LayoutParams(0, -2, 1f))
        header.addView(button(context.getString(R.string.cancel), plain = true) { handleBack() })
        if (onlyMenu) hint(R.string.tap_keep)
        actions.entries.chunked(3).forEach { group ->
            val row = line()
            group.forEachIndexed { column, (id, resource) ->
                row.addView(button(context.getString(resource), selected == id, 48) {
                    applyLayout(zones.toMutableList().apply { this[index] = id })
                }.apply {
                    if (onlyMenu && id != 0) {
                        isEnabled = false
                        alpha = 0.48f
                    }
                }, cell(column))
            }
        }
    }

    private fun line() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        this@TouchAreaEditor.addView(this, LayoutParams(-1, -2).apply { bottomMargin = 6.dpToPx() })
    }

    private fun cell(column: Int, weight: Float = 1f) = LayoutParams(0, -1, weight).apply {
        if (column < 2) marginEnd = 6.dpToPx()
    }

    private fun hint(label: Int) = TextView(context).apply {
        setText(label)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        setTextColor(palette.secondaryTextColor)
        textSize = 13f
        setPadding(3.dpToPx(), 3.dpToPx(), 3.dpToPx(), 9.dpToPx())
        this@TouchAreaEditor.addView(this, -1, -2)
    }

    private fun button(label: String, active: Boolean = false, height: Int = 44, plain: Boolean = false, click: () -> Unit) =
        TextView(context).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            isSelected = active
            isFocusable = true
            minHeight = height.dpToPx()
            setPadding(6.dpToPx(), 6.dpToPx(), 6.dpToPx(), 6.dpToPx())
            typeface = Typeface.create(context.uiTypeface(), if (active) Typeface.BOLD else Typeface.NORMAL)
            val activated = intArrayOf(android.R.attr.state_activated)
            val normalText = if (active) palette.selectedTextColor else palette.textColor
            setTextColor(ColorStateList(arrayOf(activated, intArrayOf()), intArrayOf(palette.selectedTextColor, normalText)))
            val radius = UiCorner.actionRadius(context)
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(activated, UiCorner.opaqueRoundedStroke(
                    palette.panelStrong, radius, 2.dpToPx(), palette.textColor))
                if (!active) addState(intArrayOf(android.R.attr.state_pressed), UiCorner.opaqueRounded(palette.stroke, radius))
                val fill = when {
                    active -> palette.panelStrong
                    plain -> Color.TRANSPARENT
                    else -> palette.panel
                }
                addState(intArrayOf(), UiCorner.opaqueRounded(fill, radius))
            }
            setOnClickListener { click() }
        }

    companion object {
        private val keys = listOf(PreferKey.clickActionTL, PreferKey.clickActionTC, PreferKey.clickActionTR,
            PreferKey.clickActionML, PreferKey.clickActionMC, PreferKey.clickActionMR,
            PreferKey.clickActionBL, PreferKey.clickActionBC, PreferKey.clickActionBR)
        private val defaults = listOf(2, 2, 1, 2, 0, 1, 2, 1, 1)
        private val rightHand = listOf(2, 1, 1, 2, 0, 1, 2, 1, 1)
        private val leftHand = listOf(1, 1, 2, 1, 0, 2, 1, 1, 2)

        private val presets = listOf(defaults, leftHand, rightHand, List(9) { 0 })
        private const val CUSTOM = "readerCustomTapZones"

        private fun currentZones(context: Context) = keys.mapIndexed { i, key ->
            context.defaultSharedPreferences.getInt(key, defaults[i])
        }

        private fun savedCustom(context: Context) =
            context.defaultSharedPreferences.getString(CUSTOM, null)?.split(',')
                ?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == keys.size && 0 in it }

        fun preset(context: Context) = presets.indexOf(currentZones(context))

        fun applyPreset(context: Context, index: Int) {
            presets.getOrNull(index)?.let { writeZones(context, it) }
        }

        private fun writeZones(context: Context, next: List<Int>) {
            val previous = currentZones(context)
            context.defaultSharedPreferences.edit {
                if (previous !in presets) putString(CUSTOM, previous.joinToString(","))
                keys.forEachIndexed { i, key -> if (previous[i] != next[i]) putInt(key, next[i]) }
            }
            postEvent(EventBus.UP_CONFIG, arrayListOf(12))
        }
    }
}
