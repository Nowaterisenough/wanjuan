package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import com.jaredrummler.android.colorpicker.ColorPickerDialog
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.databinding.ViewReaderLayoutEditorBinding
import io.wanjuan.app.databinding.ViewReaderMarginSliderBinding
import io.wanjuan.app.help.config.AdvancedTitleConfig
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.lib.dialogs.selector
import io.wanjuan.app.ui.book.read.ReadMarginPreviewView.Mode
import io.wanjuan.app.ui.book.read.config.AdvancedTitleConfigDialog
import io.wanjuan.app.ui.book.read.config.ReaderSheetStyle
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.ui.widget.BatteryView
import io.wanjuan.app.ui.widget.number.NumberPickerDialog
import io.wanjuan.app.ui.widget.seekbar.SeekBarChangeListener
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.activity
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.hexString
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.stackBlur
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0

// The settings file uses a different order for automatic, visible and hidden in each area.
internal fun tipDisplayModes(header: Boolean) = if (header) listOf(0, 1, 2) else listOf(2, 0, 1)

internal fun tipDisplayLabels(context: Context) =
    listOf(R.string.read_menu_display_auto, R.string.read_menu_display_always, R.string.hide)
        .map { context.getString(it) }

/** A single lazily inflated sheet edits the active appearance without copying its settings. */
internal class ReaderLayoutEditor(
    private val host: ReadMenu,
    view: View,
    private val back: () -> Unit,
    private val collapse: () -> Unit
) {
    companion object {
        const val TIP_COLOR = 7897
        const val TIP_DIVIDER_COLOR = 7898
    }

    private val binding = ViewReaderLayoutEditorBinding.bind(view)
    private val context get() = host.context
    private val resources get() = host.resources
    private val glass = ReaderGlassLayer(host, binding.layoutMarginAdjustGlassView)
    private var mode = Mode.Body
    private var layoutAdjustBackdropBitmap: Bitmap? = null
    private var layoutAdjustBackdropCropBitmap: Bitmap? = null
    private val palette get() = ReaderSheetStyle.textReader(context)
    private val isHeader get() = mode == Mode.Header
    private val isTip get() = isHeader || mode == Mode.Footer
    private val slotKeys = listOf(
        listOf(ReadTipConfig::tipHeaderLeft, ReadTipConfig::tipHeaderMiddle, ReadTipConfig::tipHeaderRight),
        listOf(ReadTipConfig::tipFooterLeft, ReadTipConfig::tipFooterMiddle, ReadTipConfig::tipFooterRight)
    )
    private val activeSlots get() = slotKeys[if (isHeader) 0 else 1]
    private val divider get() = if (isHeader) ReadBookConfig::showHeaderLine else ReadBookConfig::showFooterLine
    val isVisible get() = binding.root.isVisible

    init {
        with(binding) {
            root.setOnClickListener { back() }
            editorBack.setOnClickListener { back() }
            btnLayoutMarginAdjustClose.setOnClickListener { collapse() }
            dividerRow.setOnClickListener { showDivider.toggle() }
            showDivider.setOnCheckedChangeListener { _, checked ->
                if (isTip && checked != divider.get()) changeTip { divider.set(checked) }
            }
            tipTextColor.colorLabel.setText(R.string.text_color)
            tipTextColor.root.setOnClickListener {
                context.selector(items = ReadTipConfig.tipColorNames) { _, index ->
                    when (index) {
                        0 -> changeTip { ReadTipConfig.tipColor = 0 }
                        1 -> pickTipColor(TIP_COLOR, effectiveTipTextColor())
                    }
                }
            }
            tipDividerColor.colorLabel.setText(R.string.read_menu_divider_color)
            tipDividerColor.root.setOnClickListener {
                context.selector(items = ReadTipConfig.tipDividerColorNames) { _, index ->
                    when (index) {
                        0, 1 -> changeTip { ReadTipConfig.tipDividerColor = index - 1 }
                        2 -> pickTipColor(TIP_DIVIDER_COLOR, effectiveTipDividerColor())
                    }
                }
            }
        }
    }

    fun show(newMode: Mode, background: Int) {
        mode = newMode
        captureLayoutAdjustBackdrop()
        binding.root.isVisible = true
        refreshIfVisible(background)
        binding.editorScroll.scrollTo(0, 0)
    }

    fun hide() {
        binding.root.isVisible = false
        releaseBackdrop()
    }

    fun refreshIfVisible(background: Int): Unit = binding.run {
        if (!root.isVisible) return@run
        val colors = palette
        val title = mode == Mode.Title
        val radius = Ui.dp(context, 26).toFloat()
        handle.background = Ui.rounded(context, colors.stroke, 2)
        tvLayoutMarginAdjustTitle.setText(when (mode) {
            Mode.Body -> R.string.reader_body_margins
            Mode.Title -> R.string.body_title
            Mode.Header -> R.string.read_menu_header
            Mode.Footer -> R.string.read_menu_footer
        })
        tvLayoutMarginAdjustTitle.setTextColor(colors.textColor)
        editorBack.setColorFilter(colors.secondaryTextColor)
        btnLayoutMarginAdjustClose.setColorFilter(colors.secondaryTextColor)
        modeRow.isVisible = mode != Mode.Body
        modeLabel.isVisible = !title
        modeLabel.setTextColor(colors.textColor)
        tipSlots.isVisible = isTip
        layoutTipControls.isVisible = isTip
        topRule.isVisible = isTip
        topRule.setBackgroundColor(colors.stroke)
        bottomRule.setBackgroundColor(colors.stroke)
        if (title) {
            val labels = listOf(R.string.read_menu_title_mode_left, R.string.read_menu_title_mode_center,
                R.string.read_menu_title_mode_advanced, R.string.read_menu_title_mode_hide).map { context.getString(it) }
            val modes = listOf(0, 1, AdvancedTitleConfig.TITLE_MODE_ADVANCED, 2)
            Ui.segments(modeOptions, labels, modes.indexOf(ReadBookConfig.titleMode)) { index ->
                val choice = modes[index]
                if (choice == AdvancedTitleConfig.TITLE_MODE_ADVANCED) {
                    host.activity?.showDialogFragment<AdvancedTitleConfigDialog>()
                } else if (choice != ReadBookConfig.titleMode) {
                    ReadBookConfig.titleMode = choice
                    ReadBookConfig.save()
                    refreshIfVisible(background)
                    postEvent(EventBus.UP_CONFIG, arrayListOf(5))
                }
            }
            modeOptions.illustrate(listOf(Diagram.TitleStart, Diagram.TitleCenter, Diagram.TitleCustom,
                Diagram.TitleHidden), modes.indexOf(ReadBookConfig.titleMode))
            modeOptions.getChildAt(2).contentDescription = context.getString(R.string.advanced_title_dialog_title)
        } else if (isTip) {
            renderTipControls()
        }

        val (top, bottom) = when (mode) {
            Mode.Body -> ReadBookConfig::paddingTop to ReadBookConfig::paddingBottom
            Mode.Title -> ReadBookConfig::titleTopSpacing to ReadBookConfig::titleBottomSpacing
            Mode.Header -> ReadBookConfig::headerPaddingTop to ReadBookConfig::headerPaddingBottom
            Mode.Footer -> ReadBookConfig::footerPaddingTop to ReadBookConfig::footerPaddingBottom
        }
        bindSlider(topSpacing, R.string.padding_top, top, if (mode == Mode.Body) 200 else 100)
        bindSlider(bottomSpacing, R.string.padding_bottom, bottom)
        leftSpacing.root.isVisible = !title
        rightSpacing.root.isVisible = !title
        titleSize.root.isVisible = title
        if (title) {
            bindSlider(titleSize, R.string.text_size, ReadBookConfig::titleSize, 38, ReadBookConfig.textSize, 18)
        } else {
            val (left, right) = when (mode) {
                Mode.Header -> ReadBookConfig::headerPaddingLeft to ReadBookConfig::headerPaddingRight
                Mode.Footer -> ReadBookConfig::footerPaddingLeft to ReadBookConfig::footerPaddingRight
                else -> ReadBookConfig::paddingLeft to ReadBookConfig::paddingRight
            }
            bindSlider(leftSpacing, R.string.padding_left, left)
            bindSlider(rightSpacing, R.string.padding_right, right)
        }
        preview()
        layoutMarginAdjustContent.background = Ui.rounded(context,
            ColorUtils.withAlpha(colors.surface, ReaderSheetStyle.menuOpacity), 26,
            if (AppConfig.isEInkMode) colors.textColor else colors.stroke)
        configureGlass(background, radius)
    }

    private fun bindSlider(
        row: ViewReaderMarginSliderBinding, title: Int, setting: KMutableProperty0<Int>, limit: Int = 100,
        offset: Int = 0, minimum: Int = 0
    ) = with(row) {
        val name = context.getString(title)
        label.text = name
        label.setTextColor(palette.textColor)
        value.setTextColor(palette.accentTextColor)
        slider.setOnSeekBarChangeListener(null)
        slider.contentDescription = name
        val current = (setting.get() + offset).coerceAtLeast(minOf(minimum, 1))
        val min = minOf(current, minimum).coerceAtLeast(0)
        val max = maxOf(current, limit)
        slider.max = max - min
        slider.keyProgressIncrement = 1
        slider.progress = current - min
        Ui.styleSlider(slider)
        fun display(n: Int) {
            value.text = n.toString()
            value.contentDescription = context.getString(R.string.reader_edit_value, name, n)
        }
        fun commit(n: Int) {
            if (setting.get() == n - offset) return
            setting.set(n - offset)
            display(n)
            preview()
            binding.layoutMarginAdjustPreview.highlight(when (title) {
                R.string.padding_top -> ReadMarginPreviewView.Edge.Top
                R.string.padding_bottom -> ReadMarginPreviewView.Edge.Bottom
                R.string.padding_left -> ReadMarginPreviewView.Edge.Left
                R.string.padding_right -> ReadMarginPreviewView.Edge.Right
                else -> ReadMarginPreviewView.Edge.Size
            })
            ReadBookConfig.save()
            val flags = when (mode) {
                Mode.Body -> arrayListOf(10, 5)
                Mode.Title -> arrayListOf(8, 5)
                Mode.Header, Mode.Footer -> arrayListOf(2)
            }
            postEvent(EventBus.UP_CONFIG, flags)
        }
        display(current)
        slider.setOnSeekBarChangeListener(object : SeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) commit(progress + min)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        value.setOnClickListener {
            NumberPickerDialog(context, styleDialog = Ui::styleDialog)
                .setTitle(name).setMinValue(min).setMaxValue(max).setValue(slider.progress + min)
                .show { slider.progress = it - min; commit(it) }
        }
    }

    private fun preview() {
        binding.layoutMarginAdjustPreview.showSettings(mode)
    }

    private fun renderTipControls(): Unit = with(binding) {
        val colors = palette
        val labels = tipDisplayLabels(context)
        val display = if (isHeader) ReadTipConfig::headerMode else ReadTipConfig::footerMode
        val modes = tipDisplayModes(isHeader)
        val visible = if (isHeader) ReadTipConfig.headerVisible else ReadTipConfig.footerVisible
        val name = context.getString(if (isHeader) R.string.read_menu_header_display else R.string.read_menu_footer_display)
        modeLabel.text = if (display.get() == modes.first() && !visible) "$name\n当前已隐藏" else name
        Ui.segments(modeOptions, labels, modes.indexOf(display.get())) { index ->
            if (display.get() != modes[index]) changeTip { display.set(modes[index]) }
        }
        modeOptions.illustrate(List(3) { if (isHeader) Diagram.Header else Diagram.Footer }, modes.indexOf(display.get()))
        dividerLabel.setTextColor(colors.textColor)
        Ui.tintSwitch(showDivider)
        showDivider.isChecked = divider.get()
        renderTipSlots()
        val tipColor = ReadTipConfig.tipColor
        tipTextColor.colorValue.text = if (tipColor == 0) ReadTipConfig.tipColorNames.first() else "#${tipColor.hexString}"
        tipDividerColor.colorValue.text = when (val color = ReadTipConfig.tipDividerColor) {
            -1, 0 -> ReadTipConfig.tipDividerColorNames[color + 1]
            else -> "#${color.hexString}"
        }
        for ((item, fill) in listOf(tipTextColor to effectiveTipTextColor(), tipDividerColor to effectiveTipDividerColor())) {
            item.colorSwatch.background = Ui.rounded(context, fill, 10, colors.stroke)
            item.colorValue.setTextColor(colors.secondaryTextColor)
            item.colorLabel.setTextColor(colors.textColor)
            item.colorArrow.setColorFilter(colors.secondaryTextColor)
        }
    }

    private fun renderTipSlots(): Unit = with(binding) {
        val colors = palette
        tipSlots.removeAllViews()
        val names = ReadTipConfig.tipNames
        val positions = listOf(R.string.reader_slot_left, R.string.reader_slot_middle, R.string.reader_slot_right)
        activeSlots.forEachIndexed { index, key ->
            val label = context.getString(positions[index])
            val selection = names.getOrElse(ReadTipConfig.tipValues.indexOf(key.get())) { names.first() }
            val slot = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(context, 60)
                val inset = Ui.dp(context, 5)
                setPadding(inset, inset, inset, inset)
                isFocusable = true
                background = Ui.rounded(context, colors.panel, 10)
                contentDescription = "$label $selection"
                addView(BatteryView(context).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    textSize = 12f
                    setColor(colors.accentTextColor)
                    includeFontPadding = false
                    val type = key.get()
                    if (type == ReadTipConfig.battery || type == ReadTipConfig.timeBattery) {
                        isBattery = true
                        setBattery(80, if (type == ReadTipConfig.timeBattery) "9:41" else null)
                    } else {
                        text = tipSample(type).ifEmpty { label }
                        if (type == ReadTipConfig.none) setColor(colors.secondaryTextColor)
                    }
                }, LinearLayout.LayoutParams(-2, -2))
                addView(TextView(context).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    text = selection
                    gravity = Gravity.CENTER_VERTICAL
                    textSize = Ui.TEXT_BODY.toFloat()
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(colors.textColor)
                    includeFontPadding = false
                    val arrow = AppCompatResources.getDrawable(context, R.drawable.ic_lucide_chevron_down)?.mutate()
                    val size = Ui.dp(context, 15)
                    arrow?.setBounds(0, 0, size, size)
                    arrow?.setTint(colors.secondaryTextColor)
                    setCompoundDrawablesRelative(null, null, arrow, null)
                    compoundDrawablePadding = Ui.dp(context, 3)
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(context, 4) })
                setOnClickListener {
                    context.selector(positions[index], names) { _, choice ->
                        val selected = ReadTipConfig.tipValues[choice]
                        if (selected != ReadTipConfig.none) {
                            slotKeys.flatten().filter { it.get() == selected }.forEach { it.set(ReadTipConfig.none) }
                        }
                        key.set(selected)
                        ReadBookConfig.save()
                        renderTipSlots()
                        preview()
                        postEvent(EventBus.UP_CONFIG, arrayListOf(2, 6))
                    }
                }
            }
            tipSlots.addView(slot, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index > 0) marginStart = Ui.dp(context, 8)
            })
        }
    }

    private fun changeTip(update: () -> Unit) {
        update()
        ReadBookConfig.save()
        renderTipControls()
        preview()
        postEvent(EventBus.UP_CONFIG, arrayListOf(2))
    }

    private fun configureGlass(bgColor: Int, radius: Float) = with(binding) {
        val enabled = !AppConfig.isEInkMode && ReaderSheetStyle.menuOpacity < 1f
        layoutMarginAdjustBlurBackdrop.isVisible = enabled
        layoutMarginAdjustGlassView.isVisible = enabled
        layoutMarginAdjustShellOverlay.isVisible = enabled
        if (!enabled) {
            layoutMarginAdjustPanel.background = layoutMarginAdjustContent.background.constantState?.newDrawable()
            return@with
        }
        val level = ReaderGlassStyle.glassLevel()
        layoutMarginAdjustPanel.background = ReaderGlassStyle.fallbackShell(bgColor, level, radius)
        layoutMarginAdjustShellOverlay.background = ReaderGlassStyle.shell(bgColor, level, radius)
        layoutMarginAdjustPanel.doOnPreDraw {
            if (root.isVisible) {
                updateLayoutAdjustBlurBackdrop()
                glass.configure(radius)
            }
        }
    }

    private fun captureLayoutAdjustBackdrop() = binding.run {
        if (AppConfig.isEInkMode || ReaderSheetStyle.menuOpacity >= 1f) return@run
        val target = host.parent as? View ?: host.rootView
        val targetWidth = target.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val targetHeight = target.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        if (targetWidth <= 0 || targetHeight <= 0) {
            return@run
        }
        releaseBackdrop()
        val scale = 0.35f
        val bitmapWidth = (targetWidth * scale).roundToInt().coerceAtLeast(1)
        val bitmapHeight = (targetHeight * scale).roundToInt().coerceAtLeast(1)
        val source = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            scale(scale, scale)
            target.draw(this)
        }
        val blurred = source.stackBlur((24f * scale).roundToInt().coerceIn(4, 25))
        if (blurred !== source) {
            source.recycle()
        }
        layoutAdjustBackdropBitmap = blurred
    }

    private fun updateLayoutAdjustBlurBackdrop() = binding.run {
        val backdrop = layoutAdjustBackdropBitmap ?: return@run
        if (AppConfig.isEInkMode || ReaderSheetStyle.menuOpacity >= 1f) return@run
        val target = host.parent as? View ?: host.rootView
        val targetWidth = target.width.takeIf { it > 0 } ?: return@run
        val targetHeight = target.height.takeIf { it > 0 } ?: return@run
        val panelWidth = layoutMarginAdjustPanel.width.takeIf { it > 0 } ?: return@run
        val panelHeight = layoutMarginAdjustPanel.height.takeIf { it > 0 } ?: return@run
        val targetLocation = IntArray(2)
        val panelLocation = IntArray(2)
        target.getLocationInWindow(targetLocation)
        layoutMarginAdjustPanel.getLocationInWindow(panelLocation)
        val scaleX = backdrop.width / targetWidth.toFloat()
        val scaleY = backdrop.height / targetHeight.toFloat()
        val left = ((panelLocation[0] - targetLocation[0]) * scaleX)
            .roundToInt()
            .coerceIn(0, backdrop.width - 1)
        val top = ((panelLocation[1] - targetLocation[1]) * scaleY)
            .roundToInt()
            .coerceIn(0, backdrop.height - 1)
        val cropWidth = (panelWidth * scaleX).roundToInt()
            .coerceAtLeast(1)
            .coerceAtMost(backdrop.width - left)
        val cropHeight = (panelHeight * scaleY).roundToInt()
            .coerceAtLeast(1)
            .coerceAtMost(backdrop.height - top)
        if (cropWidth <= 0 || cropHeight <= 0) {
            return@run
        }
        val cropped = Bitmap.createBitmap(backdrop, left, top, cropWidth, cropHeight)
        layoutAdjustBackdropCropBitmap?.recycle()
        layoutAdjustBackdropCropBitmap = cropped
        layoutMarginAdjustBlurBackdrop.scaleType = ImageView.ScaleType.FIT_XY
        layoutMarginAdjustBlurBackdrop.setImageBitmap(cropped)
    }

    fun releaseBackdrop() = binding.run {
        layoutMarginAdjustBlurBackdrop.setImageDrawable(null)
        layoutAdjustBackdropCropBitmap?.recycle()
        layoutAdjustBackdropCropBitmap = null
        layoutAdjustBackdropBitmap?.recycle()
        layoutAdjustBackdropBitmap = null
    }

    private fun effectiveTipTextColor() = ReadTipConfig.tipColor.takeUnless { it == 0 } ?: ReadBookConfig.textColor

    private fun effectiveTipDividerColor(): Int {
        return when (ReadTipConfig.tipDividerColor) {
            -1 -> context.getCompatColor(R.color.divider)
            0 -> ReadBookConfig.textColor
            else -> ReadTipConfig.tipDividerColor
        }
    }

    private fun pickTipColor(dialogId: Int, color: Int) {
        ColorPickerDialog.newBuilder()
            .setColor(color)
            .setShowAlphaSlider(false)
            .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
            .setDialogId(dialogId)
            .show(host.activity)
    }
}
