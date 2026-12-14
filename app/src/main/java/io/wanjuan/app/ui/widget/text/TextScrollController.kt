package io.wanjuan.app.ui.widget.text

import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.OverScroller
import android.widget.TextView

/** Only handles vertical scrolling. Text selection, links and editing stay with the widget. */
internal class TextScrollController(private val view: TextView) : Runnable {
    var maxScrollY = 0
        private set
    private var handleIntercept = false
    private var keepTouch = true
    private val scroller = OverScroller(view.context)
    private val gestures = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            keepTouch = true
            return true
        }

        override fun onScroll(
            e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float
        ): Boolean {
            if (!handleIntercept) return false
            val y = view.scrollY + distanceY
            keepTouch = y >= 0 && y <= maxScrollY
            if (!keepTouch) view.parent?.requestDisallowInterceptTouchEvent(false)
            return true
        }

        override fun onFling(
            e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float
        ): Boolean {
            if (maxScrollY == 0) return false
            scroller.fling(0, view.scrollY, 0, -velocityY.toInt(), 0, 0, 0, maxScrollY)
            view.postOnAnimation(this@TextScrollController)
            return true
        }
    }).apply { setIsLongpressEnabled(false) }

    fun refreshBounds() {
        val layout = view.layout ?: return
        maxScrollY = (layout.height + view.totalPaddingTop + view.totalPaddingBottom -
            view.measuredHeight).coerceAtLeast(0)
        if (maxScrollY == 0) view.scrollTo(0, 0)
    }

    fun beforeDispatch(event: MotionEvent, scrollable: Boolean) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) stop()
        // Editors may overflow their measured height before reaching maxLines.
        handleIntercept = scrollable
        if (scrollable || maxScrollY > 0) gestures.onTouchEvent(event)
    }

    fun afterTouch() {
        if (handleIntercept && keepTouch) view.parent?.requestDisallowInterceptTouchEvent(true)
    }

    override fun run() {
        if (!scroller.computeScrollOffset()) return
        view.scrollTo(view.scrollX, scroller.currY.coerceAtMost(maxScrollY))
        if (!scroller.isFinished) view.postOnAnimation(this)
    }

    fun stop() {
        view.removeCallbacks(this)
        scroller.abortAnimation()
    }
}
