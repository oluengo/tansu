package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.RelayPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityTest {
    private fun sk(b: Int) = ByteArray(32) { b.toByte() }
    private val me = sk(0x7f)
    private val pk = EventSigning.sign(1, emptyList(), "", me, 1).pubkey
    private fun ev(kind: Int, tags: List<List<String>> = emptyList(), content: String = "", at: Long = 1_700_000_000, key: ByteArray = me) = EventSigning.sign(kind, tags, content, key, at)
    private fun res(url: String, vararg e: Event, reached: Boolean = true) = RelayPool.RelayResult(url, reached, e.toList())

    @Test fun clasificaYJunta() {
        val n1 = ev(1, content = "hola"); val n2 = ev(1, listOf(listOf("e", "ab".repeat(32))), "respuesta")
        val p0 = ev(0, content = "{}", at = 10); val p1 = ev(0, content = """{"name":"x"}""", at = 20)
        val data = ev(30078, listOf(listOf("d", "usus/backup")), "x"); val mute = ev(10000)
        val zr = ev(9734, listOf(listOf("amount", "21000")))
        val receipt = ev(9735, listOf(listOf("P", pk), listOf("description", zr.toJson().toString())), key = sk(0x66))
        val wrap = ev(1059, listOf(listOf("p", pk)), "cifrado", key = sk(0x33))
        val a = Activity.build(pk, listOf(res("wss://a", n1, n2, p0, p1, data, mute), res("wss://b", n1, p1)), listOf(res("wss://a", wrap)), listOf(res("wss://b", receipt)))
        assertEquals(setOf(n1.id, n2.id, p1.id, zr.id, wrap.id), a.events.keys)
        assertEquals(2, a.folders["notes"]!!.size)
        assertEquals(listOf(zr.id), a.folders["zaps"]!!.map { it.id })
        assertEquals(listOf(wrap.id), a.folders["dms"]!!.map { it.id })
        assertEquals("account", Activity.folderOf(p1)); assertEquals("other", Activity.folderOf(ev(1018)))
        assertTrue(Activity.isReply(n2)); assertFalse(Activity.isReply(n1))
        assertEquals(setOf(n1.id, p1.id), a.at["wss://b"]!! - zr.id)
        assertEquals(p1.id, a.addr["wss://a"]!![p1.address]!!.first)
    }

    @Test fun presenciaPorIdYPorDireccion() {
        val n1 = ev(1, content = "hola"); val p1 = ev(0, content = "{}")
        val act = Activity.build(pk, listOf(res("wss://a", n1, p1), res("wss://b", p1), res("wss://c", reached = false)), emptyList(), emptyList())
        val snap = Snapshot(pk, listOf("wss://a", "wss://b", "wss://c"), emptyList(), emptyList(), 0, reached = setOf("wss://a", "wss://b")).withActivity(act)
        assertEquals(listOf("wss://a"), snap.holders(n1))
        assertEquals(listOf("wss://a", "wss://b"), snap.holders(p1))
        assertEquals(RelayCopy.State.UNKNOWN, snap.copies(listOf(n1))[2].state)
        assertEquals(100, snap.share("wss://a")); assertEquals(50, snap.share("wss://b")); assertNull(snap.share("wss://c"))
        val marked = snap.withActivity(act.mark("wss://b", listOf(n1), true))
        assertEquals(listOf("wss://a", "wss://b"), marked.holders(n1))
        // En riesgo: n1 solo en un relay
        val risk = Risk.of(snap, { 5 }, emptyMap())
        assertTrue(risk.any { it.key == "v:${n1.id}" && Risk.Why.ONLY_ONE in it.why })
        assertFalse(Risk.of(marked, { 5 }, emptyMap()).any { it.key == "v:${n1.id}" })
    }

    @Test fun borrarSoloConALoReemplazable() {
        val n1 = ev(1); val art = ev(30023, listOf(listOf("d", "post")))
        val t = Activity.deletionTags(listOf(n1, art))
        assertTrue(listOf("e", n1.id) in t && listOf("e", art.id) in t && listOf("a", art.address) in t)
        assertFalse(t.any { it[0] == "a" && it[1].startsWith("1:") })
        assertEquals(setOf("1", "30023"), t.filter { it[0] == "k" }.map { it[1] }.toSet())
    }

    @Test fun reenviarActividadPeroNuncaDatosLegibles() {
        assertFalse(Activity.noResend(listOf(ev(1, content = "nota pública"))))
        assertTrue(Activity.noResend(listOf(ev(30078, listOf(listOf("d", "x")), """{"a":1}"""))))
    }

    @Test fun respuestasYPistas() {
        val note = ev(1, content = "Probando")
        val spam = "🚀 Gana 10x con este token: t.me/moon"
        val b1 = sk(0x44); val b2 = sk(0x55); val f1 = sk(0x11)
        val r1 = ev(1, listOf(listOf("e", note.id)), spam, key = b1)
        val r2 = ev(1, listOf(listOf("e", note.id)), "$spam ", key = b2)
        val r3 = ev(1, listOf(listOf("e", note.id)), "Me gusta mucho", key = f1)
        val other = ev(1, listOf(listOf("e", "cd".repeat(32))), "otra", key = b1)
        val by = Activity.repliesOf(listOf(note), listOf(r1, r2, r3, other, r1))
        assertEquals(3, by[note.id]!!.size)
        val texts = Spam.textCounts(by[note.id]!!)
        val who = mapOf(r1.pubkey to Replier(false, old = false, same = 4), r2.pubkey to Replier(false, old = false), r3.pubkey to Replier(false))
        val h1 = Spam.hints(r1, who[r1.pubkey], texts)
        assertTrue(Spam.Hint.NO_PROFILE to 0 in h1 && Spam.Hint.NEW_ACCOUNT to 0 in h1 && Spam.Hint.LINKS to 0 in h1)
        assertEquals(4, h1.first { it.first == Spam.Hint.SAME_TEXT }.second)
        val follows = setOf(r3.pubkey)
        assertTrue(Spam.maybe(r1, pk, follows, h1))
        assertTrue(Spam.maybe(r2, pk, follows, Spam.hints(r2, who[r2.pubkey], texts)))
        assertFalse(Spam.maybe(r3, pk, follows, Spam.hints(r3, who[r3.pubkey], texts)))
        // Sin mirar aún a su autor: solo lo que se ve en el texto
        assertEquals(listOf(Spam.Hint.LINKS to 0), Spam.hints(r1, null, emptyMap()))
    }

    @Test fun jsonlIdaYVuelta() {
        val n1 = ev(1, content = "hola\nmundo"); val z = ev(7, content = "+")
        val otro = ev(1, content = "de otro", key = sk(0x55))
        val text = Jsonl.write(listOf(n1, z, otro))
        assertEquals(3, text.trim().lines().size)
        val r = Jsonl.read(text + "no es json\n", pk)
        assertEquals(listOf(n1, z), r.events); assertEquals(1, r.other); assertEquals(1, r.bad)
        val falso = n1.copy(content = "cambiado")
        assertEquals(1, Jsonl.read(Jsonl.write(listOf(falso)), pk).bad)
    }
}
