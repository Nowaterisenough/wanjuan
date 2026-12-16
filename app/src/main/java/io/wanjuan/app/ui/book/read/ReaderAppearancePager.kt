package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.widget.segmentSelection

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
    val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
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
        tabs.forEach { header.addView(it, LinearLayout.LayoutParams(tabWidth, Ui.dp(context, Ui.CONTROL_COMPACT))) }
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
        })
        setCurrentItem(initialTab, false)
        updateTabs(currentItem)
    }

    private fun updateTabs(position: Int) {
        header.segmentSelection.bind(header, position, null, Ui.rounded(context, colors.panelStrong, 9),
            colors.selectedTextColor, colors.secondaryTextColor)
        tabs.forEachIndexed { i, label ->
            label.setTypeface(Typeface.DEFAULT, if (i == position) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
