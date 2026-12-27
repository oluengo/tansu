package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.Nip19
import io.github.oluengo.tansu.nostr.NostrJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Personas (pedido por Oscar el 26-12-2026; sin ID): todo el perfil de cada persona (para la ficha y el .csv), los relés
 * que usa (su NIP-65) y las versiones de tu lista de seguidos (kind 3): qué cambia y cómo restaurarla.
 * Lo mismo que hace la web (web/app.js), para que las dos den lo mismo.
 */
object People {
    /** Perfil completo (kind 0). Fotos y portada solo por https://. */
    data class Profile(
        val name: String?, val displayName: String?, val nip05: String?, val about: String,
        val picture: String?, val banner: String?, val website: String?, val lud16: String?, val createdAt: Long,
    ) { val shown: String? get() = displayName ?: name }

    fun profile(e: Event): Profile {
        val o = runCatching { NostrJson.parseToJsonElement(e.content) as? JsonObject }.getOrNull()
        fun s(k: String, max: Int) = (o?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
        fun https(k: String) = s(k, 500)?.takeIf { it.startsWith("https://", ignoreCase = true) }
        return Profile(s("name", 60), s("display_name", 60), s("nip05", 100), s("about", 600).orEmpty(), https("picture"), https("banner"), s("website", 200), s("lud16", 120), e.createdAt)
    }

    /** La web del perfil como enlace (con https:// si no lo lleva); null si no parece una web. */
    fun websiteUrl(v: String?): String? {
        val t = v?.trim().orEmpty()
        return when {
            Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(t) -> t
            Regex("""^[a-z0-9.-]+\.[a-z]{2,}(/\S*)?$""", RegexOption.IGNORE_CASE).matches(t) -> "https://$t"
            else -> null
        }
    }

    /** Un relé de la lista NIP-65 de alguien: lee, escribe o las dos. */
    data class RelayUse(val url: String, val read: Boolean, val write: Boolean)

    fun nip65(e: Event): List<RelayUse> {
        val m = LinkedHashMap<String, RelayUse>()
        for (t in e.tags) {
            if (t.size < 2 || t[0] != "r" || !Regex("^wss?://", RegexOption.IGNORE_CASE).containsMatchIn(t[1])) continue
            val u = t[1].trim().trimEnd('/')
            val o = m[u] ?: RelayUse(u, read = false, write = false)
            m[u] = when (t.getOrNull(2)) { "read" -> o.copy(read = true); "write" -> o.copy(write = true); else -> o.copy(read = true, write = true) }
        }
        return m.values.take(30)
    }

    // ---------- Versiones de tu lista de seguidos ----------

    /** Claves de la lista (solo las válidas, en minúscula). */
    fun keys(e: Event?): Set<String> = e?.tagValues("p")?.map { it.trim().lowercase() }?.filter { Nip19.isHex64(it) }?.toSet().orEmpty()

    /** Respecto a la actual: las que tiene [v] y faltan en la actual, y las que tiene la actual y no [v]. */
    data class Diff(val missing: List<String>, val extra: List<String>, val size: Int)

    fun diff(v: Event, current: Event?): Diff {
        val a = keys(v); val b = keys(current)
        return Diff(a.filter { it !in b }, b.filter { it !in a }, a.size)
    }

    /** Si [file] se puede reenviar tal cual: es la lista actual o una más nueva (ya firmada; no hace falta firmar otra). */
    fun resendAsIs(file: Event, current: Event?): Boolean = current == null || file.id == current.id || file.createdAt > current.createdAt

    /** Etiquetas de la lista nueva: toda la versión, o la actual más solo las que faltan (sin quitar a nadie). */
    fun restoreTags(v: Event, current: Event?, addOnly: Boolean): List<List<String>> {
        if (!addOnly) return v.tags
        val miss = diff(v, current).missing.toSet()
        val seen = HashSet<String>()
        return current?.tags.orEmpty() + v.tags.filter { it.size > 1 && it[0] == "p" && it[1].trim().lowercase().let { k -> k in miss && seen.add(k) } }
    }

    /** Fecha de la lista nueva: ahora, y siempre después de la actual (si no, los relés se quedarían con la otra). */
    fun restoreAt(now: Long, current: Event?): Long = maxOf(now, (current?.createdAt ?: 0) + 1)

    /** Lee un archivo con tu lista: un evento kind 3 de [pubkey] con firma válida (o una lista / .jsonl con alguno; el más nuevo). */
    fun parseFollowFile(text: String, pubkey: String, verify: (Event) -> Boolean = EventSigning::verify): Event? {
        val t = text.trim()
        val raw: List<Event?> = runCatching {
            when (val j = NostrJson.parseToJsonElement(t)) {
                is JsonArray -> j.map { Event.fromJson(it) }
                else -> listOf(Event.fromJson(j))
            }
        }.getOrElse { t.lines().filter { it.isNotBlank() }.map { Event.fromJson(it) } }
        return raw.filterNotNull().filter { it.kind == 3 && it.pubkey == pubkey && verify(it) }.maxByOrNull { it.createdAt }
    }

    // ---------- .csv con todo el perfil ----------

    const val CSV_HEAD = "name,display_name,npub,pubkey_hex,nip05,nip05_ok,about,picture,banner,website,lud16,relation,profile_date"

    /** Celda CSV. TAN-017: lo que empieza por = + - @ o tabulador lleva «'» delante, para que una hoja de cálculo no lo tome por fórmula. */
    fun csvCell(v0: String): String {
        val v = if (v0.isNotEmpty() && v0[0] in "=+-@\t\r") "'$v0" else v0
        return if (Regex("[\",\n;]").containsMatchIn(v)) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    fun csvRow(pk: String, p: Profile?, nip05ok: Boolean, relation: String): String = listOf(
        p?.name.orEmpty(), p?.displayName.orEmpty(), Nip19.hexToNpub(pk), pk, p?.nip05?.removePrefix("_@").orEmpty(),
        if (p?.nip05 == null) "" else if (nip05ok) "yes" else "no", p?.about.orEmpty().replace(Regex("\r?\n"), " "),
        p?.picture.orEmpty(), p?.banner.orEmpty(), p?.website.orEmpty(), p?.lud16.orEmpty(), relation,
        p?.createdAt?.takeIf { it > 0 }?.let { java.time.Instant.ofEpochSecond(it).toString().take(10) }.orEmpty(),
    ).joinToString(",") { csvCell(it) }
}
