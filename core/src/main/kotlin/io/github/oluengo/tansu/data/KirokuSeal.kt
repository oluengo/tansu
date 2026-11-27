package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.NostrJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Copias de Kiroku v3: cada parte va cifrada con NIP-44 y, dentro, con la clave propia de Kiroku
 * (el mismo formato que `terminal/core/cipher.py` y `flutter/lib/core/cipher.dart`):
 *
 * - El JSON de la parte lleva `"v": 3` y `"sealed": "BITACORA-CIFRADO 1\n<base64>"`, donde el base64 es
 *   nonce (12) + AES-256-GCM(clave maestra, gzip(JSON de los archivos)) + etiqueta (16).
 * - La clave maestra va en la parte «Claves del cifrado» (`kiroku/.bitacora`, sin la capa propia):
 *   su archivo `.bitacora/cifrado.json` la guarda cifrada con la contraseña (y, si hay, con la llave de
 *   repuesto): PBKDF2-SHA256(contraseña, salt, iterations) → AES-256-GCM.
 *
 * Tansu solo lee: la contraseña y la clave maestra viven en memoria; nada se guarda ni se publica.
 */
object KirokuSeal {
    const val MAGIC = "BITACORA-CIFRADO 1"
    const val KEYS_D = "kiroku/.bitacora"
    const val KEYS_FILE = ".bitacora/cifrado.json"

    class WrongPassword : Exception()

    private fun obj(text: String): JsonObject? = runCatching { NostrJson.parseToJsonElement(text).jsonObject }.getOrNull()

    /** El sobre protegido con contraseña de una parte v3 (texto ya sin NIP-44), o null si no lo es. */
    fun sealedOf(text: String): String? =
        obj(text)?.get("sealed")?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.startsWith(MAGIC) }

    fun isSealed(text: String) = sealedOf(text) != null

    /** El `cifrado.json` dentro del texto de la parte «Claves del cifrado». */
    fun keysFile(keysPartText: String): String? =
        obj(keysPartText)?.get("files")?.let { runCatching { it.jsonObject[KEYS_FILE]?.jsonPrimitive?.contentOrNull }.getOrNull() }

    /** Contraseña (o llave de repuesto) → clave maestra. Lanza [WrongPassword] si no vale. */
    fun unlock(cifradoJson: String, secret: String): ByteArray {
        val cfg = obj(cifradoJson) ?: throw IllegalArgumentException("cifrado.json ilegible")
        val iterations = (cfg["iterations"] as? JsonPrimitive)?.intOrNull ?: 200_000
        for ((field, s) in listOf("password" to secret, "recovery" to normRecovery(secret))) {
            val w = cfg[field] as? JsonObject ?: continue
            val salt = (w["salt"] as? JsonPrimitive)?.contentOrNull ?: continue
            val key = (w["key"] as? JsonPrimitive)?.contentOrNull ?: continue
            runCatching { return openSealed(pbkdf2(s, Base64.getDecoder().decode(salt), iterations), Base64.getDecoder().decode(key)) }
        }
        throw WrongPassword()
    }

    /** Abre el sobre: el JSON de los archivos de la parte. Lanza si la clave no es la de esta copia. */
    fun unseal(master: ByteArray, sealed: String): String {
        val body = Base64.getDecoder().decode(sealed.removePrefix(MAGIC).filterNot { it.isWhitespace() })
        val zipped = openSealed(master, body)
        return GZIPInputStream(ByteArrayInputStream(zipped)).use { String(it.readBytes(), Charsets.UTF_8) }
    }

    /** El texto a mostrar: el JSON de la parte con `files` (abiertos) en lugar de `sealed`. */
    fun opened(text: String, master: ByteArray): String {
        val o = obj(text) ?: throw IllegalArgumentException("parte ilegible")
        val sealed = sealedOf(text) ?: return text
        val files = NostrJson.parseToJsonElement(unseal(master, sealed))
        val out = JsonObject(o.filterKeys { it != "sealed" } + ("files" to files))
        return out.toString()
    }

    private fun normRecovery(code: String) = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    private fun openSealed(key: ByteArray, data: ByteArray): ByteArray {
        require(data.size >= 28) { "cifrado incompleto" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    /** PBKDF2-HMAC-SHA256 (32 bytes), con la contraseña en UTF-8 como hashlib.pbkdf2_hmac. */
    fun pbkdf2(secret: String, salt: ByteArray, iterations: Int): ByteArray {
        require(secret.isNotEmpty()) { "contraseña vacía" }
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val t = u.copyOf()
        repeat(iterations - 1) { u = mac.doFinal(u); for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte() }
        return t
    }
}
