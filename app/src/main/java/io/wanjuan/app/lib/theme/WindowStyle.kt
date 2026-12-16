package io.wanjuan.app.lib.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.TextView
import androidx.annotation.LayoutRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.view.forEach
import androidx.core.widget.TextViewCompat
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.widget.TitleBar
import io.wanjuan.app.utils.ColorUtils as AppColorUtils
import io.wanjuan.app.utils.applyTopBarIconMetrics
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

/** Shared chrome for standard windows. Reader surfaces keep their own palette. */
internal object WindowStyle {
    enum class Action { PRIMARY, SECONDARY, LINK, REMOVE }

    fun accent(context: Context): Int =
        if (AppConfig.isEInkMode) context.primaryTextColor else context.accentColor

    fun selectionFill(context: Context): Int = if (AppConfig.isEInkMode) {
        context.getCompatColor(R.color.background_menu)
    } else AppColorUtils.stripAlpha(context.accentColor)

    fun onFill(fill: Int): Int = if (AppColorUtils.isColorLight(fill)) Color.BLACK else Color.WHITE

    fun selectionContent(context: Context): Int = onFill(selectionFill(context))

    fun filledBackground(fill: Int, radius: Float): StateListDrawable = Selector.shapeBuild()
        .setCornerRadius(radius.toInt())
        .setDefaultBgColor(fill)
        .setPressedBgColor(AppColorUtils.darkenColor(fill))
        .setDisabledBgColor(ColorUtils.setAlphaComponent(fill, 95))
        .create()

    private fun linkText(context: Context): Int {
        val surface = context.getCompatColor(R.color.background_card)
        val color = ColorUtils.setAlphaComponent(context.accentColor, 255)
        val ink = if (ColorUtils.calculateLuminance(surface) > .45) Color.BLACK else Color.WHITE
        for (i in 0..10) {
            val shade = ColorUtils.blendARGB(color, ink, i / 10f)
            if (ColorUtils.calculateContrast(shade, surface) >= 4.5) return shade
        }
        return ink
    }

