package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.crypto.Nip44
import io.github.oluengo.tansu.crypto.Secp256k1
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.hexToBytes
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Con la copia de prueba de Kiroku (flutter/test/fixtures/nostr_py/backup_v3.json, hecha por la versión de terminal). */
class KirokuSealTest {
    private val fx = NostrJson.parseToJsonElement(javaClass.getResource("/kiroku_backup_v3.json")!!.readText()).jsonObject
    private val sk = fx["account_sk"]!!.jsonPrimitive.content.hexToBytes()
    private val ck = Nip44.conversationKey(sk, Secp256k1.pubkey(sk))
    private val password = fx["password"]!!.jsonPrimitive.content
    private val events = fx["events"]!!.jsonArray.map { Event.fromJson(it)!! }
    private val entries = AppData.group(events)

    /** Lo que Tansu tiene tras quitar NIP-44 (y unir las partes, si las hay). */
    private fun text(d: String): String {
        val e = entries.first { it.d == d }
        val first = Nip44.decrypt(e.main.content, ck)
        return if (!e.chunked) first else AppData.gunzipB64(e.parts.joinToString("") { Nip44.decrypt(it.content, ck) })
    }

    @Test fun reconoceLasPartesProtegidas() {
        assertTrue(KirokuSeal.isSealed(text("kiroku/tasks")))
        assertTrue(KirokuSeal.isSealed(text("kiroku/notes")))
        assertFalse(KirokuSeal.isSealed(text(KirokuSeal.KEYS_D)))       // las claves van sin la capa propia
        assertFalse(KirokuSeal.isSealed("""{"files":{}}"""))
        assertFalse(KirokuSeal.isSealed("no es json"))
    }

    @Test fun abreConLaContraseña() {
        val cfg = KirokuSeal.keysFile(text(KirokuSeal.KEYS_D))
        assertNotNull(cfg)
        val master = KirokuSeal.unlock(cfg!!, password)
        val expected = fx["files"]!!.jsonObject
        for (d in listOf("kiroku/tasks", "kiroku/notes")) {
            val opened = NostrJson.parseToJsonElement(KirokuSeal.opened(text(d), master)).jsonObject
            assertFalse(opened.containsKey("sealed"))
            assertEquals(3, opened["v"]!!.jsonPrimitive.content.toInt())
            val files = opened["files"]!!.jsonObject
            for ((k, v) in files) assertEquals(k, expected[k]!!.jsonPrimitive.content, v.jsonPrimitive.content)
        }
    }

    @Test fun contraseñaMala() {
        val cfg = KirokuSeal.keysFile(text(KirokuSeal.KEYS_D))!!
        try { KirokuSeal.unlock(cfg, "otra"); fail() } catch (_: KirokuSeal.WrongPassword) {}
    }

    @Test fun pbkdf2ComoPython() {
        // hashlib.pbkdf2_hmac("sha256", b"password", b"salt", 2, 32) (RFC 7914 / vectores conocidos)
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
            KirokuSeal.pbkdf2("password", "salt".toByteArray(), 2).joinToString("") { "%02x".format(it) })
    }
}
