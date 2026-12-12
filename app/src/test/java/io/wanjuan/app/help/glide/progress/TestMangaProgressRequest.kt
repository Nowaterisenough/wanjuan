package io.wanjuan.app.help.glide.progress

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque

class TestMangaProgressRequest {

    @Test
    fun fastReadsOnlyPostFirstAndLastAndUnknownLengthFlushesAtEof() {
        for (length in listOf(256L, -1L)) {
            val throttle = ProgressThrottle()
            val delivered = (1L..256L).filter { throttle.shouldPost(100, it, length, false) }.toMutableList()
            if (throttle.shouldPost(101, 256, length, true)) delivered.add(256)
            assertEquals(listOf(1L, 256L), delivered)
            assertFalse(throttle.shouldPost(500, 256, length, true))
        }
    }

    @Test
    fun suppressedReadsKeepTheStallTimerAliveAndCompletionIsImmediate() {
        val registry = ProgressListenerRegistry { it() }
        val url = "https://reader.example/a"
        val transfer = registry.Transfer(url)
        val throttle = ProgressThrottle()
        assertFalse(transfer.recordRead(9))
        val remove = registry.addListener(url) { _, _, _, _ -> }
        assertTrue(transfer.recordRead(10))
        assertTrue(throttle.shouldPost(10, 1, 4, false))
        assertTrue(transfer.recordRead(134))
        assertFalse(throttle.shouldPost(134, 2, 4, false))
        assertEquals(134L, registry.lastReadAt(url))
        assertTrue(throttle.shouldPost(135, 3, 4, false))
        assertTrue(throttle.shouldPost(136, 4, 4, false))
        remove()
        assertFalse(transfer.recordRead(137))
    }

    @Test
    fun queuedCompletionDoesNotRemoveANewListenerForTheSameUrl() {
        val posted = ArrayDeque<() -> Unit>()
        val registry = ProgressListenerRegistry { posted.addLast(it) }
        val url = "https://reader.example/a"
        val transfer = registry.Transfer(url)
        transfer.postProgress(1, 2)
        assertTrue(posted.isEmpty())
        val remove = registry.addListener(url) { _, _, _, _ -> }
        transfer.postProgress(2, 2)
        remove()
        val received = mutableListOf<Int>()
        registry.addListener(url) { _, p, _, _ -> received += p }
        while (posted.isNotEmpty()) posted.removeFirst().invoke()
        registry.onProgress(url, 1, 2)
        assertEquals(listOf(0, 50), received)
    }

    @Test
    fun recyclingOneColumnKeepsTheOtherColumnsProgressAndDropsStaleConnecting() {
        val posted = ArrayDeque<() -> Unit>()
        val registry = ProgressListenerRegistry { posted.addLast(it) }
        val url = "https://reader.example/page.png"
        val left = mutableListOf<Int>()
        val right = mutableListOf<Int>()
        val removeLeft = registry.addListener(url) { _, percent, _, _ -> left += percent }
        val removeRight = registry.addListener(url) { _, percent, _, _ -> right += percent }
        posted.removeFirst().invoke()
        posted.removeFirst().invoke()
        registry.onProgress(url, 1, 4)
        registry.notifyConnecting(url)
        removeLeft()
        posted.removeFirst().invoke()
        registry.onProgress(url, 3, 4)
        removeRight()

        assertEquals(listOf(0, 25), left)
        assertEquals(listOf(0, 25, 0, 75), right)
        assertNull(registry.getProgressListener(url))
    }

