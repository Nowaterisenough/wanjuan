package io.wanjuan.app.ui.config

import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.LauncherIconHelp
import io.wanjuan.app.help.config.ThemeConfig
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.startActivity

class ThemeConfigFragment : SettingsPreferenceFragment(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_config_theme)
        if (Build.VERSION.SDK_INT < 26) {
            preferenceScreen.removePreferenceRecursively(PreferKey.launcherIcon)
        }
        findPreference<Preference>(PreferKey.themeMode)?.setOnPreferenceChangeListener { _, _ ->
            view?.post { context?.let(ThemeConfig::applyDayNight) }
            true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.setEdgeEffectColor(primaryColor)
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            PreferKey.launcherIcon -> LauncherIconHelp.changeIcon(getPrefString(key))
            PreferKey.mainTransparentStatusBar -> postEvent(EventBus.RECREATE, "")
        }
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        when (preference.key) {
            "theme_manage" -> startActivity<ThemeManageActivity>()
            "navigation_bar_manage" -> startActivity<NavigationBarManageActivity>()
            else -> {
                val page = AppSettingsPage.entries.firstOrNull {
                    it.parentKey == AppSettingsPage.THEME.key && it.key == preference.key
                } ?: return super.onPreferenceTreeClick(preference)
                startActivity<ConfigActivity> { putExtra("configTag", page.configTag) }
            }
        }
        return true
    }
}
