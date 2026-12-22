package io.wanjuan.app.ui.book.read

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.Canvas
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.children
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui

internal val ReadMenuWorkbench.scopeLabel get() = if (ReadBookConfig.hasBookAppearance) "仅本书" else "默认外观"

internal fun ReadMenuWorkbench.control(parent: LinearLayout, divider: Boolean = true): LinearLayout {
    val line = row().apply { minimumHeight = dp(49) }
    parent.addView(line, LayoutParams(-1, -2))
    if (divider) parent.addView(View(context).apply {
        setBackgroundColor(palette.line)
        alpha = if (AppConfig.isEInkMode) 1f else .7f
    }, LayoutParams(-1, 1))
    return line
}

internal fun ReadMenuWorkbench.option(parent: LinearLayout, title: String, summary: String = "", action: () -> Unit) {
    control(parent).apply {
        isFocusable = true
        setOnClickListener { action() }
        addView(text(title, 15), LayoutParams(0, -2, 1f))
        if (summary.isNotBlank()) addView(text(summary, 13, palette.secondary).apply {
            maxLines = 1
            maxWidth = dp(174)
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(-2, -2).apply { marginEnd = dp(12) })
        addView(icon(R.drawable.ic_lucide_chevron_right, "", palette.text, 16).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(16), dp(20)))
    }
}

internal fun ReadMenuWorkbench.segmentedOption(
    parent: LinearLayout, title: String, choices: List<String>, selected: Int,
    divider: Boolean = true, diagrams: List<Diagram>? = null,
    typefaces: List<android.graphics.Typeface?>? = null, change: (Int) -> Unit
) {
    val line = control(parent, divider)
    line.addView(text(title, 15), LayoutParams(0, -2, 1f))
    val options = row()
    val compact = resources.configuration.screenWidthDp < 375
    fun bind(index: Int) {
        Ui.segments(options, choices, index) { next ->
            if (next != index) {
                bind(next)
                change(next)
            }
        }
        if (diagrams != null) options.illustrate(diagrams, index)
        options.children.forEachIndexed { position, it ->
            (it as android.widget.TextView).apply {
                typefaces?.getOrNull(position)?.let { face -> setTypeface(face, typeface.style) }
                textSize = if (compact || diagrams != null) 12f else 14f
                maxLines = 1
            }
        }
    }
    bind(selected)
    val width = if (diagrams != null) maxOf(180, choices.size * 73) else choices.sumOf { maxOf(1, it.length) * (if (compact) 12 else 14) +
        (if (compact) 15 else 24) } + 6
    val limit = (resources.configuration.screenWidthDp * .85f).toInt() - maxOf(64, title.lines().maxOf { it.length } * 16)
    val height = if (diagrams != null) LayoutParams.WRAP_CONTENT else dp(40)
    line.addView(options, LayoutParams(dp(width.coerceAtMost(limit.coerceAtLeast(104))), height).apply {
        if (diagrams != null) {
            topMargin = dp(5)
            bottomMargin = dp(5)
        }
    })
}

internal fun ReadMenuWorkbench.toggleOption(
    parent: LinearLayout, title: String, checked: Boolean, divider: Boolean = true, change: (Boolean) -> Unit
) {
    val line = control(parent, divider)
    line.addView(text(title, 15), LayoutParams(0, -2, 1f))
    val toggle = SwitchCompat(context).apply {
        contentDescription = title
        isChecked = checked
        if (AppConfig.isEInkMode) Ui.tintSwitch(this) else {
            showText = false
            splitTrack = false
            switchMinWidth = dp(46)
            // The switch computes travel from drawable padding, not its optical insets.
            val gap = dp(3)
            val diameter = dp(28)
            trackDrawable = object : GradientDrawable() {
                override fun getPadding(padding: Rect): Boolean {
                    padding.set(gap, 0, gap, 0)
                    return true
                }
            }.apply {
                setSize(dp(46), diameter)
                cornerRadius = diameter / 2f
                setColor(Color.WHITE)
            }
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0xff259274.toInt(), 0x7098a49e)
            )
            thumbDrawable = object : GradientDrawable() {
                override fun getPadding(padding: Rect): Boolean {
                    padding.set(gap, 0, gap, 0)
                    return true
                }
                override fun draw(canvas: Canvas) {
                    val saved = canvas.save()
                    val scale = 1f - 2f * gap / diameter
                    canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY())
                    super.draw(canvas)
                    canvas.restoreToCount(saved)
                }
            }.apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setSize(diameter, diameter)
            }
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
        }
        setOnCheckedChangeListener { _, value -> change(value) }
    }
    line.addView(toggle, LayoutParams(-2, dp(46)))
    line.setOnClickListener { toggle.toggle() }
}

internal fun ReadMenuWorkbench.rangeOption(
    parent: LinearLayout, title: String, value: Int, range: IntRange,
    divider: Boolean = true, format: (Int) -> String = { it.toString() }, numeric: Boolean = true,
    diagram: Diagram? = null, pairedValue: Int? = null, change: (Int) -> Unit
) {
    val line = control(parent, divider)
    val label = text(title, 15)
    fun fraction(n: Int) = (n - range.first).toFloat() / (range.last - range.first).coerceAtLeast(1)
    val sample = diagram?.let { ReaderDiagram(context, it, fraction(value)) }
    if (sample != null) {
        label.setCompoundDrawablesRelative(sample, null, null, null)
        label.compoundDrawablePadding = dp(9)
    }
    line.addView(label, LayoutParams(-2, dp(48)).apply { marginEnd = dp(4) })
    val initial = if (pairedValue != null && pairedValue != value) "$value / $pairedValue" else format(value)
    val number = text(initial, 14, palette.accentText).apply {
        minWidth = maxOf(dp(40), paint.measureText(initial).toInt() + 1)
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
    }
    fun display(n: Int) {
        number.text = format(n)
        sample?.fraction = fraction(n)
    }
    val seek = readerSlider(title, value, range.first, range.last, preview = ::display, change = change)
    line.addView(seek, LayoutParams(0, dp(48), 1f))
    line.addView(number, LayoutParams(-2, dp(48)))
    if (numeric) {
        val enter = View.OnClickListener {
            numberDialog(title, seek.progress + range.first, range.first, range.last) {
                seek.progress = it - range.first
                display(it)
                change(it)
            }
        }
        label.setOnClickListener(enter)
        number.setOnClickListener(enter)
    }
}

internal fun ReadMenuWorkbench.mainAction(parent: LinearLayout, title: String, symbol: Int? = null, action: () -> Unit): View {
    val fill = WindowStyle.selectionFill(context)
    val caption = WindowStyle.onFill(fill)
    val button = row().apply {
        gravity = Gravity.CENTER
        background = rounded(fill, 23)
        contentDescription = title
        isFocusable = true
        setOnClickListener { action() }
        GlassStyle.pressFeedback(this)
        if (symbol != null) addView(icon(symbol, "", caption, 19), LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) })
        addView(text(title, 16, caption, true))
    }
    parent.addView(button, LayoutParams(-1, dp(44)).apply { topMargin = dp(6); bottomMargin = dp(6) })
    return button
}
