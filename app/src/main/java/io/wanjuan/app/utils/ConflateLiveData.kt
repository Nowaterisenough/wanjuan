package io.wanjuan.app.utils

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.LiveData

/** Deliver only the latest value per interval, including the trailing update. */
class ConflateLiveData<T>(val delay: Int) : LiveData<T>() {
    private val handler = Handler(Looper.getMainLooper())
    private var nextPostAt = 0L
    private var pending: (() -> T)? = null
    private val sendRunnable = Runnable {
        val snapshot = synchronized(this) {
            val latest = pending
            pending = null
            nextPostAt = SystemClock.uptimeMillis() + delay
            latest
        }
        if (snapshot != null) value = snapshot()
    }

    public override fun postValue(value: T) = postLatest { value }

    /** The producer runs on the main thread, once per delivery instead of once per event. */
    @Synchronized
    fun postLatest(snapshot: () -> T) {
        val scheduled = pending != null
        pending = snapshot
        if (!scheduled) handler.postDelayed(sendRunnable, (nextPostAt - SystemClock.uptimeMillis()).coerceAtLeast(0))
    }

    @Synchronized
    fun cancelPending() {
        handler.removeCallbacks(sendRunnable)
        pending = null
    }
}
