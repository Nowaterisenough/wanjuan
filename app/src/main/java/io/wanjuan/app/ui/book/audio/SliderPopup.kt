package io.wanjuan.app.ui.book.audio

import io.wanjuan.app.service.PlaybackTiming
import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.SeekBar
import io.wanjuan.app.R
import io.wanjuan.app.databinding.PopupSeekBarBinding
import io.wanjuan.app.model.AudioPlay
import io.wanjuan.app.service.AudioPlayService
import io.wanjuan.app.ui.widget.seekbar.SeekBarChangeListener

class SliderPopup(private val context: Context, private val name: Int) :
    PopupWindow(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) {
    companion object {
        const val TIMER = 1
        const val SPEED = 2
    }

    private val binding = PopupSeekBarBinding.inflate(LayoutInflater.from(context))
    init {
        contentView = binding.root
        isTouchable = true
        isOutsideTouchable = false
        isFocusable = true
        setProcess()
        binding.seekBar.setOnSeekBarChangeListener(object : SeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (name == TIMER) {
                    setProcessTimerText(progress)
                    if (fromUser) {
                        AudioPlay.setTimer(progress)
                    }
                    return
                }
                val speed = PlaybackTiming.fromStep(progress)
                setProcessSpeedText(speed)
                if (fromUser) {
                    // 设置播放速度 (转换为0.5-3.0范围)
                    AudioPlay.setSpeed(speed)
                }
            }
        })
    }

    override fun showAsDropDown(anchor: View?, xoff: Int, yoff: Int, gravity: Int) {
        super.showAsDropDown(anchor, xoff, yoff, gravity)
        if (name == TIMER) {
            binding.seekBar.progress = AudioPlayService.timeMinute
        } else {
            binding.seekBar.progress = PlaybackTiming.toStep(AudioPlayService.playSpeed)
        }
    }

    override fun showAtLocation(parent: View?, gravity: Int, x: Int, y: Int) {
        super.showAtLocation(parent, gravity, x, y)
        if (name == TIMER) {
            binding.seekBar.progress = AudioPlayService.timeMinute
        } else {
            binding.seekBar.progress = PlaybackTiming.toStep(AudioPlayService.playSpeed)
        }
    }

    private fun setProcessTimerText(process: Int) {
        binding.tvSeekValue.text = if (process == 0) context.getString(R.string.timer_disabled)
            else context.getString(R.string.timer_m, process)
    }

    @SuppressLint("SetTextI18n")
    private fun setProcessSpeedText(speed: Float) {
        binding.tvSeekValue.text = "%.1fX".format(speed)
    }

    private fun setProcess() {
        if (name == TIMER) {
            binding.seekBar.max = PlaybackTiming.MAX_MINUTES
            setProcessTimerText(0)
            return
        }
        binding.seekBar.max = PlaybackTiming.SPEED_STEPS
        binding.seekBar.progress = PlaybackTiming.toStep(AudioPlayService.playSpeed)
        setProcessSpeedText(AudioPlayService.playSpeed)
    }
}