package io.wanjuan.app.ui.book.read

import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import io.wanjuan.app.R
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.model.ReadAloud
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.service.BaseReadAloudService
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Advanced
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Companion.AUTO_STOP_MINUTES
import io.wanjuan.app.ui.book.read.ReadMenuWorkbench.Page
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle as Ui
import io.wanjuan.app.utils.getPrefInt
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.putPrefInt
import java.util.Locale

internal fun ReadMenuWorkbench.buildAloud(body: LinearLayout) {
    val playing = BaseReadAloudService.isRun && !BaseReadAloudService.pause
    mainAction(body, when {
        playing -> "停止朗读"
        BaseReadAloudService.isRun -> "继续朗读"
        else -> "开始朗读"
    }, if (playing) R.drawable.ic_stop_black_24dp else R.drawable.ic_play_outline_24dp) {
        if (playing) ReadAloud.stop(context) else callbacks.onClickReadAloud()
    }
    val rate = AppConfig.speechRatePlay
    rangeOption(body, "语速", rate, 0..maxOf(15, rate),
        format = { if (it % 10 == 5) "${(it + 5) / 10}×" else String.format(Locale.ROOT, "%.1f×", (it + 5) / 10f) }, numeric = false) {
        AppConfig.ttsFlowSys = false
        setSpeechRate(it)
    }
    val timers = listOf(0, 15, 30, 60)
    val timer = if (BaseReadAloudService.isRun) BaseReadAloudService.timeMinute else AppConfig.ttsTimer
    segmentedOption(body, "定时停止", listOf("关闭", "15 分", "30 分", "60 分"), timers.indexOf(timer)) {
        if (BaseReadAloudService.isRun) ReadAloud.setTimer(context, timers[it])
        else AppConfig.ttsTimer = timers[it]
    }
    toggleOption(body, "朗读高亮", AppConfig.readAloudHighlight, change = ::setHighlight)
    option(body, "朗读声音") { advanced(Advanced.VOICE) }
}

private fun ReadMenuWorkbench.playbackControls(body: LinearLayout) {
    val playing = BaseReadAloudService.isRun && !BaseReadAloudService.pause
    val controls = row()
    val buttons = listOf(Triple("停止", R.drawable.ic_stop_black_24dp, { ReadAloud.stop(context) }), Triple("上段", R.drawable.ic_skip_previous, { ReadAloud.prevParagraph(context) }), Triple(if (playing) "暂停" else "播放", if (playing) R.drawable.ic_pause_24dp else R.drawable.ic_play_24dp, { callbacks.onClickReadAloud() }), Triple("下段", R.drawable.ic_skip_next, { ReadAloud.nextParagraph(context) }))
    buttons.forEachIndexed { index, (name, res, action) ->
        controls.addView(icon(res, name, if (index == 2) Color.WHITE else palette.secondary) {
            action(); postDelayed({ if (page == Page.ALOUD_DETAILS) refresh() }, 250)
        }.apply {
            background = rounded(if (index == 2) accent else palette.well)
        }, LayoutParams(0, dp(Ui.CONTROL_NORMAL), 1f).apply { marginEnd = dp(8) })
    }
    body.addView(controls)
    actionRow(body, "朗读引擎", "本书或默认声音") { advanced(Advanced.VOICE) }
    val following = AppConfig.ttsFlowSys
    val followLabel = if (ReadAloud.httpTTS == null) R.string.rate_follow else R.string.rate_default
    choiceRow(body, "语速", listOf(context.getString(followLabel), context.getString(R.string.rate_manual)),
        if (following) 0 else 1) { mode ->
        AppConfig.ttsFlowSys = mode == 0
        ReadAloud.upTtsSpeechRate(context)
        refresh()
    }
    if (!following) manualRateRow(body)
}

private fun ReadMenuWorkbench.manualRateRow(body: LinearLayout): Unit = with(this) {
    val rateRow = row()
    fun rateText(value: Int) = String.format(Locale.ROOT, "%.1f×", (value + 5) / 10f)
    val rate = AppConfig.ttsSpeechRate.coerceIn(0, 45)
    val value = text(rateText(rate), Ui.TEXT_CAPTION, palette.secondary).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
    val seek = readerSlider(context.getString(R.string.read_aloud_speed), rate, 0, 45, preview = { value.text = rateText(it) }, commitOnly = true) {
        setSpeechRate(it)
    }
    fun step(delta: Int) = text(if (delta < 0) "−" else "＋", Ui.TEXT_TITLE).apply {
        contentDescription = context.getString(if (delta < 0) R.string.tts_speech_reduce else R.string.tts_speech_add)
        gravity = Gravity.CENTER
        isFocusable = true
        setOnClickListener {
            val next = (seek.progress + delta).coerceIn(0, seek.max)
            if (next != seek.progress) {
                seek.progress = next
                value.text = rateText(next)
                setSpeechRate(next)
            }
        }
    }
    rateRow.addView(step(-1), LayoutParams(dp(44), dp(44)))
    rateRow.addView(seek, LayoutParams(0, dp(44), 1f))
    rateRow.addView(step(1), LayoutParams(dp(44), dp(44)))
    rateRow.addView(value, LayoutParams(dp(46), dp(44)))
    body.addView(rateRow)
}

