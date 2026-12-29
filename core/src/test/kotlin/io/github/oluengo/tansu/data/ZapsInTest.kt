package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.EventSigning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZapsInTest {
    private fun sk(b: Int) = ByteArray(32) { b.toByte() }
    private val me = EventSigning.sign(1, emptyList(), "", sk(0x7f), 1).pubkey
    private val ana = sk(0x21); private val lns = sk(0x41)

    private fun zap(at: Long, bolt11: String?, msats: Long?, msg: String = "", key: ByteArray = ana, to: String = me, note: String? = null): io.github.oluengo.tansu.nostr.Event {
        val req = EventSigning.sign(9734, listOfNotNull(listOf("p", to), msats?.let { listOf("amount", "$it") }, note?.let { listOf("e", it) }), msg, key, at - 1)
        return EventSigning.sign(9735, listOfNotNull(listOf("p", to), bolt11?.let { listOf("bolt11", it) }, listOf("description", req.toJson().toString()), note?.let { listOf("e", it) }), "", lns, at)
    }

    @Test fun importes() {
        assertEquals(250_000L, ZapsIn.bolt11Sats("lnbc2500u1pxyz"))
        assertEquals(21L, ZapsIn.bolt11Sats("lnbc210n1pabc"))
        assertEquals(100_000_000L, ZapsIn.bolt11Sats("LNBC11pjunk"))
        assertNull(ZapsIn.bolt11Sats("lnbc1pnoamount"))
        assertNull(ZapsIn.bolt11Sats(null))
    }

    @Test fun recibidos() {
        val n = "ab".repeat(32)
        val a = zap(200, "lnbc210n1p", 99_000, "¡Gracias!", note = n)
        val b = zap(100, null, 1_000_000)
        val other = zap(300, "lnbc10u1p", null, to = "cc".repeat(32))
        val l = ZapsIn.parse(listOf(a, b, other, a), me)
        assertEquals(listOf(a.id, b.id), l.map { it.id })
        assertEquals(21L, l[0].sats); assertEquals("¡Gracias!", l[0].message); assertEquals(n, l[0].note)
        assertEquals(1_000L, l[1].sats)
        assertEquals(EventSigning.sign(1, emptyList(), "", ana, 1).pubkey, l[0].from)
        assertEquals(21L to 1_021L, ZapsIn.totals(l, 150))
        // Firma del recibo que no vale: fuera
        assertEquals(emptyList<ZapsIn.Zap>(), ZapsIn.parse(listOf(a.copy(tags = a.tags + listOf(listOf("x", "y")))), me))
    }

    @Test fun relesDeLosRecibos() {
        val req = EventSigning.sign(9734, listOf(listOf("p", me), listOf("relays", "wss://a.io/", "wss://b.io", "ws://local", "wss://seen.io")), "", ana, 10)
        val rc = EventSigning.sign(9735, listOf(listOf("p", me), listOf("description", req.toJson().toString())), "", lns, 11)
        val req2 = EventSigning.sign(9734, listOf(listOf("p", me), listOf("relays", "wss://b.io")), "", ana, 12)
        val rc2 = EventSigning.sign(9735, listOf(listOf("p", me), listOf("description", req2.toJson().toString())), "", lns, 13)
        assertEquals(listOf("wss://b.io", "wss://a.io"), io.github.oluengo.tansu.nostr.RelayPool.zapHintRelays(listOf(rc, rc2), setOf("wss://seen.io")))
    }

    @Test fun enviados() {
        val a = EventSigning.sign(9734, listOf(listOf("p", me), listOf("amount", "21000")), "", ana, 200)
        val b = EventSigning.sign(9734, listOf(listOf("p", me), listOf("amount", "1500")), "", ana, 50)
        val noAmount = EventSigning.sign(9734, listOf(listOf("p", me)), "", ana, 300)
        assertEquals(21L to 22L, ZapsIn.sentTotals(listOf(a, b, a, noAmount), 100))
    }

    /** TAN-017: solo cuenta como comprobado si lo firma el servidor de la dirección Lightning de la cuenta. */
    @Test fun comprobados() {
        val lnsPk = EventSigning.sign(1, emptyList(), "", lns, 1).pubkey
        val good = zap(200, "lnbc210n1p", null)
        val fake = EventSigning.sign(9735, good.tags, "", sk(0x55), 201)
        val l = ZapsIn.parse(listOf(good, fake), me, server = lnsPk)
        assertEquals(listOf(false, true), l.map { it.checked })
        assertEquals(listOf(false), ZapsIn.parse(listOf(good), me).map { it.checked })
        assertEquals("https://getalby.com/.well-known/lnurlp/ana", ZapsIn.lnurlUrl(" ana@GetAlby.com "))
        assertNull(ZapsIn.lnurlUrl("no es"))
        assertEquals(lnsPk, ZapsIn.serverKey("""{"allowsNostr":true,"nostrPubkey":"$lnsPk","callback":"x"}"""))
        assertNull(ZapsIn.serverKey("""{"allowsNostr":false,"nostrPubkey":"$lnsPk"}"""))
        assertNull(ZapsIn.serverKey("no json"))
    }
}
