package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.NostrJson
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Aviso de versiones nuevas (TAN-008, solo el APK). La estable mira la última release estable de GitHub;
 * la beta, la release «tansu-beta». Cada una avisa solo de lo suyo. No se envía ningún dato del usuario.
 */
object Updates {
    const val STABLE_URL = "https://api.github.com/repos/oluengo/tansu/releases/latest"
    const val BETA_URL = "https://api.github.com/repos/oluengo/tansu/releases/tags/tansu-beta"
    const val DAY_MS = 24 * 3600 * 1000L

    /**
     * Una release: [url] es su página (novedades); [apk], el APK de su canal (tansu-X.apk o tansu-beta-X.apk),
     * con su tamaño y su SHA-256 si GitHub lo publica («digest» del archivo).
     */
    data class Release(val version: String, val url: String, val apk: String? = null, val size: Long? = null, val sha256: String? = null)

    const val DOWNLOADS = "https://github.com/oluengo/tansu/releases/download/"

    /** «v0.5.0» → 0.5.0; beta: «Tansu Beta 0.5.0-beta.12» → 0.5.0-beta.12. */
    fun parse(json: String, beta: Boolean): Release? = runCatching {
        val o = NostrJson.parseToJsonElement(json).jsonObject
        val url = o["html_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val v = if (beta) o["name"]?.jsonPrimitive?.contentOrNull?.trim()?.substringAfterLast(' ')
        else o["tag_name"]?.jsonPrimitive?.contentOrNull?.removePrefix("v")
        v?.takeIf { key(it) != null }?.let { ver ->
            // Solo el APK de este canal y de esta versión, y solo descargado de las releases de Tansu en GitHub
            val name = (if (beta) "tansu-beta-" else "tansu-") + ver + ".apk"
            val asset = (o["assets"] as? kotlinx.serialization.json.JsonArray)?.map { it.jsonObject }?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull == name }
            val dl = asset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith(DOWNLOADS) && it.endsWith("/$name") }
            val sha = asset?.get("digest")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()?.takeIf { Regex("^[0-9a-f]{64}$").matches(it) }
            Release(ver, url, dl, asset?.get("size")?.jsonPrimitive?.contentOrNull?.toLongOrNull()?.takeIf { dl != null }, sha?.takeIf { dl != null })
        }
    }.getOrNull()

    /** ¿Se puede instalar? Mismo certificado que la app instalada (ninguno vacío) y, si la release lo publica, mismo SHA-256 del archivo. */
    fun signatureOk(installed: Set<String>, apk: Set<String>): Boolean = installed.isNotEmpty() && apk.isNotEmpty() && installed == apk
    fun digestOk(expected: String?, actual: String): Boolean = expected == null || expected.equals(actual, ignoreCase = true)

    /** Números de la versión: 0.5.0-beta.12 → [0, 5, 0, 12]; estable → [x, y, z, ∞]. */
    private fun key(v: String): List<Long>? {
        val m = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?$""").matchEntire(v.trim()) ?: return null
        return listOf(m.groupValues[1].toLong(), m.groupValues[2].toLong(), m.groupValues[3].toLong(), m.groupValues[4].toLongOrNull() ?: Long.MAX_VALUE)
    }

    /** ¿[remote] es más nueva que [installed]? */
    fun newer(remote: String, installed: String): Boolean {
        val a = key(remote) ?: return false
        val b = key(installed.substringBefore("-debug")) ?: return false
        for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    /** ¿Toca mirar? Como mucho una vez al día y solo con el aviso activado. */
    fun due(enabled: Boolean, lastCheck: Long, now: Long): Boolean = enabled && now - lastCheck >= DAY_MS
}
