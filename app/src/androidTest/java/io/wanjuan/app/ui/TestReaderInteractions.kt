package io.wanjuan.app.ui

import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.ui.book.read.config.PageKeyDialog
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.widget.SourceSelectDialog
import io.wanjuan.app.ui.widget.text.AccentBgTextView
import io.wanjuan.app.utils.getPrefString
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestReaderInteractions {
    private fun screenshot(name: String) {
        val device = InstrumentationRegistry.getInstrumentation()
        device.waitForIdleSync()
        val bitmap = device.uiAutomation.takeScreenshot()
        try {
            File(device.targetContext.externalCacheDir, "$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { bitmap.recycle() }
    }

    @Test fun keysDoNotRepeatOrConflictAndCancelLeavesBindingsAlone() {
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val before = activity.getPrefString(PreferKey.prevKeys)
                val dialog = PageKeyDialog(activity)
                dialog.show()
                val prev = dialog.findViewById<EditText>(R.id.et_prev)!!
                val next = dialog.findViewById<EditText>(R.id.et_next)!!
                val save = dialog.findViewById<View>(R.id.tv_ok)!!
                prev.setText("")
                next.setText("")
                prev.requestFocus()
                repeat(2) { dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)) }
                assertEquals("24", prev.text.toString())
                next.setText("25， 24")
                assertFalse(save.isEnabled)
                next.setText("bad")
                assertFalse(save.isEnabled)
                next.setText("25, 93")
                assertTrue(save.isEnabled)
                dialog.findViewById<View>(R.id.tv_reset)!!.performClick()
                assertTrue(prev.text.isEmpty() && next.text.isEmpty())
                dialog.findViewById<View>(R.id.tv_cancel)!!.performClick()
                assertEquals(before, activity.getPrefString(PreferKey.prevKeys))
            }
        }
    }

    @Test fun emptyFilterCanBeClearedAndSubtitleCanSelectByStableKey() {
        var selected: Int? = null
        ActivityScenario.launch(TxtTocRuleActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                SourceSelectDialog.show(activity, activity.getString(R.string.book_source), (1..40).toList(), "36",
                    displayName = { "示例书源 $it" }, searchTexts = { listOf("示例书源 $it", "分组 $it") },
                    itemKey = { it.toString() }, detail = { "分组 $it" }
                ) { selected = it }
            }
            val search = onView(withId(androidx.appcompat.R.id.search_src_text)).inRoot(isDialog())
            for (label in listOf("示例书源 36", "分组 36")) {
                onView(withText(label)).inRoot(isDialog()).check(matches(isDisplayed()))
                    .check { view, _ ->
                        val reference = AccentBgTextView(view.context)
                        assertEquals(reference.currentTextColor, (view as TextView).currentTextColor)
                    }
            }
            screenshot("source-list")
            search.perform(replaceText("nonexistent"), closeSoftKeyboard())
            onView(withText(R.string.pick_empty)).inRoot(isDialog()).check(matches(isDisplayed()))
            screenshot("source-empty")
            onView(withText(R.string.pick_clear)).inRoot(isDialog()).perform(click())
            assertNull(selected)
            search.perform(replaceText("分组 29"), closeSoftKeyboard())
            onView(withText("示例书源 29")).inRoot(isDialog()).perform(click())
            assertEquals(29, selected)
        }
    }
}
