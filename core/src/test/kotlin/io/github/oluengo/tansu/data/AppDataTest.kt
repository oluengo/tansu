package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.crypto.Nip04
import io.github.oluengo.tansu.crypto.Nip44
import io.github.oluengo.tansu.crypto.Secp256k1
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.Kinds
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.RelayPool
import io.github.oluengo.tansu.nostr.hexToBytes
import io.github.oluengo.tansu.nostr.toHex
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Cripto local con una clave de prueba (en la app la ponen Amber o el bunker). */
private class LocalCrypto(private val sk: ByteArray) : AccountCrypto {
    override val pubkey: String = Secp256k1.pubkey(sk).toHex()
    private fun ck(peer: String) = Nip44.conversationKey(sk, peer.hexToBytes())
    override suspend fun sign(unsigned: Event) = EventSigning.sign(unsigned.kind, unsigned.tags, unsigned.content, sk, unsigned.createdAt)
    override suspend fun nip44Encrypt(plain: String, peer: String) = Nip44.encrypt(plain, ck(peer))
    override suspend fun nip44Decrypt(cipher: String, peer: String) = Nip44.decrypt(cipher, ck(peer))
    override suspend fun nip04Decrypt(cipher: String, peer: String) = Nip04.decrypt(cipher, sk, peer.hexToBytes())
}

class AppDataTest {
    private val sk = ByteArray(32) { (it + 7).toByte() }
    private val crypto = LocalCrypto(sk)
    private val vault = Vault(RelayPool(okhttp3.OkHttpClient()))

    private fun ev(d: String, content: String, at: Long = 100) =
        EventSigning.sign(Kinds.APP_DATA, listOf(listOf("d", d)), content, sk, at)

    @Test fun agrupaPorAppYUnePartes() {
        val list = AppData.group(
            listOf(
                ev("wavestr/favorites", "{}"), ev("usus/backup", "{}"), ev("usus/backup/0", "a"), ev("usus/backup/1", "b"),
                ev("ajustes", "{}"), ev("usus/backup", "{}", at = 50), ev("otra/3", "x"),
            )
        )
        assertEquals(listOf("otra/3", "usus/backup", "wavestr/favorites", "ajustes"), list.map { it.d })
        val usus = list.first { it.d == "usus/backup" }
        assertTrue(usus.chunked)
        assertEquals(listOf("usus/backup/0", "usus/backup/1"), usus.parts.map { it.tag("d") })
        assertEquals(100, usus.main.createdAt)
        assertEquals("favorites", list.first { it.app == "wavestr" }.name)
        assertEquals("", list.last().app)
        // «otra/3» no tiene índice «otra»: es una entrada normal de la app «otra».
        assertFalse(list.first().chunked)
    }

    @Test fun comparaVersiones() = runTest {
        val viejo = ev("wavestr/favorites", crypto.nip44Encrypt("""{"tema":"claro"}""", crypto.pubkey), at = 50)
        val nuevo = ev("wavestr/favorites", crypto.nip44Encrypt("""{"tema":"oscuro"}""", crypto.pubkey), at = 100)
        val a = vault.comparable(listOf(viejo), crypto); val b = vault.comparable(listOf(nuevo), crypto)
        assertEquals(listOf(Diff.Field("tema", Diff.Kind.CHANGED, "claro", "oscuro")), Diff.fields(a, b))
        val lista = EventSigning.sign(10000, listOf(listOf("p", "ab")), crypto.nip44Encrypt("""[["p","cd"]]""", crypto.pubkey), sk, 100)
        assertEquals("""{"public":[["p","ab"]],"private":[["p","cd"]]}""", vault.comparable(listOf(lista), crypto))
    }

