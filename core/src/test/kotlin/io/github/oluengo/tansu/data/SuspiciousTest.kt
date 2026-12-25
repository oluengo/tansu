package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.EventSigning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspiciousTest {
    private fun sk(b: Int) = ByteArray(32) { b.toByte() }
    private val me = sk(0x7f)
    private val pk = EventSigning.sign(1, emptyList(), "", me, 1).pubkey
    private val now = 1_800_000_000L
    private fun ev(kind: Int, tags: List<List<String>> = emptyList(), content: String = "", ago: Long = 0, key: ByteArray = me) =
        EventSigning.sign(kind, tags, content, key, now - ago)

    @Test fun appsYMisApps() {
        val a = ev(1, listOf(listOf("client", "Amethyst")), "a", 100)
        val b = ev(1, listOf(listOf("client", "Amethyst")), "b", 200)
        val c = ev(1, listOf(listOf("client", "bot-tool")), "c", 50)
        val d = ev(1, content = "sin client", ago = 10)
        val all = listOf(a, b, c, d)
        assertEquals(listOf("Amethyst", "bot-tool"), Suspicious.apps(all).map { it.name })
        // Sin «Mis apps» elegidas no se avisa de apps; sin etiqueta client, nunca
        assertTrue(Suspicious.notices(all, pk, null, Suspicious.State(), now).none { it.kind == Suspicious.Kind.APP })
        val n = Suspicious.notices(all, pk, setOf("amethyst"), Suspicious.State(), now)
        assertEquals(listOf("bot-tool"), n.filter { it.kind == Suspicious.Kind.APP }.map { it.app })
        val st = Suspicious.dismiss(Suspicious.State(), n.first { it.kind == Suspicious.Kind.APP })
        assertTrue(Suspicious.notices(all, pk, setOf("Amethyst"), st, now).none { it.kind == Suspicious.Kind.APP })
        assertEquals(setOf("Amethyst", "x"), MyApps.decode(MyApps.encode(listOf("x", "Amethyst", " x "))))
        assertNull(MyApps.decode("no"))
    }

    @Test fun cambiosRecientes() {
        val oldF = ev(3, (1..5).map { listOf("p", "%064x".format(it)) }, ago = 30 * 86400)
        val newF = ev(3, (1..3).map { listOf("p", "%064x".format(it)) }, ago = 86400)
        val p0 = ev(0, content = """{"name":"oscar","picture":"a"}""", ago = 40 * 86400)
        val p1 = ev(0, content = """{"name":"oscar","picture":"b"}""", ago = 2 * 86400)
        val z = ev(9734, listOf(listOf("amount", "21000")), ago = 3600)
        val zOld = ev(9734, listOf(listOf("amount", "5000")), ago = 20 * 86400)
        val del = ev(5, listOf(listOf("e", "ab".repeat(32))), ago = 3 * 86400)
        // Lo visto antes (de la primera mirada)
        val st0 = Suspicious.remember(Suspicious.State(), listOf(oldF, p0), pk)
        val n = Suspicious.notices(listOf(newF, p1, z, zOld, del), pk, setOf(), st0, now)
        val f = n.first { it.kind == Suspicious.Kind.FOLLOWS }
        assertEquals(5, f.before); assertEquals(3, f.after)
        assertEquals(listOf("picture"), n.first { it.kind == Suspicious.Kind.PROFILE }.fields)
        val zaps = n.first { it.kind == Suspicious.Kind.ZAPS }
        assertEquals(1, zaps.events.size); assertEquals(21L, zaps.sats)
        assertEquals(1, n.count { it.kind == Suspicious.Kind.DELETIONS })
        // «Es mío» y guardar/leer el estado
        var st = st0
        n.forEach { st = Suspicious.dismiss(st, it) }
        st = Suspicious.State.parse(st.toJson())
        assertTrue(Suspicious.notices(listOf(newF, p1, z, zOld, del), pk, setOf(), st, now).isEmpty())
        // Un zap nuevo vuelve a avisar
        val z2 = ev(9734, listOf(listOf("amount", "1000")), ago = 60)
        assertEquals(1, Suspicious.notices(listOf(z, z2), pk, setOf(), st, now).single().events.size)
    }

    @Test fun respuestaDelServicio() {
        val r = Leak.parse("""{"status":"leaked","categories":"profile_nsec_in_fields|bot_mr_nsec","events":[]}""")!!
        assertEquals(Leak.Status.LEAKED, r.status); assertEquals(listOf("profile_nsec_in_fields", "bot_mr_nsec"), r.categories)
        assertEquals("profile", Leak.categoryKey(r.categories[0])); assertEquals("bot", Leak.categoryKey(r.categories[1]))
        assertEquals(Leak.Status.SAFE, Leak.parse("""{"status":"safe","events":[]}""")!!.status)
        assertNull(Leak.parse("""{"status":"maybe"}""")); assertNull(Leak.parse("nada"))
    }
}
