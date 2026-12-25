package io.github.oluengo.tansu.nostr

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TAN-009: ws:// (sin cifrar) solo a direcciones privadas; NIP-11 por http:// a esas mismas. Solo en CI (usa MockWebServer). */
class LocalRelayTest {
    private val pk = EventSigning.sign(1, emptyList(), "", ByteArray(32) { 0x7f }, 1).pubkey
    private val note = EventSigning.sign(1, emptyList(), "hola desde el relé local", ByteArray(32) { 0x7f }, 1_700_000_000)

    @Test fun direcciones() {
        for (u in listOf("ws://100.101.102.103:4869", "ws://citrine.tail1234.ts.net", "ws://192.168.1.20:4869", "ws://10.0.0.5", "ws://172.20.1.1", "ws://localhost:4869", "ws://127.0.0.1:4869"))
            assertTrue(u, RelayPool.allowed(u) && RelayPool.isLocal(u))
        for (u in listOf("ws://relay.damus.io", "ws://93.184.216.34:4869", "ws://100.128.0.1", "ws://172.32.0.1", "ws://192.169.0.1", "ws://evil.ts.net.example.com"))
            assertFalse(u, RelayPool.allowed(u))
        assertTrue(RelayPool.allowed("wss://relay.damus.io")); assertTrue(RelayPool.allowed("wss://100.101.102.103"))
        assertEquals("ws://100.101.102.103:4869", RelayPool.normalize("ws://100.101.102.103:4869/"))
        assertNull(RelayPool.normalize("ws://relay.damus.io"))
    }

    @Test fun releLocalConectaYLeeNip11() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Upgrade") == "websocket") MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val sub = text.substringAfter("[\"REQ\",\"").substringBefore('"')
                        if (text.startsWith("[\"REQ\"")) { webSocket.send("[\"EVENT\",\"$sub\",${note.toJson()}]"); webSocket.send("[\"EOSE\",\"$sub\"]") }
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
                })
                else MockResponse().setHeader("Content-Type", "application/nostr+json").setBody("""{"name":"Citrine","supported_nips":[1,11]}""")
        }
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        try {
            val url = "ws://127.0.0.1:${server.port}"
            val http = OkHttpClient()
            val r = RelayPool(http).queryEach(listOf(url), listOf(Filter(authors = listOf(pk))), 5_000).single()
            assertTrue(r.reached); assertEquals(listOf(note.id), r.events.map { it.id })
            assertEquals("Citrine", RelayInfoClient(http).fetch(url)?.name)
        } finally { runCatching { server.shutdown() } }
    }

    @Test fun relePublicoSinCifrarSeRechaza() = runBlocking {
        val url = "ws://93.184.216.34:4869"
        val r = RelayPool(OkHttpClient()).queryEach(listOf(url), listOf(Filter(kinds = listOf(1))), 2_000).single()
        assertFalse(r.reached); assertTrue(r.events.isEmpty())
        assertNull(RelayInfoClient(OkHttpClient()).fetch(url))
        assertEquals(0, RelayPool(OkHttpClient()).publish(listOf(url), note))
    }
}
