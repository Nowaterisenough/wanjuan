package io.wanjuan.app.web.socket

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.model.Debug
import io.wanjuan.app.utils.*
import kotlinx.coroutines.*
import kotlinx.coroutines.Dispatchers.IO
import splitties.init.appCtx

import java.io.IOException

internal class SourceDebugWebSocket(
    handshakeRequest: NanoHTTPD.IHTTPSession,
    private val source: Source
) : NanoWSD.WebSocket(handshakeRequest), CoroutineScope by MainScope(), Debug.Callback {

    enum class Source { BOOK, RSS }

    private val notPrintState = arrayOf(10, 20, 30, 40)

    override fun onOpen() {
        launch(IO) {
            kotlin.runCatching {
                while (isOpen) {
                    ping("ping".toByteArray())
                    delay(30000)
                }
            }
        }
    }

    override fun onClose(
        code: NanoWSD.WebSocketFrame.CloseCode,
        reason: String,
        initiatedByRemote: Boolean
    ) {
        cancel()
        Debug.cancelDebug(true)
    }

    override fun onMessage(message: NanoWSD.WebSocketFrame) {
        launch(IO) {
            kotlin.runCatching {
                val params = message.textPayload.takeIf { it.isJson() }?.let {
                    GSON.fromJsonObject<Map<String, String>>(it).getOrNull()
                }
                if (params == null) {
                    send("数据必须为Json格式")
                    finishDebug()
                    return@launch
                }
                val tag = params["tag"]
                val key = params["key"].orEmpty()
                if (tag.isNullOrBlank() || (source == Source.BOOK && key.isBlank())) {
                    send(appCtx.getString(R.string.cannot_empty))
                    finishDebug()
                    return@launch
                }
                when (source) {
                    Source.BOOK -> appDb.bookSourceDao.getBookSource(tag)?.let {
                        Debug.callback = this@SourceDebugWebSocket
                        Debug.startDebug(this, it, key)
                    }
                    Source.RSS -> appDb.rssSourceDao.getByKey(tag)?.let {
                        Debug.callback = this@SourceDebugWebSocket
                        Debug.startDebug(this, it)
                    }
                }
            }.onFailure { it.printOnDebug() }
        }
    }

    private fun finishDebug() {
        close(NanoWSD.WebSocketFrame.CloseCode.NormalClosure, "调试结束", false)
    }

    override fun onPong(pong: NanoWSD.WebSocketFrame) {

    }

    override fun onException(exception: IOException) {
        Debug.cancelDebug(true)
    }

    override fun printLog(state: Int, msg: String) {
        if (state in notPrintState) {
            return
        }
        runOnIO {
            runCatching {
                send(msg)
                if (state == -1 || state == 1000) {
                    Debug.cancelDebug(true)
                    finishDebug()
                }
            }.onFailure {
                it.printOnDebug()
            }
        }
    }

}