private fun ReadMenuWorkbench.setSpeechRate(rate: Int) {
    AppConfig.ttsSpeechRate = rate
    ReadAloud.upTtsSpeechRate(context)
}

private fun ReadMenuWorkbench.timerLabel(minutes: Int) = if (minutes > 0) "$minutes 分钟" else "关闭"

private fun ReadMenuWorkbench.selectTimer(title: String, current: Int, onSelected: (Int) -> Unit) {
    val minutes = listOf(0, 5, 10, 15, 30, 60, 90, 180)
    choose(title, minutes.map(::timerLabel) + "自定义分钟数") { index ->
        if (index in minutes.indices) onSelected(minutes[index])
        else numberDialog(title, current.coerceIn(0, 180), 0, 180, onSelected)
    }
}

internal fun ReadMenuWorkbench.updateAloudTimer(minutes: Int) {
    timerValue?.text = timerLabel(minutes)
}

private fun ReadMenuWorkbench.setHighlight(enabled: Boolean) {
    AppConfig.readAloudHighlight = enabled
    ReadBook.curTextChapter?.let { chapter ->
        val pageIndex = ReadBook.durPageIndex
        chapter.getPage(pageIndex)?.upPageAloudSpan(ReadBook.durChapterPos - chapter.getReadLength(pageIndex))
    }
    postEvent(EventBus.UP_CONFIG, arrayListOf(6, 9, 11))
}

internal fun ReadMenuWorkbench.buildAloudDetails(body: LinearLayout) {
    playbackControls(body)
    if (BaseReadAloudService.isRun) {
        timerValue = actionRow(body, "本次定时停止", timerLabel(BaseReadAloudService.timeMinute)) {
            selectTimer("本次定时停止", BaseReadAloudService.timeMinute) {
                ReadAloud.setTimer(context, it)
                updateAloudTimer(it)
            }
        }
    }
    actionRow(body, "朗读偏好", "默认定时 · 耳机 · 来电") {
        (callbacks as? ReadBookActivity)?.openMediaPreferences()
    }
    actionRow(body, "上一章") { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }
    actionRow(body, "下一章") { ReadBook.moveToNextChapter(true) }
    if (BaseReadAloudService.isRun) {
        actionRow(body, "转到后台朗读", "退出阅读页") { dismissMenu { callbacks.finishReading() } }
    }
    note(body, "关闭阅读菜单不会停止朗读。")
}

internal fun ReadMenuWorkbench.buildAuto(body: LinearLayout) {
    val modes = listOf(ReadBookConfig.AUTO_READ_MODE_TIMED, ReadBookConfig.AUTO_READ_MODE_SCROLL)
    val labels = listOf(context.getString(R.string.auto_read_mode_timed), context.getString(R.string.auto_read_mode_scroll))
    body.addView(choiceBar(labels, modes.indexOf(ReadBookConfig.autoReadMode)) {
        ReadBookConfig.autoReadMode = modes[it]
        callbacks.updateAutoPageConfig(false)
        refresh()
    })
    section(body, if (ReadBookConfig.autoReadMode == ReadBookConfig.AUTO_READ_MODE_TIMED) "翻页间隔" else "滚动一屏用时")
    val speedLabel = if (ReadBookConfig.autoReadMode == ReadBookConfig.AUTO_READ_MODE_TIMED)
        R.string.auto_page_interval else R.string.auto_page_speed
    slider(body, context.getString(speedLabel), ReadBookConfig.autoReadSpeed, 1, 120, { "${it}s" }) { ReadBookConfig.autoReadSpeed = it; callbacks.updateAutoPageConfig(false) }
    val presets = row()
    listOf(10, 15, 30).forEach { seconds -> presets.addView(text("$seconds 秒", Ui.TEXT_BODY, palette.accentText).apply { gravity = Gravity.CENTER; minimumHeight = dp(Ui.CONTROL_NORMAL); setOnClickListener { ReadBookConfig.autoReadSpeed = seconds; callbacks.updateAutoPageConfig(false); refresh() } }, LayoutParams(0, -2, 1f)) }
    body.addView(presets)
    val stopMinutes = context.getPrefInt(AUTO_STOP_MINUTES)
    actionRow(body, "定时停止", if (stopMinutes == 0) "不限时" else "$stopMinutes 分钟") {
        val values = listOf(0, 15, 30, 60, 90)
        choose("自动阅读定时停止", values.map { if (it == 0) "不限时" else "$it 分钟" }) { context.putPrefInt(AUTO_STOP_MINUTES, values[it]); callbacks.updateAutoPageConfig(true); refresh() }
    }
    actionRow(body, "翻页动画", "返回翻页设置") { show(Page.TURN) }
    note(body, "打开阅读菜单时自动暂停，关闭后继续。点击正文可打开控制面板，随时停止自动阅读。")
    button(body, if (autoRunning) context.getString(R.string.auto_next_page_stop) else "开始自动翻页", true) { dismissMenu { callbacks.autoPage() } }
}
