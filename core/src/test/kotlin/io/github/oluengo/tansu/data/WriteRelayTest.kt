package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.crypto.Nip04
import io.github.oluengo.tansu.crypto.Nip44
import io.github.oluengo.tansu.crypto.Secp256k1
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.RelayPool
import io.github.oluengo.tansu.nostr.hexToBytes
import io.github.oluengo.tansu.nostr.toHex
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** TAN-012 con un relé de verdad (local): si se corta después de publicar algo, Vault.write lo dice (PARTIAL). Solo en CI. */
class WriteRelayTest {
    private val sk = ByteArray(32) { (it + 7).toByte() }
    private val crypto = object : AccountCrypto {
        override val pubkey: String = Secp256k1.pubkey(sk).toHex()
        private fun ck(peer: String) = Nip44.conversationKey(sk, peer.hexToBytes())
        override suspend fun sign(unsigned: Event) = EventSigning.sign(unsigned.kind, unsigned.tags, unsigned.content, sk, unsigned.createdAt)
        override suspend fun nip44Encrypt(plain: String, peer: String) = Nip44.encrypt(plain, ck(peer))
        override suspend fun nip44Decrypt(cipher: String, peer: String) = Nip44.decrypt(cipher, ck(peer))
        override suspend fun nip04Decrypt(cipher: String, peer: String) = Nip04.decrypt(cipher, sk, peer.hexToBytes())
    }

    /** Relé que acepta los [accept] primeros eventos y rechaza los demás. */
    private fun relay(accept: Int, got: MutableList<Event>): MockWebServer {
        val server = MockWebServer()
        var n = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val a = NostrJson.parseToJsonElement(text) as JsonArray
                    if (a[0].toString() == "\"EVENT\"") {
                        val e = Event.fromJson(a[1])!!
                        val ok = n++ < accept
                        if (ok) got += e
                        webSocket.send("[\"OK\",\"${e.id}\",$ok,\"${if (ok) "" else "blocked: test"}\"]")
                    } else if (a[0].toString() == "\"REQ\"") webSocket.send("[\"EOSE\",${a[1]}]")
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            })
        }
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        return server
    }

    private val manifest = buildJsonObject { put("v", 2); put("parts", 1) }

    @Test fun cortadoDespuesDeAlgoEsPartial() = runBlocking {
        val got = mutableListOf<Event>()
        val server = relay(1, got)
        try {
            val vault = Vault(RelayPool(OkHttpClient()))
            try { vault.write(crypto, listOf("ws://127.0.0.1:${server.port}"), "usus/p/oscar/rut", "{\"a\":1}", manifest, null, newFormat = true); fail("debía fallar") }
            catch (e: VaultException) { assertEquals(VaultException.Reason.PARTIAL, e.reason) }
            assertEquals(1, got.size); assertTrue(got.single().tag("d")!!.matches(Regex("^usus/p/oscar/rut/[0-9a-f]{8}/0$")))
        } finally { runCatching { server.shutdown() } }
    }

    @Test fun sinPublicarNadaNoEsPartial() = runBlocking {
        val server = relay(0, mutableListOf())
        try {
            val vault = Vault(RelayPool(OkHttpClient()))
            try { vault.write(crypto, listOf("ws://127.0.0.1:${server.port}"), "x/y", "{}", null, null); fail("debía fallar") }
            catch (e: VaultException) { assertEquals(VaultException.Reason.OFFLINE, e.reason) }
        } finally { runCatching { server.shutdown() } }
    }

    /** TAN-017: un NOTICE antes del OK no es un rechazo; si no llega el OK, el motivo es el del NOTICE. */
    private fun noticeRelay(thenOk: Boolean): MockWebServer {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val a = NostrJson.parseToJsonElement(text) as JsonArray
                    if (a[0].toString() == "\"EVENT\"") {
                        val e = Event.fromJson(a[1])!!
                        webSocket.send("[\"NOTICE\",\"slow down\"]")
                        if (thenOk) webSocket.send("[\"OK\",\"${e.id}\",true,\"\"]")
                    }
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            })
        }
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        return server
    }

    @Test fun noticeNoEsRechazo() = runBlocking {
        val e = crypto.sign(Event("", crypto.pubkey, 1, 1, emptyList(), "x"))
        val ok = noticeRelay(true); val no = noticeRelay(false)
        try {
            val pool = RelayPool(OkHttpClient())
            val r1 = pool.publishDetailed(listOf("ws://127.0.0.1:${ok.port}"), e, 3_000).single()
            assertTrue("NOTICE y luego OK: aceptado", r1.ok)
            val r2 = pool.publishDetailed(listOf("ws://127.0.0.1:${no.port}"), e, 1_500).single()
            assertTrue(!r2.ok); assertEquals("slow down", r2.reason)
        } finally { runCatching { ok.shutdown() }; runCatching { no.shutdown() } }
    }
}
