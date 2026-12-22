package io.wanjuan.app.ui.main.bookshelf

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.utils.dpToPx

internal class ShelfSpacingDecoration(private val margin: () -> Int) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION) return
        val columns = (parent.layoutManager as? GridLayoutManager)?.spanCount ?: 1
        val spacing = margin()
        val side = if (columns > 1) spacing else 0
        val top = if (position < columns) spacing + 4.dpToPx() else spacing
        val bottom = if (columns > 1) spacing + 6.dpToPx() else spacing
        outRect.set(side, top, side, bottom)
        if (columns > 1) (view as? SeriesShelfView)?.useGridSideMargins(outRect)
    }
}
