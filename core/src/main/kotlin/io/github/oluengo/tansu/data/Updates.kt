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

    data class Release(val version: String, val url: String)

    /** «v0.5.0» → 0.5.0; beta: «Tansu Beta 0.5.0-beta.12» → 0.5.0-beta.12. */
    fun parse(json: String, beta: Boolean): Release? = runCatching {
        val o = NostrJson.parseToJsonElement(json).jsonObject
        val url = o["html_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val v = if (beta) o["name"]?.jsonPrimitive?.contentOrNull?.trim()?.substringAfterLast(' ')
        else o["tag_name"]?.jsonPrimitive?.contentOrNull?.removePrefix("v")
        v?.takeIf { key(it) != null }?.let { Release(it, url) }
    }.getOrNull()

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
