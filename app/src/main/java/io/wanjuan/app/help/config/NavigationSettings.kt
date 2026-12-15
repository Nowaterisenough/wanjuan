package io.wanjuan.app.help.config

import android.content.SharedPreferences
import io.wanjuan.app.constant.PreferKey

/** The stored identifiers also occur in backups and AI tool requests. */
internal object NavigationSettings {
    const val SHELF = "bookshelf"
    const val DISCOVERY = "explore"
    const val SUBSCRIPTIONS = "rss"
    const val SETTINGS = "my"

    fun visiblePages(discovery: Boolean, subscriptions: Boolean) = buildList {
        add(SHELF)
        if (discovery) add(DISCOVERY)
        if (subscriptions) add(SUBSCRIPTIONS)
        add(SETTINGS)
    }

    fun available(prefs: SharedPreferences) = visiblePages(
        prefs.getBoolean(PreferKey.showDiscovery, true),
        prefs.getBoolean(PreferKey.showRss, false)
    )

    fun home(prefs: SharedPreferences): String =
        prefs.getString(PreferKey.defaultHomePage, SHELF)?.takeIf { it in available(prefs) } ?: SHELF

    fun canMerge(prefs: SharedPreferences): Boolean =
        prefs.getString(PreferKey.bottomBarLayoutMode, "floating") != "sidebar" &&
            prefs.getBoolean(PreferKey.showDiscovery, true) && prefs.getBoolean(PreferKey.showRss, false)

    fun themeValue(value: Any?): String =
        value?.toString()?.toIntOrNull()?.takeIf { it in 0..3 }?.toString() ?: "0"

    // ListPreference requires a String. Earlier AI clients stored the numeric value as an Int.
    fun theme(prefs: SharedPreferences): String {
        val stored = prefs.all[PreferKey.themeMode]
        val mode = themeValue(stored)
        if (stored != null && stored != mode) prefs.edit().putString(PreferKey.themeMode, mode).apply()
        return mode
    }
}
