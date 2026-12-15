package io.wanjuan.app.ui.config

import androidx.annotation.StringRes
import androidx.annotation.XmlRes
import io.wanjuan.app.R

/** The home screen and search index use the same destinations. */
enum class AppSettingsPage(
    val key: String,
    val configTag: String,
    @XmlRes val resource: Int,
    @StringRes val title: Int,
    val parentKey: String? = null
) {
    READER("read_setting", ConfigTag.READ_CONFIG, R.xml.pref_config_read, R.string.settings_reader),
    THEME("theme_setting", ConfigTag.THEME_CONFIG, R.xml.pref_config_theme, R.string.settings_interface),
    COVER("coverConfig", ConfigTag.COVER_CONFIG, R.xml.pref_config_cover, R.string.cover_config, "theme_setting"),
    LIBRARY("library_setting", ConfigTag.LIBRARY_CONFIG, R.xml.pref_config_library, R.string.settings_library),
    DISCOVERY("discoverySubscriptionSettings", ConfigTag.DISCOVERY_SUBSCRIPTION_CONFIG,
        R.xml.pref_config_discovery_subscription, R.string.discovery_subscription_settings_title, "theme_setting"),
    MEDIA("media_setting", ConfigTag.MEDIA_CONFIG, R.xml.pref_config_media, R.string.settings_media),
    RULES("rules_setting", ConfigTag.RULES_CONFIG, R.xml.pref_config_rules, R.string.settings_rules),
    STORAGE("storage_setting", ConfigTag.STORAGE_CONFIG, R.xml.pref_config_storage, R.string.settings_storage),
    SOURCE_TOOLS("source_tools", ConfigTag.SOURCE_TOOLS_CONFIG,
        R.xml.pref_config_source_tools, R.string.settings_source_tools, "bookSourceManage"),
    SYNC("sync_setting", ConfigTag.SYNC_CONFIG, R.xml.pref_config_sync, R.string.sync_settings_title),
    AI("ai_setting", ConfigTag.AI_CONFIG, R.xml.pref_config_ai, R.string.ai_setting),
    GENERAL("setting", ConfigTag.OTHER_CONFIG, R.xml.pref_config_other, R.string.settings_general),
    NETWORK("network_setting", ConfigTag.NETWORK_CONFIG, R.xml.pref_config_network, R.string.settings_network)
}
