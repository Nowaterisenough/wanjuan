package io.wanjuan.app.ui.main.rss

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.data.dao.SubscriptionHeadline
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.utils.dpToPx

internal data class SubscriptionRow(val source: RssSource, val headlines: List<SubscriptionHeadline>)

internal class SubscriptionAdapter(
    private val openSource: (RssSource) -> Unit,
    private val openArticle: (RssSource, SubscriptionHeadline) -> Unit,
    private val toggle: (RssSource) -> Unit
) : ListAdapter<SubscriptionRow, SubscriptionAdapter.Holder>(Diff) {
    private object Diff : DiffUtil.ItemCallback<SubscriptionRow>() {
        override fun areItemsTheSame(old: SubscriptionRow, new: SubscriptionRow) =
            old.source.sourceUrl == new.source.sourceUrl
        override fun areContentsTheSame(old: SubscriptionRow, new: SubscriptionRow) =
            old.source.sourceName == new.source.sourceName && old.source.enabled == new.source.enabled &&
                old.headlines == new.headlines && old.source == new.source
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(-1, -2)
            setPadding(0, 10.dpToPx(), 0, 12.dpToPx())
        })

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val body: LinearLayout) : RecyclerView.ViewHolder(body) {
        private val context = body.context
        private val name = label(19).apply { typeface = Typeface.DEFAULT_BOLD }
        private val action = label(15).apply {
            gravity = Gravity.CENTER
            setPadding(18.dpToPx(), 0, 18.dpToPx(), 0)
            GlassStyle.pressFeedback(this)
        }
        private val lines = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        init {
            val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(name, LayoutParams(0, 52.dpToPx(), 1f))
            head.addView(action, LayoutParams(-2, 44.dpToPx()))
            body.addView(head)
            body.addView(lines)
        }

        private fun label(size: Int) = TextView(context).apply {
            textSize = size.toFloat()
            setTextColor(context.primaryTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }

        fun bind(row: SubscriptionRow) {
            val source = row.source
            name.text = source.sourceName
            name.setOnClickListener { if (source.enabled) openSource(source) else toggle(source) }
            val check = if (source.enabled) {
                AppCompatResources.getDrawable(context, R.drawable.ic_check)?.mutate()?.apply {
                    setTint(WindowStyle.accent(context))
                    setBounds(0, 0, 16.dpToPx(), 16.dpToPx())
                }
            } else null
            action.setCompoundDrawablesRelative(check, null, null, null)
            action.compoundDrawablePadding = 6.dpToPx()
            action.setText(if (source.enabled) R.string.shelf_subscribed else R.string.rss)
            val fill = if (source.enabled) context.getColor(R.color.reader_soft_action) else WindowStyle.accent(context)
            action.background = WindowStyle.filledBackground(fill, 23f.dpToPx())
            action.setTextColor(if (source.enabled) WindowStyle.accent(context) else WindowStyle.onFill(fill))
            action.setOnClickListener { toggle(source) }
            lines.removeAllViews()
            if (!source.enabled) return
            if (row.headlines.isEmpty()) {
                addLine(context.getString(R.string.open_subscription)) { openSource(source) }
            } else row.headlines.forEach { headline ->
                addLine(headline.title) { openArticle(source, headline) }
            }
        }

        private fun addLine(title: String, onClick: () -> Unit) {
            val link = label(16).apply {
                text = title
                val icon = AppCompatResources.getDrawable(context, R.drawable.ic_lucide_chevron_right)?.mutate()
                icon?.setTint(context.secondaryTextColor)
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null)
                setOnClickListener { onClick() }
            }
            lines.addView(link, LayoutParams(-1, 55.dpToPx()))
            lines.addView(android.view.View(context).apply { setBackgroundResource(R.color.ui_hairline) }, LayoutParams(-1, 1))
        }
    }
}