    @Test fun detectaElCifrado() {
        val nip44 = Nip44.encrypt("hola", Nip44.conversationKey(sk, crypto.pubkey.hexToBytes()))
        assertEquals(Encoding.NIP44, detectEncoding(nip44))
        assertEquals(Encoding.NIP04, detectEncoding(Nip04.encrypt("hola", sk, crypto.pubkey.hexToBytes())))
        assertEquals(Encoding.PLAIN, detectEncoding("{\"a\":1}"))
        assertEquals(Encoding.EMPTY, detectEncoding(" "))
    }

    @Test fun gzipYPartes() {
        val text = (1..5000).joinToString(",") { "\"ejercicio $it\"" }
        val z = AppData.gzipB64(text)
        assertEquals(text, AppData.gunzipB64(z))
        val parts = AppData.chunks("x".repeat(90_001))
        assertEquals(listOf(40_000, 40_000, 10_001), parts.map { it.length })
    }

    @Test fun copiaPorPartesIdaYVuelta() = runTest {
        // Contenido grande y poco comprimible para que salgan varias partes.
        val rnd = java.util.Random(1)
        val text = "{\"datos\":\"" + (1..120_000).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("") + "\"}"
        val manifest = buildJsonObject { put("v", 1); put("parts", 1); put("app", "3.7.0"); put("profile", "Oscar") }
        val old = AppData.group(listOf(ev("usus/backup", "{}", 50)) + (0 until 5).map { ev("usus/backup/$it", "x", 50) }).single()
        val (writes, extra) = vault.plan("usus/backup", text, manifest, old)
        assertEquals("usus/backup", writes.last().d)
        val n = writes.size - 1
        assertTrue(n >= 2)
        assertEquals((n until 5).map { "usus/backup/$it" }, extra)
        // Se cifra y firma como lo haría la app, y se vuelve a abrir.
        val events = writes.map { w -> ev(w.d, crypto.nip44Encrypt(w.plain, crypto.pubkey)) }
        val entry = AppData.group(events).single()
        assertEquals(n, entry.parts.size)
        val opened = vault.open(entry, crypto)
        assertEquals(text, opened.text)
        assertEquals("Oscar", opened.manifest!!["profile"]!!.jsonPrimitive.content)
        assertEquals(n.toString(), opened.manifest!!["parts"]!!.jsonPrimitive.content)
    }

    @Test fun entradaSimpleSinPartes() = runTest {
        val (writes, extra) = vault.plan("wavestr/favorites", "{\"v\":3}", null, null)
        assertEquals(listOf(Vault.Write("wavestr/favorites", "{\"v\":3}")), writes)
        assertTrue(extra.isEmpty())
        val e = AppData.group(listOf(ev("wavestr/favorites", crypto.nip44Encrypt("{\"v\":3}", crypto.pubkey)))).single()
        val o = vault.open(e, crypto)
        assertTrue(o.isJson)
        assertNull(o.manifest)
    }

    // ---------- TAN-012: escribir por partes sin romper nada ----------

    private fun evT(d: String, content: String, at: Long, extra: List<List<String>> = emptyList()) =
        EventSigning.sign(Kinds.APP_DATA, listOf(listOf("d", d)) + extra, content, sk, at)

    private suspend fun write(plan: List<Vault.Write>, at: Long) = plan.map { w -> evT(w.d, crypto.nip44Encrypt(w.plain, crypto.pubkey), at, w.extra) }

    private fun bigText(seed: Long): String {
        val rnd = java.util.Random(seed)
        return "{\"datos\":\"" + (1..120_000).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("") + "\"}"
    }
    private val manifest = buildJsonObject { put("v", 2); put("parts", 1) }

