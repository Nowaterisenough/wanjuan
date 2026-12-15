package io.wanjuan.app.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.applyUiBodyTypeface
import io.wanjuan.app.lib.theme.applyUiLabelStyle
import io.wanjuan.app.lib.theme.applyUiSectionTitleStyle
import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.setLayout

object SourceSelectDialog {

    fun <T> show(
        context: Context,
        title: CharSequence,
        items: List<T>,
        selectedKey: String?,
        displayName: (T) -> String,
        searchTexts: (T) -> List<String>,
        searchHint: String? = null,
        itemKey: (T) -> String,
        detail: (T) -> String? = { null },
        footerAction: Pair<String, () -> Unit>? = null,
        onSelect: (T) -> Unit
    ) {
        if (items.isEmpty()) return
        val dialog = AlertDialog.Builder(context).create()
        val allItems = items.toList()
        var filteredItems = allItems
        val recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        fun scrollToSelectedItem() {
            val selectedIndex = filteredItems.indexOfFirst { itemKey(it) == selectedKey }
            if (selectedIndex >= 0) recyclerView.scrollToPosition(selectedIndex)
        }
        val count = TextView(context).apply {
            setTextColor(context.getCompatColor(R.color.secondaryText))
            textSize = 13f
            text = allItems.size.toString()
        }
        val empty = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isVisible = false
            setPadding(0, 16.dpToPx(), 0, 6.dpToPx())
            addView(TextView(context).apply {
                setText(R.string.pick_empty)
                setTextColor(context.getCompatColor(R.color.secondaryText))
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
        }
        val adapter = object : RecyclerView.Adapter<SourceViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SourceViewHolder {
                return SourceViewHolder(SourceOptionView(parent.context))
            }

            override fun getItemCount(): Int = filteredItems.size

            override fun onBindViewHolder(holder: SourceViewHolder, position: Int) {
                val item = filteredItems[position]
                val selected = itemKey(item) == selectedKey
                holder.detail(detail(item))
                holder.bind(displayName(item), selected) {
                    dialog.dismiss()
                    onSelect(item)
                }
            }
        }
        val extra = footerAction?.let { (label, action) ->
            TextView(context).apply {
                text = label
                WindowStyle.action(this, WindowStyle.Action.LINK)
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
        }
        val searchView = SearchView(context).apply {
            queryHint = searchHint ?: context.getString(R.string.screen)
            setIconifiedByDefault(false)
            isIconified = false
            isSubmitButtonEnabled = false
            background = UiCorner.opaqueRounded(context.getCompatColor(R.color.background_menu), UiCorner.searchRadius(10f))
            findViewById<View>(androidx.appcompat.R.id.search_plate)?.background = null
            findViewById<EditText>(androidx.appcompat.R.id.search_src_text)?.apply {
                textSize = 15f
                setTextColor(context.getCompatColor(R.color.primaryText))
                setHintTextColor(context.getCompatColor(R.color.secondaryText))
            }
            setPadding(4.dpToPx(), 0, 4.dpToPx(), 0)
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean {
                    clearFocus()
                    return true
                }

                override fun onQueryTextChange(newText: String?): Boolean {
                    val key = newText.orEmpty().trim()
                    filteredItems = if (key.isBlank()) {
                        allItems
                    } else {
                        allItems.filter { item ->
                            searchTexts(item).any { text -> text.contains(key, true) }
                        }
                    }
                    adapter.notifyDataSetChanged()
                    extra?.isVisible = key.isEmpty()
                    empty.isVisible = filteredItems.isEmpty()
                    recyclerView.isVisible = filteredItems.isNotEmpty()
                    count.text = if (key.isEmpty()) allItems.size.toString() else
                        context.getString(R.string.pick_count, filteredItems.size, allItems.size)
                    if (key.isEmpty()) scrollToSelectedItem() else recyclerView.scrollToPosition(0)
                    return true
                }
            })
            setOnCloseListener {
                setQuery("", false)
                isIconified = false
                true
            }
        }
        searchView.applyUiBodyTypeface(context)
        empty.addView(TextView(context).apply {
            WindowStyle.action(this, WindowStyle.Action.LINK)
            setText(R.string.pick_clear)
            setOnClickListener { searchView.setQuery("", false) }
        })
        recyclerView.adapter = adapter
        val container = object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val available = MeasureSpec.getSize(heightMeasureSpec).takeIf { it > 0 } ?: 540.dpToPx()
                super.onMeasure(widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(available.coerceAtMost(540.dpToPx()), MeasureSpec.AT_MOST))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true
            setPadding(14.dpToPx(), 6.dpToPx(), 14.dpToPx(), 12.dpToPx())
        }
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 52.dpToPx()
            addView(TextView(context).apply {
                text = title
                applyUiSectionTitleStyle(context)
                setTypeface(typeface, Typeface.BOLD)
                textSize = 18f
                setPadding(3.dpToPx(), 8.dpToPx(), 8.dpToPx(), 8.dpToPx())
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(count)
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_close_x)
                imageTintList = ColorStateList.valueOf(context.getCompatColor(R.color.secondaryText))
                contentDescription = context.getString(R.string.close)
                background = UiCorner.actionSelector(Color.TRANSPARENT,
                    context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context))
                setOnClickListener { dialog.dismiss() }
            }, 44.dpToPx(), 44.dpToPx())
        }
        container.addView(header, -1, -2)
        container.addView(searchView, -1, 46.dpToPx())
        container.addView(recyclerView, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 10.dpToPx() })
        container.addView(empty, -1, -2)
        if (allItems.size > 6 && allItems.any { itemKey(it) == selectedKey }) {
            container.addView(TextView(context).apply {
                setText(R.string.pick_current)
                WindowStyle.action(this, WindowStyle.Action.LINK)
                setOnClickListener {
                    searchView.setQuery("", false)
                    searchView.clearFocus()
                    scrollToSelectedItem()
                }
            }, -1, -2)
        }
        if (extra != null) container.addView(extra, -1, -2)
        dialog.setView(container)
        dialog.setOnShowListener {
            container.requestFocus()
            searchView.clearFocus()
            scrollToSelectedItem()
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        dialog.window?.setBackgroundDrawable(context.dialogSurfaceBackground)
        dialog.setLayout(0.9f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private class SourceOptionView(context: Context) : LinearLayout(context) {
        private val accentColor = context.accentColor
        private val normalTextColor = context.primaryTextColor
        private val selectedBackground = UiCorner.actionSelector(
            ColorUtils.adjustAlpha(accentColor, 0.16f),
            ColorUtils.adjustAlpha(accentColor, 0.24f),
            UiCorner.actionRadius(context)
        )
        private val normalBackground = UiCorner.actionSelector(
            Color.TRANSPARENT,
            ContextCompat.getColor(context, R.color.background_menu),
            UiCorner.actionRadius(context)
        )

        val name = TextView(context).apply { applyUiLabelStyle(context); textSize = 15f }
        val description = TextView(context).apply {
            setTextColor(context.getCompatColor(R.color.secondaryText))
            textSize = 13f
        }
        private val check = ImageView(context).apply {
            setImageResource(R.drawable.ic_lucide_check)
            imageTintList = ColorStateList.valueOf(WindowStyle.accent(context))
        }

        init {
            layoutParams = RecyclerView.LayoutParams(-1, -2)
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 50.dpToPx()
            setPadding(12.dpToPx(), 9.dpToPx(), 12.dpToPx(), 9.dpToPx())
            isFocusable = true
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(name)
                addView(description)
            }, LayoutParams(0, -2, 1f))
            addView(check, LayoutParams(20.dpToPx(), 20.dpToPx()).apply { marginStart = 10.dpToPx() })
        }

        fun bindSelection(selected: Boolean) {
            isSelected = selected
            name.setTextColor(if (selected) WindowStyle.accent(context) else normalTextColor)
            check.isVisible = selected
            background = if (selected) selectedBackground else normalBackground
        }
    }

    private class SourceViewHolder(private val rowView: SourceOptionView) : RecyclerView.ViewHolder(rowView) {
        fun detail(value: String?) {
            rowView.description.isVisible = !value.isNullOrBlank()
            rowView.description.text = value
        }

        fun bind(title: CharSequence, selected: Boolean, onClick: () -> Unit) {
            rowView.name.text = title
            rowView.bindSelection(selected)
            rowView.setOnClickListener { onClick() }
        }
    }
}
