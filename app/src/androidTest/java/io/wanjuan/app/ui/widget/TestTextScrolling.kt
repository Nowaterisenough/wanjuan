package io.wanjuan.app.ui.widget

import android.text.method.LinkMovementMethod
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.R
import io.wanjuan.app.ui.widget.code.CodeView
import io.wanjuan.app.ui.widget.text.ScrollTextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestTextScrolling {
    @Test
    fun scrollBoundsFollowContentWithoutLosingLinksOrEditing() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            val context = ContextThemeWrapper(ins.targetContext, R.style.AppTheme_Light)
            val intro = ScrollTextView(context, null)
            val editor = CodeView(context)
            listOf(intro, editor).forEach { view ->
                view.layoutParams = ViewGroup.LayoutParams(500, 300)
                fun layout(text: String) {
                    view.text = text
                    view.measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, 500, 300)
                }
                layout("滚动内容\n".repeat(60))
                view.scrollTo(0, 100000)
                assertTrue(view.scrollY in 1..99999)
                layout("短文本")
                assertEquals(0, view.scrollY)
            }
            assertTrue(intro.movementMethod is LinkMovementMethod)
            editor.editableText.append("编辑")
            assertEquals("短文本编辑", editor.text.toString())
        }
    }
}
