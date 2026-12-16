package io.wanjuan.app.ui.book.info

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.core.view.isVisible
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.databinding.ActivityBookInfoBinding
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.R
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor

/** Reuse the book controls so cover editing, search and source callbacks have a single owner. */
internal class MangaDetailHeader(private val host: ActivityBookInfoBinding) {
    private val context = host.root.context
    private val leftColumn = host.scrollViewL?.getChildAt(0) as? LinearLayout
    private val container = leftColumn ?: host.llInfo
    private val compact = leftColumn != null && context.resources.configuration.screenHeightDp < 520
    private val original = container.children.filter { it !== host.llDetailContentPanel && it.isVisible }.toList()
    private val restore = mutableListOf<() -> Unit>()
    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(12.dpToPx(), (if (compact) 8 else 16).dpToPx(), 12.dpToPx(), 8.dpToPx())
        if (!AppConfig.isEInkMode) {
            val accent = context.accentColor
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                ColorUtils.setAlphaComponent(accent, 38), ColorUtils.setAlphaComponent(accent, 0)
            )).apply { cornerRadius = UiCorner.panelRadius(context) }
        }
    }
    private val credits = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
    private val status = LinearLayout(context).apply { gravity = Gravity.CENTER }

    init {
        original.forEach { it.isVisible = false }
        container.addView(header, 0, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val coverWidth = if (compact) (context.resources.configuration.screenHeightDp / 5).coerceIn(76, 100) else 156
        header.take(host.ivCoverC, LayoutParams(coverWidth.dpToPx(), (coverWidth * 4 / 3).dpToPx()))
        header.take(host.tvName, centered(if (compact) 8 else 14))
        host.tvName.apply {
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            textSize = if (compact) 20f else 23f
        }
        val byline = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(credits, centered(8))
        credits.addView(byline, WRAP_CONTENT, WRAP_CONTENT)
        byline.take(host.tvAuthor, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        byline.take(host.lbKind, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = 10.dpToPx() })
        byline.take(host.tvReadTime, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = 10.dpToPx() })
        val settings = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = UiCorner.rounded(context.getCompatColor(R.color.background_card), UiCorner.panelRadius(context))
        }
        header.addView(settings, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = (if (compact) 6 else 14).dpToPx()
        })
        settings.addSetting(host.tvGroup, host.tvChangeGroup)
        settings.addView(View(context).apply { setBackgroundResource(R.color.ui_hairline) }, 1, 34.dpToPx())
        settings.addSetting(host.tvOrigin, host.tvChangeSource)
        header.addView(status, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = (if (compact) 8 else 14).dpToPx()
        })
        status.take(host.tvLasted, LayoutParams(0, WRAP_CONTENT, 1f))
        status.take(host.tvToc, LayoutParams(0, WRAP_CONTENT, 1f))
        host.tvLasted.gravity = Gravity.CENTER
        host.tvToc.gravity = Gravity.CENTER
        host.tvToc.setTextColor(context.accentColor)
        status.take(host.tvTocView, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }

    private fun LinearLayout.addSetting(value: TextView, action: TextView) {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(6.dpToPx(), 7.dpToPx(), 6.dpToPx(), 3.dpToPx())
            setOnClickListener { action.performClick() }
        }
        addView(column, LayoutParams(0, WRAP_CONTENT, 1f))
        column.take(value, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        value.gravity = Gravity.CENTER
        column.take(action, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        action.gravity = Gravity.CENTER
    }

    private fun centered(top: Int) = LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        topMargin = top.dpToPx()
    }

    private fun ViewGroup.take(child: View, params: ViewGroup.LayoutParams) {
        val parent = child.parent as ViewGroup
        val index = parent.indexOfChild(child)
        val originalParams = child.layoutParams
        val minHeight = child.minimumHeight
        val visible = child.visibility
        if (child is TextView) {
            val gravity = child.gravity
            val colors = child.textColors
            val size = child.textSize
            val face = child.typeface
            restore.add {
                child.gravity = gravity
                child.setTextColor(colors)
                child.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
                child.typeface = face
            }
        }
        parent.removeView(child)
        addView(child, params)
        restore.add {
            removeView(child)
            child.minimumHeight = minHeight
            child.visibility = visible
            parent.addView(child, index, originalParams)
        }
    }

    fun bind(book: Book) {
        host.tvAuthor.text = book.getRealAuthor()
        host.tvAuthor.isVisible = host.tvAuthor.text.isNotBlank()
        host.tvLasted.isVisible = !book.latestChapterTitle.isNullOrBlank()
        host.tvToc.isVisible = host.llToc.isVisible
        host.tvTocView.isVisible = host.tvToc.isVisible
        status.isVisible = host.tvLasted.isVisible || host.tvToc.isVisible
    }

    fun detach() {
        restore.asReversed().forEach { it() }
        container.removeView(header)
        original.forEach { it.isVisible = true }
    }
}
