package io.wanjuan.app.ui.widget.text

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatMultiAutoCompleteTextView

/**
 * 嵌套惯性滚动 MultiAutoCompleteTextView
 */
open class ScrollMultiAutoCompleteTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatMultiAutoCompleteTextView(context, attrs) {

    // TextView can call onTextChanged and scrollTo from its constructor.
    private var scrolling: TextScrollController? = null

    init {
        scrolling = TextScrollController(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            isLocalePreferredLineHeightForMinimumUsed = false
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        scrolling?.refreshBounds()
    }

    override fun onTextChanged(
        text: CharSequence,
        start: Int,
        lengthBefore: Int,
        lengthAfter: Int
    ) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        scrolling?.refreshBounds()
    }

    private fun canScroll() = lineCount > maxLines

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        scrolling?.beforeDispatch(event, canScroll())
        return super.dispatchTouchEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val result = super.onTouchEvent(event)
        scrolling?.afterTouch()
        return result
    }

    override fun scrollTo(x: Int, y: Int) {
        super.scrollTo(x, y.coerceAtMost(scrolling?.maxScrollY ?: 0))
    }

    override fun onDetachedFromWindow() {
        scrolling?.stop()
        super.onDetachedFromWindow()
    }
}
