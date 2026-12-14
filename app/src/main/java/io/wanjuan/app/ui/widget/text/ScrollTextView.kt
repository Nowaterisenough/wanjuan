package io.wanjuan.app.ui.widget.text

import android.annotation.SuppressLint
import android.content.Context
import android.text.method.LinkMovementMethod
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

/**
 * 嵌套惯性滚动 TextView
 */
class ScrollTextView(context: Context, attrs: AttributeSet?) :
    AppCompatTextView(context, attrs) {

    // TextView can call onTextChanged and scrollTo from its constructor.
    private var scrolling: TextScrollController? = null

    init {
        scrolling = TextScrollController(this)
        movementMethod = LinkMovementMethod.getInstance()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        scrolling?.refreshBounds()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h != oldh || w != oldw) {
            scrolling?.refreshBounds()
        }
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

    fun refreshScrollBounds() {
        scrolling?.refreshBounds()
    }

    private fun canScroll() = (scrolling?.maxScrollY ?: 0) > 0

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
