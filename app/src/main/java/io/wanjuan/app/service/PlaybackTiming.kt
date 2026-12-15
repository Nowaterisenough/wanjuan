package io.wanjuan.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Time and speed limits shared by controls, persistence and playback. */
internal object PlaybackTiming {
    const val MAX_MINUTES = 180
    const val SPEED_STEPS = 25

    fun minutes(value: Int) = value.coerceIn(0, MAX_MINUTES)
    fun addTen(value: Int) = if (value >= MAX_MINUTES) 0 else minutes(minutes(value) + 10)
    fun tick(value: Int, paused: Boolean) = (minutes(value) - if (paused) 0 else 1).coerceAtLeast(0)
    fun speed(value: Float) = if (value.isFinite()) value.coerceIn(0.5f, 3f) else 1f
    fun fromStep(step: Int) = (step.coerceIn(0, SPEED_STEPS) + 5) / 10f
    fun toStep(value: Float) = (speed(value) * 10).roundToInt() - 5

    fun countdown(
        scope: CoroutineScope,
        initial: Int,
        paused: () -> Boolean,
        update: (Int) -> Unit,
        stop: () -> Unit
    ): Job? {
        var remaining = minutes(initial)
        update(remaining)
        if (remaining == 0) return null
        return scope.launch {
            while (isActive) {
                delay(60_000L)
                remaining = tick(remaining, paused())
                update(remaining)
                if (remaining == 0) {
                    stop()
                    break
                }
            }
        }
    }
}
