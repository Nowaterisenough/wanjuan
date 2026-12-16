package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui

/** Only the controls move. The tab strip and the reader navigation remain in place. */
internal class ReaderAppearancePager(
    context: Context,
    initialTab: Int,
    private val onSelected: (Int) -> Unit,
    private val build: (Int, LinearLayout) -> Unit
) : ViewPager(context) {
    private val colors = ReaderSheetStyle.textReader(context)
    private val labels = listOf("文字", "版式", "背景")
    private val tabWidth = Ui.dp(context, 56)
    private val markerWidth = Ui.dp(context, 18)
    private val marker = View(context).apply {
        background = Ui.rounded(context, colors.accentTextColor, 2)
    }
    val header = FrameLayout(context)
    private val tabs = labels.mapIndexed { i, name ->
        TextView(context).apply {
            text = name
            textSize = Ui.TEXT_TITLE.toFloat()
            includeFontPadding = false
            isFocusable = true
            gravity = Gravity.CENTER
            setOnClickListener { setCurrentItem(i, !AppConfig.isEInkMode) }
        }
    }

    init {
        isSaveEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        val row = LinearLayout(context)
        tabs.forEach { row.addView(it, LinearLayout.LayoutParams(tabWidth, -1)) }
        header.addView(row, FrameLayout.LayoutParams(-1, -1))
        header.addView(marker, FrameLayout.LayoutParams(markerWidth, Ui.dp(context, 3), Gravity.BOTTOM or Gravity.START))
        adapter = object : PagerAdapter() {
            override fun getCount() = labels.size
            override fun isViewFromObject(view: View, item: Any) = view === item
            override fun instantiateItem(container: ViewGroup, position: Int): Any {
                val controls = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(context, 18), 0, Ui.dp(context, 18), 0)
                }
                build(position, controls)
                val scroll = ScrollView(context).apply {
                    overScrollMode = OVER_SCROLL_NEVER
                    addView(controls)
                }
                container.addView(scroll)
                return scroll
            }
            override fun destroyItem(container: ViewGroup, position: Int, item: Any) {
                container.removeView(item as View)
            }
        }
        offscreenPageLimit = 2
        addOnPageChangeListener(object : SimpleOnPageChangeListener() {
            override fun onPageSelected(position: Int) {
                updateTabs(position)
                onSelected(position)
            }

            override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                moveIndicator(position + offset)
            }
        })
        setCurrentItem(initialTab, false)
        updateTabs(currentItem)
        moveIndicator(currentItem.toFloat())
    }

    private fun moveIndicator(position: Float) {
        val offset = tabWidth * position + (tabWidth - markerWidth) / 2f
        marker.translationX = if (layoutDirection == LAYOUT_DIRECTION_RTL) -offset else offset
    }

    private fun updateTabs(position: Int) {
        tabs.forEachIndexed { i, label ->
            label.isSelected = i == position
            label.setTextColor(if (i == position) colors.accentTextColor else colors.secondaryTextColor)
            label.setTypeface(Typeface.DEFAULT, if (i == position) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
