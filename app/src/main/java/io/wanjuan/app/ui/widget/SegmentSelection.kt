package io.wanjuan.app.ui.widget

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.utils.getCompatColor
import kotlin.math.roundToInt

/** Each item's share of the highlight also drives its label color. */
internal class SegmentSelection {
    private var target: Int? = null
    private var weights = FloatArray(0)
    private var animator: ValueAnimator? = null
    private var render: () -> Unit = {}

    fun reset() {
        animator?.cancel()
        target = null
        render = {}
    }

    fun bind(
        row: ViewGroup,
        selected: Int,
        track: Drawable?,
        highlight: Drawable,
        activeColor: Int,
        inactiveColor: Int,
        animate: Boolean = row.isShown && row.isLaidOut,
        tint: (View, Int) -> Unit = { view, color -> (view as? TextView)?.setTextColor(color) }
    ) {
        val count = row.childCount
        val base = track ?: (row.background as? SegmentBackground)?.getDrawable(0) ?: row.background ?: ColorDrawable()
        val background = SegmentBackground(row, base, highlight)
        row.background = background
        for (index in 0 until count) row.getChildAt(index).isSelected = index == selected
        moveTo(count, selected, animate) {
            for (index in 0 until row.childCount) {
                tint(row.getChildAt(index), labelColor(index, activeColor, inactiveColor))
            }
            background.invalidateSelf()
        }
    }

    fun labelColor(index: Int, active: Int, inactive: Int): Int =
        ColorUtils.blendARGB(inactive, active, weights.getOrNull(index) ?: 0f)

    fun moveTo(count: Int, selected: Int, animate: Boolean, onFrame: () -> Unit) {
        val initial = target == null || weights.size != count
        render = onFrame
        val enabled = animate && !AppConfig.isEInkMode &&
            (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
        if (!initial && target == selected && enabled) {
            render()
            return
        }
        animator?.cancel()
        target = selected
        val end = FloatArray(count) { if (it == selected) 1f else 0f }
        if (initial || !enabled) {
            weights = end
            render()
            return
        }
        val start = weights.copyOf()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener {
                val progress = it.animatedFraction
                for (index in weights.indices) {
                    weights[index] = start[index] + (end[index] - start[index]) * progress
                }
                render()
            }
            start()
        }
    }

    private inner class SegmentBackground(
        val row: ViewGroup, track: Drawable, val highlight: Drawable
    ) : LayerDrawable(arrayOf(track)) {
        override fun draw(canvas: Canvas) {
            super.draw(canvas)
            drawHighlight(canvas, row, highlight)
        }
    }

    // Resolve bounds at draw time so layout changes, unequal widths and RTL all follow the views.
    fun drawHighlight(
        canvas: Canvas, row: ViewGroup, highlight: Drawable,
        positionOf: ((View) -> Int)? = null
    ) {
        var left = 0f
        var top = 0f
        var right = 0f
        var bottom = 0f
        var opacity = 0f
        for (index in 0 until row.childCount) {
            val item = row.getChildAt(index)
            val weight = weights.getOrNull(positionOf?.invoke(item) ?: index) ?: continue
            if (weight == 0f) continue
            left += item.left * weight
            top += item.top * weight
            right += item.right * weight
            bottom += item.bottom * weight
            opacity += weight
        }
        if (opacity <= 0f) return
        highlight.alpha = (255 * opacity).roundToInt().coerceIn(0, 255)
        highlight.setBounds(
            (left / opacity).roundToInt(), (top / opacity).roundToInt(),
            (right / opacity).roundToInt(), (bottom / opacity).roundToInt()
        )
        highlight.draw(canvas)
    }
}

internal val ViewGroup.segmentSelection: SegmentSelection
    get() = getTag(R.id.segment_selection) as? SegmentSelection
        ?: SegmentSelection().also { setTag(R.id.segment_selection, it) }

internal fun ViewGroup.selectTab(
    selected: Int,
    track: Drawable = UiCorner.opaqueRounded(context.getCompatColor(R.color.background_menu), UiCorner.panelRadius(context)),
    fill: Int = WindowStyle.selectionFill(context),
    activeColor: Int = context.accentColor,
    inactiveColor: Int = context.primaryTextColor
) {
    for (index in 0 until childCount) {
        (getChildAt(index) as? TextView)?.background = null
    }
    segmentSelection.bind(this, selected, track, UiCorner.opaqueRounded(fill, UiCorner.actionRadius(context)),
        activeColor, inactiveColor)
}
