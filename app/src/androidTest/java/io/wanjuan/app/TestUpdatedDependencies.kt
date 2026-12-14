package io.wanjuan.app

import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.iki.elonen.NanoHTTPD
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.model.remote.RemoteBook
import io.wanjuan.app.ui.book.import.remote.RemoteBookAdapter
import io.wanjuan.app.utils.QRCodeUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestUpdatedDependencies {
    @Test
    fun scriptRequestsKeepMethodsHeadersAndRedirectResponses() {
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                val redirect = session.uri == "/redirect"
                // HEAD cannot send a body on the connection reused by the following GET.
                val body = when (session.method) {
                    Method.HEAD -> ""
                    Method.POST -> {
                        session.parseBody(mutableMapOf())
                        session.parameters["value"]?.firstOrNull().orEmpty()
                    }
                    else -> session.method.name
                }
                val response = newFixedLengthResponse(
                    if (redirect) Response.Status.REDIRECT else Response.Status.OK, MIME_PLAINTEXT, body
                )
                response.addHeader("X-Method", session.method.name)
                response.addHeader("X-Echo", session.headers["x-test"].orEmpty())
                if (redirect) response.addHeader("Location", "/next")
                return response
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.listeningPort}"
            val source = BookSource(bookSourceUrl = base)
            val headers = mapOf("X-Test" to "value", "Accept-Encoding" to "identity")
            assertEquals("GET", source.get(base, headers).body())
            assertEquals("HEAD", source.head(base, headers).header("X-Method"))
            assertEquals("value", source.get(base, headers).header("X-Echo"))
            assertEquals("sent", source.post(base, "value=sent", headers).body())
            assertTrue(source.get("$base/redirect", headers).statusCode() in 300..399)
        } finally {
            server.stop()
        }
    }

    @Test
    fun qrCodeRoundTrip() {
        val message = "万卷 123"
        val bitmap = requireNotNull(QRCodeUtils.createQRCode(message, 512))
        try {
            assertEquals(message, QRCodeUtils.parseCode(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun importsSkipFoldersAndExistingBooks() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            val context = ContextThemeWrapper(ins.targetContext, R.style.AppTheme_Light)
            val adapter = RemoteBookAdapter(context, object : RemoteBookAdapter.CallBack {
                override fun openDir(remoteBook: RemoteBook) = Unit
                override fun upCountView() = Unit
                override fun startRead(remoteBook: RemoteBook) = Unit
                override fun addToBookShelfAgain(remoteBook: RemoteBook) = Unit
            })
            val file = RemoteBook("a.txt", "/a.txt", 100, 1, "txt")
            val existing = file.copy(filename = "b.txt", path = "/b.txt", isOnBookShelf = true)
            val folder = RemoteBook("folder", "/folder", 0, 1)
            adapter.setItems(listOf(folder, existing, file))
            assertEquals(1, adapter.checkableCount)
            adapter.selectAll(true)
            assertEquals(setOf(file), adapter.selected)
            adapter.revertSelection()
            assertTrue(adapter.selected.isEmpty())
            adapter.revertSelection()
            adapter.removeSelection()
            assertEquals(listOf(folder, existing), adapter.getItems())
        }
    }
}