    @Test
    fun queuedConnectingOnlyDeliversToItsOriginalRegistration() {
        val postedToMain = ArrayDeque<() -> Unit>()
        val registry = ProgressListenerRegistry { action -> postedToMain.addLast(action) }
        val listenerAEvents = mutableListOf<ProgressEvent>()
        val listenerBEvents = mutableListOf<ProgressEvent>()
        var activeEvents = listenerAEvents
        val reusedListener: OnProgressListener = { complete, percentage, bytesRead, totalBytes ->
            activeEvents += ProgressEvent(complete, percentage, bytesRead, totalBytes)
        }
        val model = "https://primary.example/a.jpg?token=query-secret," +
            "{\"fallbackUrls\":[\"https://mirror.example/a.jpg\"]}"

        registry.addListener(model, reusedListener)
        val staleRegistrationConnecting = postedToMain.removeFirst()
        registry.removeListener(model)
        activeEvents = listenerBEvents
        registry.addListener(model, reusedListener)
        val currentRegistrationConnecting = postedToMain.removeFirst()

        staleRegistrationConnecting.invoke()
        assertEquals(emptyList<ProgressEvent>(), listenerAEvents)
        assertEquals(emptyList<ProgressEvent>(), listenerBEvents)

        currentRegistrationConnecting.invoke()
        assertEquals(listOf(ProgressEvent(false, 0, 0, 0)), listenerBEvents)

        registry.notifyConnecting(model)
        val staleCandidateReconnect = postedToMain.removeFirst()
        registry.removeListener(model)
        staleCandidateReconnect.invoke()

        assertEquals(listOf(ProgressEvent(false, 0, 0, 0)), listenerBEvents)
    }

    @Test
    fun taggedFallbackDeliversQueuedReconnectAndUnknownAndKnownLengthProgressInOrder() {
        val postedToMain = ArrayDeque<() -> Unit>()
        val registry = ProgressListenerRegistry { action -> postedToMain.addLast(action) }
        val events = mutableListOf<ProgressEvent>()
        val model = "https://primary.example/a.jpg?token=query-secret," +
            "{\"fallbackUrls\":[\"https://mirror.example/a.jpg\"]}"
        registry.addListener(model) { complete, percentage, bytesRead, totalBytes ->
            events += ProgressEvent(complete, percentage, bytesRead, totalBytes)
        }
        val taggedRequest = Request.Builder()
            .url("https://mirror.example/a.jpg")
            .tag(MangaProgressKey::class.java, MangaProgressKey(model))
            .build()
        val progressKey = taggedRequest.mangaProgressUrl()

        assertNotNull(registry.getProgressListener(model))
        assertNotNull(registry.getProgressListener(model.substringBefore(",{")))
        assertEquals(emptyList<ProgressEvent>(), events)
        postedToMain.removeFirst().invoke()
        registry.notifyConnecting(progressKey)
        assertEquals(listOf(ProgressEvent(false, 0, 0, 0)), events)
        postedToMain.removeFirst().invoke()
        registry.onProgress(progressKey, 7L, -1L)
        registry.onProgress(progressKey, 4L, 10L)
        registry.onProgress(progressKey, 10L, 10L)

        assertEquals(
            listOf(
                ProgressEvent(false, 0, 0, 0),
                ProgressEvent(false, 0, 0, 0),
                ProgressEvent(false, 0, 7, -1),
                ProgressEvent(false, 40, 4, 10),
                ProgressEvent(true, 100, 10, 10),
            ),
            events,
        )
        assertNull(registry.getProgressListener(model))
        registry.notifyConnecting(progressKey)
        postedToMain.removeFirst().invoke()
        assertEquals(5, events.size)
    }

    @Test
    fun taggedRequestUsesOriginalProgressUrl() {
        val request = Request.Builder()
            .url("https://mirror.example/a.jpg")
            .tag(MangaProgressKey::class.java, MangaProgressKey("https://primary.example/a.jpg"))
            .build()

        assertEquals("https://primary.example/a.jpg", request.mangaProgressUrl())
    }

    @Test
    fun untaggedRequestUsesActualUrl() {
        val request = Request.Builder().url("https://mirror.example/a.jpg").build()

        assertEquals("https://mirror.example/a.jpg", request.mangaProgressUrl())
    }

    private data class ProgressEvent(
        val complete: Boolean,
        val percentage: Int,
        val bytesRead: Long,
        val totalBytes: Long,
    )
}
