package io.wanjuan.app.ui.book.search

import androidx.lifecycle.Observer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.utils.ConflateLiveData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TestSearchStatusDelivery {
    @Test fun burstsOnlyBuildTheLatestSnapshotAndClearReplacesPendingResults() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val data = ConflateLiveData<List<Int>>(100)
        val delivered = mutableListOf<List<Int>>()
        val first = CountDownLatch(1)
        val cleared = CountDownLatch(1)
        val snapshots = AtomicInteger()
        val observer = Observer<List<Int>> { value ->
            delivered += value
            if (value.isEmpty()) cleared.countDown() else first.countDown()
        }
        try {
            instrumentation.runOnMainSync {
                data.observeForever(observer)
                repeat(200) { index ->
                    data.postLatest { snapshots.incrementAndGet(); listOf(index) }
                }
            }
            assertTrue(first.await(3, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                data.postLatest { snapshots.incrementAndGet(); listOf(200) }
                data.postValue(emptyList())
            }
            assertTrue(cleared.await(3, TimeUnit.SECONDS))
            assertEquals(1, snapshots.get())
            assertEquals(listOf(listOf(199), emptyList()), delivered)
        } finally {
            instrumentation.runOnMainSync { data.removeObserver(observer); data.cancelPending() }
        }
    }
}
