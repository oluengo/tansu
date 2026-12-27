package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.EventSigning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTest {
    private fun sk(b: Int) = ByteArray(32) { b.toByte() }
    private val me = sk(0x7f)
    private val pk = EventSigning.sign(1, emptyList(), "", me, 1).pubkey
    private val a = "aa".repeat(32); private val b = "bb".repeat(32); private val c = "cc".repeat(32)
    private fun follows(at: Long, vararg p: String, key: ByteArray = me) = EventSigning.sign(3, p.map { listOf("p", it) }, "", key, at)

    @Test fun perfilCompleto() {
        val e = EventSigning.sign(0, emptyList(), """{"name":"ana","display_name":"Ana","about":"Dev\nnostr","picture":"https://x/a.png","banner":"http://x/b.png","website":"ana.example","lud16":"ana@getalby.com","nip05":5}""", me, 1_766_000_000)
        val p = People.profile(e)
        assertEquals("Ana", p.shown); assertEquals("ana", p.name); assertEquals("https://x/a.png", p.picture)
        assertNull("portada solo por https://", p.banner); assertNull("NIP-05 raro: se ignora", p.nip05)
        assertEquals("https://ana.example", People.websiteUrl(p.website)); assertNull(People.websiteUrl("no es web"))
        val row = People.csvRow(a, p, false, "mutual")
        assertTrue(row.startsWith("ana,Ana,npub1")); assertTrue(row.contains(",Dev nostr,https://x/a.png,,ana.example,ana@getalby.com,mutual,2025-12-17"))
        assertEquals("\"a,\"\"b\"\"\"", People.csvCell("a,\"b\""))
        assertEquals("'=HYPERLINK(1)", People.csvCell("=HYPERLINK(1)")); assertEquals("'+1", People.csvCell("+1")); assertEquals("'@x", People.csvCell("@x"))
        assertEquals("'-2", People.csvCell("-2")); assertEquals("\"'=a,b\"", People.csvCell("=a,b")); assertEquals("ana", People.csvCell("ana"))
        assertEquals(13, People.CSV_HEAD.split(",").size)
    }

    /** TAN-014: un perfil o lista NIP-65 sin firma válida no cuenta, aunque sea más reciente. */
    @Test fun soloFirmados() {
        val good = EventSigning.sign(0, emptyList(), """{"name":"buena"}""", me, 100)
        val fake = good.copy(createdAt = 200, content = """{"name":"falsa"}""")
        assertEquals("buena", Vault.latestSigned(listOf(fake, good))[pk]?.let { People.profile(it).name })
        assertNull(Vault.latestSigned(listOf(fake))[pk])
        val r1 = EventSigning.sign(10002, listOf(listOf("r", "wss://a.io")), "", me, 100)
        val r2 = r1.copy(createdAt = 300, tags = listOf(listOf("r", "wss://malo.io")))
        assertEquals(r1, Vault.latestSigned(listOf(r2, r1))[pk])
    }

    @Test fun relesQueUsa() {
        val e = EventSigning.sign(10002, listOf(listOf("r", "wss://a.io/"), listOf("r", "wss://b.io", "read"), listOf("r", "wss://c.io", "write"), listOf("r", "https://no"), listOf("r", "wss://b.io", "write")), "", me, 1)
        assertEquals(listOf(People.RelayUse("wss://a.io", true, true), People.RelayUse("wss://b.io", true, true), People.RelayUse("wss://c.io", false, true)), People.nip65(e))
    }

    @Test fun versionesYRestaurar() {
        val old = follows(100, a, b, c)
        val cur = follows(200, a, "npub1mal", b.uppercase())
        val d = People.diff(old, cur)
        assertEquals(listOf(c), d.missing); assertEquals(emptyList<String>(), d.extra); assertEquals(3, d.size)
        // Añadir solo las que faltan: la actual tal cual y la que falta, sin quitar a nadie
        val add = People.restoreTags(old, cur, addOnly = true)
        assertEquals(cur.tags + listOf(listOf("p", c)), add)
        assertEquals(old.tags, People.restoreTags(old, cur, addOnly = false))
        assertEquals(201, People.restoreAt(150, cur)); assertEquals(300, People.restoreAt(300, cur))
        assertFalse(People.resendAsIs(old, cur)); assertTrue(People.resendAsIs(cur, cur)); assertTrue(People.resendAsIs(old, null))
    }

    @Test fun archivoDeLaLista() {
        val cur = follows(200, a)
        assertEquals(cur.id, People.parseFollowFile(cur.toJson().toString(), pk)?.id)
        assertEquals(cur.id, People.parseFollowFile("[" + follows(100, b).toJson() + "," + cur.toJson() + "]", pk)?.id)
        assertNull("de otra cuenta", People.parseFollowFile(follows(1, a, key = sk(3)).toJson().toString(), pk))
        val forged = cur.copy(tags = listOf(listOf("p", b)))
        assertNull("firma que no vale", People.parseFollowFile(forged.toJson().toString(), pk))
        assertNull(People.parseFollowFile("no es json", pk))
    }
}