    @Test fun formatoNuevoConSet() {
        val evs = listOf(
            evT("usus/p/oscar/rut", "{}", 100, listOf(listOf("set", "a1b2c3d4"))),
            evT("usus/p/oscar/rut/a1b2c3d4/1", "b", 100), evT("usus/p/oscar/rut/a1b2c3d4/0", "a", 100),
            evT("usus/p/oscar/rut/0000beef/0", "viejo", 90), evT("usus/p/oscar/rut/0", "antiguo", 80),
            evT("usus/p/oscar/ent", "{}", 100), evT("usus/p/oscar/ent/0", "x", 100), evT("usus/p/oscar/ent/cafe1234/0", "cortada", 99),
        )
        val l = AppData.group(evs)
        assertEquals(listOf("usus/p/oscar/ent", "usus/p/oscar/rut").sorted(), l.map { it.d }.sorted())
        val rut = l.first { it.d.endsWith("rut") }
        assertEquals("a1b2c3d4", rut.set)
        assertEquals(listOf("usus/p/oscar/rut/a1b2c3d4/0", "usus/p/oscar/rut/a1b2c3d4/1"), rut.parts.map { it.tag("d") })
        assertEquals(setOf("usus/p/oscar/rut/0000beef/0", "usus/p/oscar/rut/0"), rut.leftovers.mapNotNull { it.tag("d") }.toSet())
        // Sin «set»: d/0…N como siempre; las de un id, restos
        val ent = l.first { it.d.endsWith("ent") }
        assertNull(ent.set); assertEquals(listOf("usus/p/oscar/ent/0"), ent.parts.map { it.tag("d") })
        assertEquals(listOf("usus/p/oscar/ent/cafe1234/0"), ent.leftovers.mapNotNull { it.tag("d") })
        assertTrue(AppData.newSetId("a1b2c3d4").matches(Regex("^[0-9a-f]{8}$")))
    }

    /** El fallo de la auditoría: en el formato antiguo, si se corta a medias quedan partes nuevas y viejas mezcladas. */
    @Test fun formatoAntiguoCortadoNoSeAbre() = runTest {
        val d = "usus/backup"
        val oldPlan = vault.plan(d, bigText(1), manifest, null).first
        val oldEvs = write(oldPlan, 100)
        val old = AppData.group(oldEvs).single()
        assertEquals(bigText(1), vault.open(old, crypto).text)
        val (writes, _) = vault.plan(d, bigText(2), manifest, old)
        // Se corta tras publicar 2 partes
        val cut = write(writes.take(2), vault.writeAt(100, old))
        val after = AppData.group(oldEvs + cut).single()
        assertTrue(runCatching { vault.open(after, crypto) }.isFailure)
    }

    /** Formato nuevo: si se corta, la copia anterior sigue entera; si acaba, solo valen las partes nuevas y se borran las viejas. */
    @Test fun formatoNuevoCortadoSigueEntero() = runTest {
        val d = "usus/p/oscar/rut"
        val p1 = vault.plan(d, bigText(1), manifest, null, "11111111").first
        val oldEvs = write(p1, 100)
        val old = AppData.group(oldEvs).single()
        assertEquals("11111111", old.set)
        val (writes, del) = vault.plan(d, bigText(2), manifest, old, "22222222")
        assertEquals("usus/p/oscar/rut", writes.last().d); assertEquals(listOf(listOf("set", "22222222")), writes.last().extra)
        assertTrue(writes.dropLast(1).all { it.d.startsWith("$d/22222222/") })
        assertEquals(old.parts.map { it.tag("d") }.toSet(), del.toSet())
        val at = vault.writeAt(100, old)
        val cut = write(writes.take(2), at)
        val afterCut = AppData.group(oldEvs + cut).single()
        assertEquals(bigText(1), vault.open(afterCut, crypto).text)
        assertEquals(2, afterCut.leftovers.size)
        val done = AppData.group(oldEvs + write(writes, at)).single()
        assertEquals("22222222", done.set); assertEquals(bigText(2), vault.open(done, crypto).text)
    }

    @Test fun fechaDespuesDeLaAnterior() {
        val old = AppData.group(listOf(evT("x/y", "{}", 5_000_000_000), evT("x/y/0", "a", 4_000_000_000))).single()
        assertEquals(5_000_000_001, vault.writeAt(1_000, old)); assertEquals(1_000, vault.writeAt(1_000, null))
    }

