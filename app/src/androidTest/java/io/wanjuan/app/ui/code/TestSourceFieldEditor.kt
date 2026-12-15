package io.wanjuan.app.ui.code

import android.os.SystemClock
import android.widget.EditText
import android.widget.PopupMenu
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.rosemoe.sora.widget.CodeEditor
import io.wanjuan.app.R
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.ui.book.source.edit.BookSourceEditActivity
import io.wanjuan.app.ui.rss.source.edit.RssSourceEditActivity
import io.wanjuan.app.ui.widget.dialog.UrlOptionDialog
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestSourceFieldEditor {
    @Test fun bookFieldRestoresValueAndCursor() = roundTrip(BookSourceEditActivity::class.java, "bookSourceName")
    @Test fun rssFieldRestoresValueAndCursor() = roundTrip(RssSourceEditActivity::class.java, "sourceName")

    @Test fun urlOptionsReplaceOnlyTheSelectionAndKeepAllThreeScripts() {
        val guide = LocalConfig.all["ruleHelpVersion"] as? Int
        LocalConfig.edit().putInt("ruleHelpVersion", 1).apply()
        try {
            ActivityScenario.launch(BookSourceEditActivity::class.java).use { scenario ->
                fun url(activity: BookSourceEditActivity) = activity.findViewById<RecyclerView>(R.id.recycler_view)
                    .descendants.filterIsInstance<EditText>().firstOrNull { it.getTag(R.id.tag) == "bookSourceUrl" }
                await {
                    var ready = false
                    scenario.onActivity { ready = url(it) != null }
                    ready
                }
                scenario.onActivity { activity ->
                    val field = requireNotNull(url(activity))
                    val original = field.text.toString()
                    field.requestFocus()
                    field.setText("a,old/z")
                    field.setSelection(2, 5)
                    activity.onHelpActionSelect("urlOption")
                    val manager = activity.supportFragmentManager
                    manager.executePendingTransactions()
                    val dialog = manager.fragments.filterIsInstance<UrlOptionDialog>().single()
                    val form = dialog.requireView()
                    form.findViewById<EditText>(R.id.edit_js).setText("request")
                    form.findViewById<EditText>(R.id.edit_body_js).setText("response")
                    form.findViewById<EditText>(R.id.edit_web_js).setText("page")
                    val headers = form.findViewById<EditText>(R.id.edit_headers)
                    headers.setText("invalid")
                    form.findViewById<android.view.View>(R.id.tv_ok).performClick()
                    assertEquals("a,old/z", field.text.toString())
                    headers.setText("{}")
                    form.findViewById<android.view.View>(R.id.tv_ok).performClick()
                    val result = field.text.toString()
                    assertTrue(result.startsWith("a,{") && result.endsWith("}/z"))
                    val options = JSONObject(result.substring(2, result.length - 2))
                    assertEquals("request", options.getString("js"))
                    assertEquals("response", options.getString("bodyJs"))
                    assertEquals("page", options.getString("webJs"))
                    field.setText(original)
                }
            }
        } finally {
            LocalConfig.edit().apply {
                if (guide == null) remove("ruleHelpVersion") else putInt("ruleHelpVersion", guide)
            }.apply()
        }
    }

    private fun <T : BaseSourceEditActivity<*, *>> roundTrip(screen: Class<T>, key: String) {
        val ins = InstrumentationRegistry.getInstrumentation()
        val guide = LocalConfig.all["ruleHelpVersion"] as? Int
        LocalConfig.edit().putInt("ruleHelpVersion", 1).apply()
        val monitor = ins.addMonitor(CodeEditActivity::class.java.name, null, false)
        try {
            ActivityScenario.launch(screen).use { scenario ->
                fun field(activity: T) = activity.findViewById<RecyclerView>(R.id.recycler_view)
                    .descendants.filterIsInstance<EditText>().firstOrNull { it.getTag(R.id.tag) == key }
                await {
                    var ready = false
                    scenario.onActivity { ready = field(it) != null }
                    ready
                }
                var original = ""
                scenario.onActivity { activity ->
                    val input = requireNotNull(field(activity))
                    original = input.text.toString()
                    input.requestFocus()
                    input.setText("before")
                    input.setSelection(3)
                    val item = PopupMenu(activity, input).menu.add(0, R.id.menu_fullscreen_edit, 0, "Edit")
                    activity.onCompatOptionsItemSelected(item)
                }
                val editor = requireNotNull(ins.waitForMonitorWithTimeout(monitor, 8000) as? CodeEditActivity)
                assertEquals(key, editor.intent.getStringExtra("fieldKey"))
                await {
                    var ready = false
                    ins.runOnMainSync {
                        val code = editor.findViewById<CodeEditor>(R.id.editText)
                        ready = code.text.toString() == "before" && code.cursor.left == 3
                    }
                    ready
                }
                ins.runOnMainSync {
                    val code = editor.findViewById<CodeEditor>(R.id.editText)
                    code.setText("after")
                    code.setSelection(0, 2)
                    editor.onCompatOptionsItemSelected(PopupMenu(editor, code).menu.add(0, R.id.menu_save, 0, "Save"))
                }
                await {
                    var restored = false
                    scenario.onActivity {
                        val input = field(it)
                        restored = input != null && input.text.toString() == "after" && input.selectionStart == 2
                    }
                    restored
                }
                scenario.onActivity { field(it)?.setText(original) }
            }
        } finally {
            ins.removeMonitor(monitor)
            LocalConfig.edit().apply {
                if (guide == null) remove("ruleHelpVersion") else putInt("ruleHelpVersion", guide)
            }.apply()
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        fail("Timed out waiting for the source field or fullscreen editor")
    }
}
