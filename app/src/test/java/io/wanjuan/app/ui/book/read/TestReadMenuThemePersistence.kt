package io.wanjuan.app.ui.book.read

import io.wanjuan.app.utils.GSON
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class TestReadMenuThemePersistence {
    private fun theme() = ReadMenuThemeSuite.fromPreset("测试主题", ReadMenuThemePreset.defaultPresets().single())

    @Test
    fun pageContentAndColorsSurviveRoundTripAndLegacyThemesRemainReadable() {
        val controls = ReadMenuThemeSuite.PageInfo(1, 3, 4, 0, 6, 8, 0x123456, -1)
        val full = theme().copy(pageInfo = controls, underlineMode = 2, textAccent = 0x112233)
        val restored = ReadMenuThemeSuiteStore.decode(GSON.toJson(listOf(full))).single()
        assertEquals(full, restored)
        assertFalse(restored.matches(full.copy(underlineMode = 1)))
        assertFalse(restored.matches(full.copy(pageInfo = controls.copy(headerMiddle = 0))))
        val legacy = full.copy(pageInfo = null, underlineMode = null, textAccent = null)
        assertTrue(legacy.matches(full))
    }

    @Test
    fun serializedThemeRetainsTheDefaultFontAndIndependentWeight() {
        val original = theme().copy(textFont = "/fonts/imported.ttf", textWeight = 75)
        val json = GSON.toJson(listOf(original))
        assertTrue(json.contains("\"textFont\""))
        assertTrue(json.contains("\"name\""))
        assertEquals(original, ReadMenuThemeSuiteStore.decode(json).single())
    }

    @Test
    fun incompatibleRecordsDoNotPreventValidThemesFromLoading() {
        val good = GSON.toJson(theme())
        val json = "[null,{}, {\"a\":\"old obfuscated theme\"}, $good]"
        assertEquals(listOf(theme().copy(createdAt = ReadMenuThemeSuiteStore.decode(json).single().createdAt)), ReadMenuThemeSuiteStore.decode(json))
    }

    @Test
    fun incompleteOrBrokenThemesCannotOverwriteTheReaderConfiguration() {
        assertTrue(ReadMenuThemeSuiteStore.decode("{broken").isEmpty())
        assertTrue(ReadMenuThemeSuiteStore.decode("[{\"name\":\"bad\",\"bgValue\":\"#FFFFFF\"}]").isEmpty())
    }

    @Test
    fun indentationSurvivesThemeExportAndChangesThemeMatching() {
        val default = theme()
        for (indent in listOf("", "　", "　　　　")) {
            val custom = default.copy(paragraphIndent = indent)
            val restored = ReadMenuThemeSuiteStore.decode(GSON.toJson(listOf(custom))).single()
            assertEquals(indent, restored.paragraphIndent)
            assertTrue(custom.matches(restored))
            assertFalse(default.matches(restored))
        }
    }

    @Test
    fun olderThemesKeepTwoSpacesWhileZeroSpacesRemainDistinct() {
        val default = theme()
        val oldJson = JsonParser.parseString(GSON.toJson(default)).asJsonObject.apply {
            remove("paragraphIndent")
        }
        val restored = ReadMenuThemeSuiteStore.decode("[$oldJson]").single()
        assertTrue(restored.matches(default))
        assertFalse(restored.matches(default.copy(paragraphIndent = "")))
    }
}
