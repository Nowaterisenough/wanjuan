package io.wanjuan.app.web

import fi.iki.elonen.NanoWSD
import io.wanjuan.app.service.WebService
import io.wanjuan.app.web.socket.*

class WebSocketServer(port: Int) : NanoWSD(port) {

    override fun openWebSocket(handshake: IHTTPSession): WebSocket? {
        WebService.serve()
        return when (handshake.uri) {
            "/bookSourceDebug" -> {
                SourceDebugWebSocket(handshake, SourceDebugWebSocket.Source.BOOK)
            }
            "/rssSourceDebug" -> {
                SourceDebugWebSocket(handshake, SourceDebugWebSocket.Source.RSS)
            }
            "/searchBook" -> {
                BookSearchWebSocket(handshake)
            }
            else -> null
        }
    }
}
