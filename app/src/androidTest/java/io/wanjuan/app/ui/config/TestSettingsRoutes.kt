package io.wanjuan.app.ui.config

import android.content.Context
import android.content.Intent
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceCategory
import com.google.android.material.bottomnavigation.BottomNavigationView
import io.wanjuan.app.ui.main.MainActivity
import io.wanjuan.app.ui.main.my.MyFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.ai.AiSettingsTool
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.NavigationSettings
import io.wanjuan.app.service.WebService
import io.wanjuan.app.utils.defaultSharedPreferences
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestSettingsRoutes {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun numericThemeMigrationAndHiddenLandingPages() {
        val prefs = context.getSharedPreferences("navigation-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putInt(PreferKey.themeMode, 3)
            .putString(PreferKey.defaultHomePage, "rss").commit()
        try {
            assertEquals("3", NavigationSettings.theme(prefs))
            assertEquals("3", prefs.getString(PreferKey.themeMode, null))
            assertEquals("bookshelf", NavigationSettings.home(prefs))
            assertEquals(listOf("bookshelf", "explore", "my"), NavigationSettings.available(prefs))
            prefs.edit().putBoolean(PreferKey.showRss, true).commit()
            assertEquals("rss", NavigationSettings.home(prefs))
            assertTrue(NavigationSettings.canMerge(prefs))
            prefs.edit().putString(PreferKey.bottomBarLayoutMode, "sidebar").commit()
            assertFalse(NavigationSettings.canMerge(prefs))
            prefs.edit().putString(PreferKey.themeMode, "broken").commit()
            assertEquals("0", NavigationSettings.theme(prefs))
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun aiUsesTheAppDefaultsAndStringThemeStorage() = runBlocking {
        val prefs = context.defaultSharedPreferences
        val tools = AiSettingsTool.resolvedTools().associateBy { it.name }
        val current = NavigationSettings.theme(prefs)
        val settings = JSONObject(tools.getValue("get_app_settings").execute(null)).getJSONArray("items")
        val values = (0 until settings.length()).map { settings.getJSONObject(it) }
            .associate { it.getString("key") to it.get("value") }
        assertEquals(AppConfig.defaultHomePage, values[PreferKey.defaultHomePage])
        assertEquals(AppConfig.showDiscovery, values[PreferKey.showDiscovery])
        assertEquals(current.toInt(), values[PreferKey.themeMode])
        val set = tools.getValue("set_app_setting")
        val next = if (current == "1") "2" else "1"
        suspend fun write(value: String) {
            val result = set.execute(JSONObject().put("key", PreferKey.themeMode).put("value", value.toInt()))
            assertTrue(result, JSONObject(result).getBoolean("ok"))
            assertEquals(value, prefs.getString(PreferKey.themeMode, ""))
        }
        try { write(next) } finally { write(current) }
    }

    @Test fun searchIndexesSpeechAndBookDestinationsSeparately() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.findViewById<BottomNavigationView>(R.id.bottom_navigation_view).selectedItemId = R.id.menu_my_config
            }
            repeat(80) {
                var checked = false
                scenario.onActivity { activity ->
                    val host = activity.supportFragmentManager.fragments.filterIsInstance<MyFragment>().firstOrNull()
                    val fragment = host?.childFragmentManager?.fragments
                        ?.filterIsInstance<MyFragment.MyPreferenceFragment>()?.firstOrNull()
                    if (fragment?.view == null) return@onActivity
                    fun results(query: String, title: Int): List<Preference> {
                        assertTrue(fragment.filterMainPreferences(query))
                        val screen = fragment.preferenceScreen
                        val group = (0 until screen.preferenceCount).map { screen.getPreference(it) }
                            .filterIsInstance<PreferenceCategory>().single { it.title == context.getString(title) }
                        return (0 until group.preferenceCount).map { group.getPreference(it) }
                    }
                    val tts = results("TTS", R.string.settings_result)
                    assertTrue(tts.any { it.title == context.getString(R.string.speak_engine) && it.isSelectable })
                    assertTrue(tts.any { it.title == context.getString(R.string.sys_tts_config) })
                    val font = results("readerFont", R.string.settings_in_reader).single()
                    assertTrue(font.isSelectable)
                    assertTrue(font.summary.toString().contains(context.getString(R.string.settings_path_type)))
                    fragment.filterMainPreferences(null)
                    checked = true
                }
                if (checked) return
                Thread.sleep(60)
            }
            fail("Settings tab did not appear")
        }
    }

    @Test fun settingsPagesOpenAndSearchTargetsDoNotRunCommands() {
        val running = WebService.isRun
        val pages = mapOf(
            AppSettingsPage.MEDIA to PreferKey.ttsEngine,
            AppSettingsPage.NETWORK to PreferKey.webService,
            AppSettingsPage.LIBRARY to PreferKey.defaultHomePage,
            AppSettingsPage.THEME to PreferKey.themeMode,
            AppSettingsPage.DISCOVERY to PreferKey.mergeDiscoveryRss,
            AppSettingsPage.STORAGE to PreferKey.cleanCache,
            AppSettingsPage.RULES to "replaceManage",
            AppSettingsPage.SOURCE_TOOLS to PreferKey.checkSource,
            AppSettingsPage.GENERAL to "exit"
        )
        for ((page,key) in pages) {
            val intent = Intent(context, ConfigActivity::class.java)
                .putExtra("configTag", page.configTag)
                .putExtra(ConfigActivity.EXTRA_FOCUS_PREFERENCE, key)
            ActivityScenario.launch<ConfigActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentById(R.id.configFrameLayout)
                        as PreferenceFragmentCompat
                    val pref = fragment.findPreference<Preference>(key)
                    assertTrue(key, pref?.isVisible == true)
                    if (key == PreferKey.defaultHomePage) {
                        val home = pref as ListPreference
                        assertEquals(NavigationSettings.available(context.defaultSharedPreferences), home.entryValues.map { it.toString() })
                        assertEquals(context.getString(R.string.setting), home.entries.last().toString())
                    }
                    assertFalse(activity.isFinishing)
                    assertEquals(running, WebService.isRun)
                }
            }
        }
    }
}
