package io.wanjuan.app.ui.widget

import android.content.Context
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.SeekBar
import androidx.appcompat.widget.TooltipCompat
import io.wanjuan.app.R
import io.wanjuan.app.databinding.ViewDetailSeekBarBinding
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.lib.theme.getPrimaryTextColor
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.ui.widget.seekbar.SeekBarChangeListener
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.progressAdd


class DetailSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs),
    SeekBarChangeListener {
    private var binding: ViewDetailSeekBarBinding =
        ViewDetailSeekBarBinding.inflate(LayoutInflater.from(context), this, true)
    private val isBottomBackground: Boolean

    var valueFormat: ((progress: Int) -> String)? = null
    var onChanging: ((progress: Int) -> Unit)? = null
    var onChanged: ((progress: Int) -> Unit)? = null
    var progress: Int
        get() = binding.seekBar.progress
        set(value) {
            binding.seekBar.progress = value
            upValue()
        }
    var max: Int
        get() = binding.seekBar.max
        set(value) {
            binding.seekBar.max = value
        }

    init {
        val typedArray = context.obtainStyledAttributes(attrs, R.styleable.DetailSeekBar)
        isBottomBackground =
            typedArray.getBoolean(R.styleable.DetailSeekBar_isBottomBackground, false)
        val title = typedArray.getText(R.styleable.DetailSeekBar_title)
        binding.tvSeekTitle.apply {
            text = title
            TooltipCompat.setTooltipText(this, title)
        }
        binding.seekBar.max = typedArray.getInteger(R.styleable.DetailSeekBar_max, 0)
        typedArray.recycle()
        if (isBottomBackground && !isInEditMode) {
            val isLight = ColorUtils.isColorLight(context.bottomBackground)
            val textColor = context.getPrimaryTextColor(isLight)
            binding.tvSeekTitle.setTextColor(textColor)
            binding.ivSeekPlus.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
            binding.ivSeekReduce.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
            binding.tvSeekValue.setTextColor(textColor)
        }
        binding.ivSeekPlus.setOnClickListener {
            binding.seekBar.progressAdd(1)
            onChanged?.invoke(binding.seekBar.progress)
        }
        binding.ivSeekReduce.setOnClickListener {
            binding.seekBar.progressAdd(-1)
            onChanged?.invoke(binding.seekBar.progress)
        }
        binding.seekBar.setOnSeekBarChangeListener(this)
    }

    fun styleForPreview() = with(binding) {
        tvSeekTitle.textSize = 14f
        tvSeekValue.textSize = 14f
        tvSeekValue.setTextColor(context.getCompatColor(R.color.secondaryText))
        tvSeekTitle.layoutParams.width = 58.dpToPx()
        tvSeekTitle.setSingleLine(false)
        tvSeekTitle.maxLines = 2
        tvSeekTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        tvSeekValue.layoutParams.width = 42.dpToPx()
        listOf(ivSeekPlus, ivSeekReduce).forEach { button ->
            button.layoutParams.width = 44.dpToPx()
            button.layoutParams.height = 44.dpToPx()
            val inset = 12.dpToPx()
            button.setPadding(inset, inset, inset, inset)
            button.contentDescription = tvSeekTitle.text.toString() + " · " + button.contentDescription
        }
        seekBar.layoutParams.height = 46.dpToPx()
        seekBar.contentDescription = tvSeekTitle.text
        ReaderUiStyle.styleSlider(seekBar)
    }

    private fun upValue(progress: Int = binding.seekBar.progress) {
        valueFormat?.let {
            binding.tvSeekValue.text = it.invoke(progress)
        } ?: let {
            binding.tvSeekValue.text = progress.toString()
        }
    }

    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        upValue(progress)
        if (fromUser) {
            onChanging?.invoke(progress)
        }
    }

    override fun onStartTrackingTouch(seekBar: SeekBar) {

    }

    override fun onStopTrackingTouch(seekBar: SeekBar) {
        onChanged?.invoke(binding.seekBar.progress)
    }

}
