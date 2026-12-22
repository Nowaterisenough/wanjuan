package io.wanjuan.app.ui.book.read.config

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.SwitchCompat
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.widget.SegmentSelection
import io.wanjuan.app.ui.widget.segmentSelection
import kotlin.math.roundToInt

/** Shared dimensions for reader controls; book typography is configured separately. */
object ReaderUiStyle {
    const val TEXT_CAPTION = 12
    const val TEXT_BODY = 14
    const val TEXT_TITLE = 16
    const val ICON_SMALL = 16
    const val ICON_NORMAL = 20
    const val ICON_LARGE = 24
    const val CONTROL_COMPACT = 36
    const val CONTROL_NORMAL = 44
    const val CONTROL_LARGE = 52
    const val RADIUS_CONTROL = 12
    const val RADIUS_SHEET = 24
    const val INSET = 16
    const val GAP = 8

    fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun rounded(context: Context, fill: Int, radius: Int = RADIUS_CONTROL, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(context, radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(context, 1), stroke)
        }

    fun icon(context: Context, resource: Int, label: String, color: Int, size: Int = ICON_NORMAL) =
        object : ImageView(context) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                val glyph = dp(context, size).coerceAtMost(minOf(w, h))
                setPadding((w - glyph) / 2, (h - glyph) / 2, (w - glyph + 1) / 2, (h - glyph + 1) / 2)
            }
        }.apply {
            setImageResource(resource)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setColorFilter(color)
            contentDescription = label
            val inset = (CONTROL_NORMAL - size) / 2
            setPadding(dp(context, inset), dp(context, inset), dp(context, inset), dp(context, inset))
            minimumWidth = dp(context, CONTROL_NORMAL)
            minimumHeight = dp(context, CONTROL_NORMAL)
        }

    fun disclosure(view: TextView, dropdown: Boolean = false) {
        val resource = if (dropdown) R.drawable.ic_lucide_chevron_down else R.drawable.ic_lucide_chevron_right
        val arrow = AppCompatResources.getDrawable(view.context, resource)?.mutate()?.apply {
            setTint(view.currentTextColor)
            val size = dp(view.context, ICON_LARGE)
            setBounds(0, 0, size, size)
        }
        view.setCompoundDrawablesRelative(null, null, arrow, null)
        view.compoundDrawablePadding = dp(view.context, 4)
    }

    fun styleSlider(view: SeekBar) = with(view) {
        val colors = ReaderSheetStyle.textReader(context)
        val height = dp(context, 6)
        fun track(color: Int) = GradientDrawable().apply {
            cornerRadius = height / 2f
            setColor(color)
        }
        progressDrawable = LayerDrawable(arrayOf(
            track(colors.stroke),
            ScaleDrawable(track(colors.accentColor), Gravity.START, 1f, -1f)
        )).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            repeat(numberOfLayers) {
                setLayerHeight(it, height)
                setLayerGravity(it, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
            }
        }
        progressTintList = ColorStateList.valueOf(colors.accentColor)
        progressBackgroundTintList = ColorStateList.valueOf(colors.stroke)
        val size = dp(context, 26)
        thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(size, size)
            setColor(Color.WHITE)
            setStroke(dp(context, 1), if (AppConfig.isEInkMode) Color.BLACK else 0xffd9dedb.toInt())
        }
        thumbOffset = size / 2
        splitTrack = false
        val inset = size / 2
        setPadding(inset, 0, inset, 0)
    }

    internal fun segments(
        container: LinearLayout, labels: List<String>, selected: Int,
        selection: SegmentSelection = container.segmentSelection,
        animate: Boolean = container.isShown && container.isLaidOut,
        onClick: (Int) -> Unit
    ) = with(container) {
        val colors = ReaderSheetStyle.textReader(context)
        val gap = dp(context, 3)
        setPadding(gap, gap, gap, gap)
        if (childCount != labels.size) {
            removeAllViews()
            repeat(labels.size) {
                addView(TextView(context).apply {
                    textSize = TEXT_CAPTION.toFloat()
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                    isFocusable = true
                    minHeight = dp(context, 34)
                    setPadding(gap, gap, gap, gap)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        labels.forEachIndexed { index, label ->
            val tab = getChildAt(index) as TextView
            if (tab.text != label) tab.text = label
            tab.setTypeface(Typeface.DEFAULT, if (index == selected) Typeface.BOLD else Typeface.NORMAL)
            tab.setOnClickListener { onClick(index) }
        }
        selection.bind(container, selected, rounded(context, colors.panel, 22),
            rounded(context, colors.surface, 20, colors.stroke),
            colors.accentTextColor, colors.textColor, animate)
    }

    fun tintSwitch(view: SwitchCompat) {
        val colors = ReaderSheetStyle.resolve(view.context)
        view.thumbTintList = ColorStateList.valueOf(if (AppConfig.isEInkMode) Color.BLACK else Color.WHITE)
        view.trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(colors.accentColor, colors.stroke)
        )
        view.minHeight = dp(view.context, CONTROL_NORMAL)
    }

    fun styleDialog(dialog: AlertDialog) {
        val colors = ReaderSheetStyle.resolve(dialog.context)
        dialog.window?.setBackgroundDrawable(rounded(dialog.context, colors.surface, RADIUS_SHEET, colors.stroke))
        dialog.window?.decorView?.let { styleLabels(it) }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.let { WindowStyle.action(it, WindowStyle.Action.PRIMARY) }
        listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { id ->
            dialog.getButton(id)?.apply {
                textSize = TEXT_BODY.toFloat()
                minHeight = dp(context, CONTROL_NORMAL)
                setTextColor(colors.accentColor)
            }
        }
        WindowStyle.choiceRows(dialog, ::styleLabels)
    }

    fun styleLabels(view: View) {
        val colors = ReaderSheetStyle.resolve(view.context)
        when (view) {
            is TextView -> {
                val sp = view.textSize / view.resources.displayMetrics.scaledDensity
                view.textSize = when {
                    sp <= TEXT_CAPTION -> TEXT_CAPTION
                    sp <= TEXT_BODY -> TEXT_BODY
                    else -> TEXT_TITLE
                }.toFloat()
                view.setTextColor(colors.textColor)
                if (view.isClickable) view.minimumHeight = dp(view.context, CONTROL_NORMAL)
            }
        }
        if (view is SwitchCompat) tintSwitch(view)
        else if (view is CompoundButton) view.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(colors.accentColor, colors.secondaryTextColor)
        )
        if (view is SeekBar) {
            view.progressTintList = ColorStateList.valueOf(colors.accentColor)
            view.thumbTintList = ColorStateList.valueOf(colors.accentColor)
            view.progressBackgroundTintList = ColorStateList.valueOf(colors.stroke)
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) styleLabels(view.getChildAt(i))
    }
}