    fun colorState(enabled: Int): ColorStateList = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(ColorUtils.setAlphaComponent(enabled, 95), enabled)
    )

    fun action(view: TextView, role: Action) = with(view) {
        val radius = UiCorner.actionRadius(context)
        val color = when {
            role == Action.PRIMARY -> selectionContent(context)
            AppConfig.isEInkMode -> context.primaryTextColor
            role == Action.REMOVE -> context.getCompatColor(R.color.action_remove)
            role == Action.SECONDARY -> context.getCompatColor(R.color.secondaryText)
            else -> linkText(context)
        }
        background = if (role == Action.PRIMARY) {
            filledBackground(selectionFill(context), radius)
        } else {
            UiCorner.actionSelector(Color.TRANSPARENT, ColorUtils.setAlphaComponent(color, 42), radius)
        }
        setTextColor(colorState(color))
        gravity = Gravity.CENTER
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.create(context.uiTypeface(), if (role == Action.PRIMARY) Typeface.BOLD else Typeface.NORMAL)
        minimumHeight = maxOf(minimumHeight, 42.dpToPx())
        val horizontal = if (role == Action.PRIMARY) 16 else 11
        setPadding(horizontal.dpToPx(), 8.dpToPx(), horizontal.dpToPx(), 8.dpToPx())
    }

    fun field(editor: EditText, code: Boolean = false) = with(editor) {
        if (AppConfig.isEInkMode) return@with
        val fill = context.getCompatColor(R.color.background_menu)
        val radius = UiCorner.actionRadius(context)
        val active = UiCorner.opaqueRoundedStroke(fill, radius, 1.dpToPx(), accent(context))
        val base = UiCorner.opaqueRounded(fill, radius)
        // ThemeEditText also tints through AppCompat. Clear both lists before replacing the underline.
        backgroundTintList = null
        if (this is AppCompatEditText) supportBackgroundTintList = null
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), active)
            addState(intArrayOf(), base)
        }
        setHintTextColor(context.getCompatColor(R.color.secondaryText))
        if (!code) {
            setTextColor(colorState(context.getCompatColor(R.color.primaryText)))
            typeface = context.uiTypeface()
            textSize = 15f
            minimumHeight = maxOf(minimumHeight, 46.dpToPx())
            setPaddingRelative(13.dpToPx(), 10.dpToPx(), 13.dpToPx(), 10.dpToPx())
        }
    }

    private fun toolbar(root: View) {
        val top = root.findViewById<View>(R.id.tool_bar) ?: return
        val bar = when (top) {
            is Toolbar -> top
            is TitleBar -> top.toolbar
            else -> return
        }
        val context = root.context
        val ink = context.getCompatColor(R.color.primaryText)
        if (!AppConfig.isEInkMode) top.setBackgroundColor(Color.TRANSPARENT)
        top.elevation = 0f
        bar.apply {
            elevation = 0f
            minimumHeight = 56.dpToPx()
            setTitleTextAppearance(context, R.style.WindowToolbarTitle)
            setSubtitleTextAppearance(context, R.style.WindowToolbarSubtitle)
            setTitleTextColor(ink)
            setSubtitleTextColor(context.getCompatColor(R.color.secondaryText))
            if (navigationIcon == null && title?.isNotEmpty() == true) {
                setContentInsetsRelative(18.dpToPx(), contentInsetEnd)
            }
            overflowIcon = AppCompatResources.getDrawable(context, R.drawable.ic_lucide_more_vertical)
            applyTopBarIconMetrics(ink)
            applyUiToolbarTypeface(root.context)
            post {
                for (index in 0 until childCount) {
                    val text = getChildAt(index) as? TextView ?: continue
                    if (text.text == title) text.setTypeface(root.context.titleTypeface(), Typeface.BOLD)
                }
            }
        }
    }

    fun dialog(root: View, @LayoutRes layout: Int) {
        toolbar(root)
        fun style(id: Int, role: Action) {
            val label = root.findViewById<View>(id) as? TextView ?: return
            action(label, role)
        }
        style(R.id.tv_ok, Action.PRIMARY)
        style(R.id.btn_ok, Action.PRIMARY)
        style(R.id.btn_positive, Action.PRIMARY)
        style(R.id.tv_cancel, Action.SECONDARY)
        style(R.id.btn_cancel, Action.SECONDARY)
        style(R.id.btn_negative, Action.SECONDARY)
        style(R.id.btn_delete, Action.REMOVE)
        style(R.id.tv_all_source, Action.LINK)
        style(R.id.tv_manage_rules, Action.LINK)
        if (layout == R.layout.dialog_add_to_bookshelf) style(R.id.tv_read, Action.LINK)
        val footerAction = when (layout) {
            R.layout.dialog_bookmark, R.layout.dialog_rss_favorite_config -> Action.REMOVE
            else -> Action.LINK
        }
        style(R.id.tv_footer_left, footerAction)
    }

    fun choiceRows(dialog: AlertDialog, style: (View) -> Unit = {}) {
        val list = dialog.listView ?: return
        fun bind(row: View) {
            style(row)
            if (row !is CheckedTextView) return
            val fill = selectionFill(row.context)
            val checked = intArrayOf(android.R.attr.state_checked)
            val states = arrayOf(checked, intArrayOf())
            val radius = UiCorner.actionRadius(row.context)
            row.background = StateListDrawable().apply {
                addState(checked, UiCorner.opaqueRounded(fill, radius))
                addState(intArrayOf(), UiCorner.opaqueRounded(Color.TRANSPARENT, radius))
            }
            row.setTextColor(ColorStateList(states, intArrayOf(onFill(fill), row.context.primaryTextColor)))
            val indicator = ColorStateList(states, intArrayOf(onFill(fill), row.context.secondaryTextColor))
            row.checkMarkTintList = indicator
            TextViewCompat.setCompoundDrawableTintList(row, indicator)
        }
        list.forEach(::bind)
        list.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View, child: View) = bind(child)
            override fun onChildViewRemoved(parent: View, child: View) = Unit
        })
    }

    fun alert(dialog: AlertDialog) = with(dialog) {
        val title = findViewById<TextView>(androidx.appcompat.R.id.alertTitle)
        title?.apply {
            applyUiTitleTypeface(context)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 18f
            setTextColor(context.getCompatColor(R.color.primaryText))
        }
        findViewById<TextView>(android.R.id.message)?.apply {
            applyUiMenuItemTypeface(context)
            textSize = 15f
            setLineSpacing(2.dpToPx().toFloat(), 1f)
            setTextColor(context.getCompatColor(R.color.primaryText))
        }
        getButton(AlertDialog.BUTTON_POSITIVE)?.let { action(it, Action.PRIMARY) }
        getButton(AlertDialog.BUTTON_NEGATIVE)?.let { action(it, Action.SECONDARY) }
        getButton(AlertDialog.BUTTON_NEUTRAL)?.let { action(it, Action.LINK) }
    }
}