    @Test fun etiquetasDeBorrado() {
        val e = AppData.group(listOf(ev("usus/backup", "{}"), ev("usus/backup/0", "a"))).single()
        val tags = AppData.deletionTags(e.events)
        assertEquals(5, tags.size)
        assertTrue(tags.contains(listOf("a", "30078:${crypto.pubkey}:usus/backup/0")))
        assertEquals(listOf("k", "30078"), tags.last())
    }

    @Test fun listasPrivadas() {
        assertEquals(listOf(listOf("p", "abc"), listOf("t", "nostr")), Lists.parsePrivate("[[\"p\",\"abc\"],[\"t\",\"nostr\"],[\"x\"]]"))
        assertNull(Lists.parsePrivate("no"))
    }

    @Test fun editarListaSinHacerNadaPublico() {
        val e = EventSigning.sign(30003, listOf(listOf("d", "leer"), listOf("title", "Para leer"), listOf("e", "x1"), listOf("t", "nostr")), "", sk, 10)
        assertEquals(listOf(listOf("d", "leer"), listOf("title", "Para leer")), Lists.metaTags(e))
        assertTrue(Lists.onlyRemovesPublic(e, listOf(listOf("t", "nostr"))))
        assertTrue(Lists.onlyRemovesPublic(e, emptyList()))
        assertFalse(Lists.onlyRemovesPublic(e, listOf(listOf("t", "nostr"), listOf("p", "nuevo"))))
        assertFalse(Lists.onlyRemovesPublic(e, listOf(listOf("t", "nostr"), listOf("t", "nostr"))))
        val priv = listOf(listOf("p", "abc", "wss://r"), listOf("word", "spam"))
        assertEquals(priv, Lists.parsePrivate(Lists.privateJson(priv)))
    }

    @Test fun dondeEstaCadaDato() {
        val viejo = ev("usus/backup", "a", at = 50)
        val e = AppData.group(listOf(ev("usus/backup", "x", at = 100), ev("usus/backup/0", "y"))).single()
        val idx = { list: List<io.github.oluengo.tansu.nostr.Event> -> list.associate { it.address to (it.id to it.createdAt) } }
        val snap = Snapshot(
            crypto.pubkey, listOf("wss://a", "wss://b", "wss://c", "wss://d", "wss://e"), listOf(e), emptyList(), 0,
            reached = setOf("wss://a", "wss://b", "wss://c", "wss://d"),
            index = mapOf("wss://a" to idx(e.events), "wss://b" to idx(listOf(viejo, e.parts[0])), "wss://c" to emptyMap(), "wss://d" to idx(e.parts)),
        )
        val c = snap.copies(e.events).associate { it.relay to it.state }
        assertEquals(RelayCopy.State.CURRENT, c["wss://a"])
        assertEquals(RelayCopy.State.OLDER, c["wss://b"])
        assertEquals(RelayCopy.State.MISSING, c["wss://c"])
        assertEquals(RelayCopy.State.PARTIAL, c["wss://d"])
        assertEquals(RelayCopy.State.UNKNOWN, c["wss://e"])
        assertEquals(50L, snap.copies(e.events).first { it.relay == "wss://b" }.olderAt)
    }

    @Test fun papelera() {
        val f = File.createTempFile("trash", ".json").also { it.delete() }
        val t = Trash(f)
        val e = AppData.group(listOf(ev("wavestr/favorites", "x"))).single()
        val item = t.add(crypto.pubkey, e)
        assertEquals(1, Trash(f).of(crypto.pubkey).size)
        assertEquals(e.main, Trash(f).all().single().events.single())
        t.remove(item.id)
        assertTrue(t.all().isEmpty())
        assertTrue(NostrJson.parseToJsonElement(f.readText()).toString() == "[]")
    }
}
