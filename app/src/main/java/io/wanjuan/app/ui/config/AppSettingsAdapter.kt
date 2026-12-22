package io.wanjuan.app.ui.config

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.GridLayoutManager
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.prefs.Preference as AppPreference
import io.wanjuan.app.lib.prefs.PreferenceItemStyle
import io.wanjuan.app.lib.prefs.SwitchPreference
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor

@SuppressLint("RestrictedApi")
internal class AppSettingsAdapter(screen: PreferenceScreen, private val home: Boolean = false) : PreferenceGroupAdapter(screen.apply { prepareSettingsLayout() }) {
    private val context = screen.context
    private val ink = context.primaryTextColor
    private val iconTint = ColorUtils.setAlphaComponent(ink, 184)
    private val shortcutSurface = WindowStyle.selectionFill(context)
    private val shortcutTones = mapOf(
        "rssSourceManage" to 0xff995320.toInt(),
        "bookmark" to 0xffad4533.toInt(),
        "readRecord" to 0xff375f82.toInt()
    )

    fun spans(columns: Int) = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int =
            if (getItem(position)?.layoutResource == R.layout.item_settings_shortcut) 1 else columns
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
        super.onBindViewHolder(holder, position)
        val option = getItem(position) ?: return
        holder.isDividerAllowedAbove = false
        holder.isDividerAllowedBelow = false
        when (option.layoutResource) {
            R.layout.item_settings_shortcut -> {
                val icon = holder.findViewById(android.R.id.icon) as ImageView
                val tone = if (AppConfig.isEInkMode) ink
                    else shortcutTones[option.key] ?: shortcutSurface
                val card = ContextCompat.getColor(context, R.color.background_card)
                val tint = ColorUtils.blendARGB(card, tone, .15f)
                icon.setColorFilter(if (ColorUtils.calculateContrast(tone, tint) >= 3) tone else ink)
                icon.background = GlassStyle.surface(context, 16, tint)
                GlassStyle.pressFeedback(holder.itemView)
            }
            R.layout.item_settings_option -> bindOption(holder, option)
        }
    }

    private fun bindOption(holder: PreferenceViewHolder, option: Preference) {
        val isMatch = option is SettingsMatch
        if (isMatch) {
            AppPreference.bindView<View>(
                context, holder, option.icon, option.title, option.summary
            )
            PreferenceItemStyle.apply(option, holder)
        }
        (holder.findViewById(R.id.preference_icon) as ImageView).apply {
            setColorFilter(if (home) WindowStyle.accent(context) else iconTint)
            if (home && drawable != null) {
                val inset = 6.dpToPx()
                layoutParams = layoutParams.apply { width = 32.dpToPx(); height = width }
                setPadding(inset, inset, inset, inset)
                background = UiCorner.opaqueRounded(ColorUtils.blendARGB(ContextCompat.getColor(context, R.color.background_card), shortcutSurface, .10f), UiCorner.scaledDp(10f))
            }
        }
        (holder.findViewById(R.id.preference_title) as TextView).setTextColor(ink)
        (holder.findViewById(R.id.preference_desc) as TextView).apply {
            setTextColor(context.secondaryTextColor)
            isVisible = if (home) isMatch || (option is SwitchPreference && option.isChecked)
                else !option.summary.isNullOrEmpty()
        }
        (holder.findViewById(R.id.option_hint) as TextView).apply {
            val hint = when (option.key) {
                "read_setting" -> R.string.settings_read_hint
                "theme_setting" -> R.string.settings_look_hint
                "setting" -> R.string.settings_preferences_hint
                "library_setting" -> R.string.settings_home_library
                "storage_setting" -> R.string.settings_home_storage
                "media_setting" -> R.string.settings_home_media
                "rules_setting" -> R.string.settings_home_rules
                "network_setting" -> R.string.settings_home_network
                else -> 0
            }
            isVisible = !home && hint != 0 && resources.configuration.screenWidthDp >= 360 &&
                resources.configuration.fontScale <= 1.15f
            if (isVisible) setText(hint)
        }
        holder.findViewById(R.id.option_arrow)?.isVisible =
            option.isSelectable && option !is SwitchPreference && option.key != "exit"
        (holder.findViewById(R.id.text_view) as? TextView)?.apply {
            maxWidth = resources.displayMetrics.widthPixels / 3
            textSize = 13f
        }
    }
}

private fun PreferenceGroup.prepareSettingsLayout() {
    for (index in 0 until preferenceCount) {
        val option = getPreference(index)
        when (option.layoutResource) {
            R.layout.view_preference -> option.layoutResource = R.layout.item_settings_option
            R.layout.view_preference_category -> option.layoutResource = R.layout.item_settings_heading
        }
        if (option is PreferenceGroup) option.prepareSettingsLayout()
    }
}

/** Search rows share the regular setting layout but carry no persistent preference value. */
internal class SettingsMatch(context: Context) : Preference(context) {
    init {
        isPersistent = false
        layoutResource = R.layout.item_settings_option
    }
}
