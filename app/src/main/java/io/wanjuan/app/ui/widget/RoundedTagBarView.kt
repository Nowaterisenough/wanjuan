package io.wanjuan.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.utils.dpToPx

class RoundedTagBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    data class Item(
        val text: CharSequence,
        val alpha: Float = 1f,
        val showFullText: Boolean = false
    )

    private val layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
    private val adapter = TagAdapter()
    private val recyclerView = RecyclerView(context).apply {
        layoutManager = this@RoundedTagBarView.layoutManager
        adapter = this@RoundedTagBarView.adapter
        overScrollMode = OVER_SCROLL_NEVER
        itemAnimator = null
        clipToPadding = false
        isHorizontalScrollBarEnabled = false
        val verticalPadding = resources.getDimensionPixelSize(R.dimen.bookshelf_tag_recycler_padding_vertical)
        setPadding(0, verticalPadding, 0, verticalPadding)
    }
    private var items = emptyList<Item>()
    private var selectedIndex = RecyclerView.NO_POSITION
    private var underline = false
    private var pills = false
    private val selection = SegmentSelection()
    private val selectedText = WindowStyle.selectionContent(context)
    private val activeText get() = if (underline) context.accentColor else selectedText
    private val normalText = ContextCompat.getColor(context, R.color.primaryText)
    private val card = UiCorner.opaqueRounded(
        WindowStyle.selectionFill(context), UiCorner.actionRadius(context)
    )
    private val line by lazy { marker() }
    private var onTagClick: ((Int) -> Unit)? = null
    private var onTagLongClick: ((Int) -> Boolean)? = null

    init {
        clipToOutline = true
        background = UiCorner.opaqueRounded(
            ContextCompat.getColor(context, R.color.background_menu),
            UiCorner.panelRadius(context)
        )
        val horizontalPadding = resources.getDimensionPixelSize(R.dimen.bookshelf_tag_bar_padding_horizontal)
        val verticalPadding = resources.getDimensionPixelSize(R.dimen.bookshelf_tag_bar_padding_vertical)
        setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
        // Adapter positions stay meaningful as the visible children scroll and are recycled.
        recyclerView.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                selection.drawHighlight(canvas, parent, if (underline) line else card, parent::getChildAdapterPosition)
            }
        })
        addView(
            recyclerView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    /** Use a slim selection marker on content pages while retaining the scroll and long press behavior. */
    fun useUnderlineStyle() {
        if (underline) return
        pills = false
        underline = true
        clipToOutline = false
        background = null
        setPadding(0, 0, 0, 0)
        recyclerView.setPadding(0, 0, 0, 0)
        adapter.notifyDataSetChanged()
    }

    fun usePillStyle() {
        if (pills) return
        pills = true
        underline = false
        background = null
        card.cornerRadius = 22f.dpToPx()
        setPadding(0, 0, 0, 0)
        recyclerView.setPadding(0, 0, 0, 0)
        adapter.notifyDataSetChanged()
    }

    private fun marker(): LayerDrawable {
        val line = GradientDrawable().apply {
            cornerRadius = 2.dpToPx().toFloat()
            setColor(context.accentColor)
        }
        return LayerDrawable(arrayOf(line)).apply {
            setLayerSize(0, 18.dpToPx(), 3.dpToPx())
            setLayerGravity(0, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM)
        }
    }

    fun submitItems(items: List<Item>, selectedIndex: Int = this.selectedIndex) {
        val sameItems = this.items == items
        if (sameItems) {
            setSelectedIndex(selectedIndex, smooth = false)
            return
        }
        this.items = items.toList()
        this.selectedIndex = normalizeIndex(selectedIndex)
        updateSelection(animate = false)
        adapter.notifyDataSetChanged()
        if (this.selectedIndex != RecyclerView.NO_POSITION) {
            scrollToIndex(this.selectedIndex, smooth = false)
        }
    }

    fun setSelectedIndex(index: Int, smooth: Boolean = true) {
        val newIndex = normalizeIndex(index)
        if (selectedIndex == newIndex) {
            if (newIndex != RecyclerView.NO_POSITION) {
                scrollToIndex(newIndex, smooth)
            }
            return
        }
        val oldIndex = selectedIndex
        selectedIndex = newIndex
        updateSelection(animate = isShown && isLaidOut)
        if (oldIndex in items.indices) {
            adapter.notifyItemChanged(oldIndex)
        }
        if (newIndex != RecyclerView.NO_POSITION) {
            adapter.notifyItemChanged(newIndex)
            scrollToIndex(newIndex, smooth)
        }
    }

    fun getSelectedIndex(): Int = selectedIndex

    private fun updateSelection(animate: Boolean) {
        selection.moveTo(items.size, selectedIndex, animate) {
            for (i in 0 until recyclerView.childCount) {
                val label = recyclerView.getChildAt(i) as TextView
                val position = recyclerView.getChildAdapterPosition(label)
                label.setTextColor(selection.labelColor(position, activeText, normalText))
            }
            recyclerView.invalidate()
        }
    }

    fun setOnTagClickListener(listener: ((Int) -> Unit)?) {
        onTagClick = listener
    }

    fun setOnTagLongClickListener(listener: ((Int) -> Boolean)?) {
        onTagLongClick = listener
    }

    private fun normalizeIndex(index: Int): Int {
        return if (index in items.indices) index else RecyclerView.NO_POSITION
    }

    private fun scrollToIndex(index: Int, smooth: Boolean) {
        recyclerView.post {
            if (index !in items.indices) return@post
            val child = layoutManager.findViewByPosition(index)
            if (child == null) {
                if (smooth) {
                    recyclerView.smoothScrollToPosition(index)
                } else {
                    recyclerView.scrollToPosition(index)
                }
                recyclerView.post { centerVisibleChild(index, false) }
                return@post
            }
            centerChild(child.left, child.width, smooth)
        }
    }

    private fun centerVisibleChild(index: Int, smooth: Boolean) {
        val child = layoutManager.findViewByPosition(index) ?: return
        centerChild(child.left, child.width, smooth)
    }

    private fun centerChild(childLeft: Int, childWidth: Int, smooth: Boolean) {
        val dx = childLeft - (recyclerView.width - childWidth) / 2
        if (dx == 0) return
        if (smooth) {
            recyclerView.smoothScrollBy(dx, 0)
        } else {
            recyclerView.scrollBy(dx, 0)
        }
    }

    private inner class TagAdapter : RecyclerView.Adapter<TagViewHolder>() {

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): TagViewHolder {
            val textView = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_bookshelf_group_tag, parent, false) as TextView
            textView.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), UiCorner.opaqueRounded(
                    ContextCompat.getColor(context, R.color.btn_bg_press_2), UiCorner.actionRadius(context)
                ))
            }
            return TagViewHolder(textView)
        }

        override fun onBindViewHolder(holder: TagViewHolder, position: Int) {
            val item = items[position]
            holder.textView.text = item.text
            if (item.showFullText) {
                holder.textView.maxWidth = Int.MAX_VALUE
                holder.textView.ellipsize = null
            } else {
                holder.textView.maxWidth = holder.textView.resources
                    .getDimensionPixelSize(R.dimen.bookshelf_tag_item_max_width)
                holder.textView.ellipsize = TextUtils.TruncateAt.END
            }
            holder.textView.alpha = item.alpha
            holder.textView.isSelected = position == selectedIndex
            holder.textView.setTextColor(selection.labelColor(position, activeText, normalText))
            if (underline) holder.textView.apply {
                if (layoutParams.height != LayoutParams.MATCH_PARENT) layoutParams.height = LayoutParams.MATCH_PARENT
                background = null
                textSize = 15f
                setPadding(9.dpToPx(), 0, 9.dpToPx(), 3.dpToPx())
                setTypeface(Typeface.DEFAULT, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            }
            if (pills) holder.textView.apply {
                setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
                textSize = 14f
                layoutParams.height = LayoutParams.MATCH_PARENT
                setPadding(16.dpToPx(), 0, 16.dpToPx(), 0)
                background = if (isSelected) null else io.wanjuan.app.lib.theme.GlassStyle.surface(context, 22)
            }
            holder.textView.setOnClickListener {
                val bindingPosition = holder.bindingAdapterPosition
                if (bindingPosition != RecyclerView.NO_POSITION) {
                    onTagClick?.invoke(bindingPosition)
                }
            }
            holder.textView.setOnLongClickListener {
                val bindingPosition = holder.bindingAdapterPosition
                if (bindingPosition == RecyclerView.NO_POSITION) {
                    false
                } else {
                    onTagLongClick?.invoke(bindingPosition) ?: false
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private class TagViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
