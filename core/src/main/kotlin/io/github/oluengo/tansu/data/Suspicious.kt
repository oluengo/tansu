package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.NostrJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * TAN-007 · «¿Clave filtrada?» con el servicio de BigBrotr (NIP-90: petición 5300, respuesta 6300 cifrada con NIP-44).
 * Nunca se pide la nsec: firma y descifra el firmante de la cuenta.
 */
object Leak {
    /** npub1jry923t9zkmqf0m2h99tlg3ak3xumg2h990ql3kujs5eher48v9qhv3ht5 */
    const val SERVICE = "90c8552ad1616c24f6aba95abf447b5626e6945728b83fc6dc53932be3ea758a"
    val RELAYS = listOf("wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net", "wss://relay.mostr.pub")
    const val REQUEST = 5300
    const val RESPONSE = 6300
    const val TIMEOUT_S = 60L

    fun requestTags(): List<List<String>> = listOf(listOf("p", SERVICE), listOf("relays") + RELAYS)

    enum class Status { SAFE, LEAKED }
    data class Result(val status: Status, val categories: List<String>, val events: List<Event>)

    /** La respuesta ya descifrada. null si no se entiende (no se da nada por bueno). */
    fun parse(plain: String): Result? = runCatching {
        val o = NostrJson.parseToJsonElement(plain).jsonObject
        val status = when (o["status"]?.jsonPrimitive?.contentOrNull?.lowercase()) { "leaked" -> Status.LEAKED; "safe" -> Status.SAFE; else -> return null }
        val cats = o["categories"]?.let { c -> (c as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: c.jsonPrimitive.contentOrNull?.split('|') }
            .orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val evs = (o["events"] as? JsonArray).orEmpty().mapNotNull { Event.fromJson(it) }
        Result(status, cats, evs)
    }.getOrNull()

    /** Categoría en palabras normales: clave de texto (leak_c_…) o null (se enseña tal cual). */
    fun categoryKey(c: String): String? {
        val s = c.lowercase()
        return when {
            "profile" in s -> "profile"
            "bot" in s -> "bot"
            "dm" in s || "message" in s -> "dm"
            "note" in s || "content" in s || "post" in s -> "note"
            "tag" in s -> "tag"
            else -> null
        }
    }
}

/**
 * TAN-007 · «Actividad que quizá no es tuya»: pistas, no pruebas.
 * - Apps que no son «Mis apps» (etiqueta `client`; sin etiqueta no se avisa).
 * - Cambios de los últimos 7 días en perfil (0), seguidos (3) y relés (10002); borrados (5) y zaps enviados (9734).
 * Lo que la persona marca «Es mío» se guarda en el dispositivo ([State]); «Mis apps», cifrada en NIP-78 ([MyApps]).
 */
object Suspicious {
    const val RECENT_S = 7 * 24 * 3600L

    enum class Kind { APP, PROFILE, FOLLOWS, RELAYS, DELETIONS, ZAPS }

    data class AppUse(val name: String, val n: Int, val first: Long, val last: Long)

    /** [key] estable para «Es mío»; [before]/[after]: recuentos (seguidos, relés) o campos cambiados del perfil. */
    data class Notice(
        val key: String, val kind: Kind, val events: List<Event>, val app: String? = null,
        val before: Int? = null, val after: Int? = null, val fields: List<String> = emptyList(), val sats: Long = 0,
    ) {
        val last: Long get() = events.maxOfOrNull { it.createdAt } ?: 0
    }

    /** Lo visto la última vez (para enseñar qué cambió) y lo ya marcado «Es mío». Solo en el dispositivo. */
    data class State(val ok: Map<String, String> = emptyMap(), val base: Map<Int, Base> = emptyMap()) {
        fun toJson(): String = buildJsonObject {
            put("ok", buildJsonObject { ok.forEach { (k, v) -> put(k, v) } })
            put("base", buildJsonObject { base.forEach { (k, b) -> put(k.toString(), b.toJson()) } })
        }.toString()

        companion object {
            fun parse(text: String?): State = runCatching {
                val o = NostrJson.parseToJsonElement(text!!).jsonObject
                State(
                    o["ok"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty(),
                    o["base"]?.jsonObject?.entries?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to Base.fromJson(v.jsonObject) } }?.toMap().orEmpty(),
                )
            }.getOrDefault(State())
        }
    }

    data class Base(val id: String, val n: Int = 0, val fields: Map<String, String> = emptyMap(), val items: Set<String> = emptySet()) {
        fun toJson(): JsonObject = buildJsonObject {
            put("id", id); put("n", n)
            put("fields", buildJsonObject { fields.forEach { (k, v) -> put(k, v) } })
            put("items", buildJsonArray { items.forEach { add(JsonPrimitive(it)) } })
        }

        companion object {
            fun fromJson(o: JsonObject) = Base(
                o["id"]?.jsonPrimitive?.content.orEmpty(), o["n"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                o["fields"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty(),
                (o["items"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }.toSet(),
            )
        }
    }

    private val PROFILE_FIELDS = listOf("name", "display_name", "picture", "banner", "about", "nip05", "lud16", "website")

    fun clientOf(e: Event): String? = e.tag("client")?.trim()?.takeIf { it.isNotEmpty() }?.take(60)

    /** Apps con las que está firmada la actividad, de la más usada a la menos. */
    fun apps(events: Collection<Event>): List<AppUse> = events.mapNotNull { e -> clientOf(e)?.let { it to e } }
        .groupBy({ it.first }, { it.second })
        .map { (name, l) -> AppUse(name, l.size, l.minOf { it.createdAt }, l.maxOf { it.createdAt }) }
        .sortedWith(compareByDescending<AppUse> { it.n }.thenBy { it.name.lowercase() })

    private fun profileFields(e: Event): Map<String, String> = runCatching {
        val o = NostrJson.parseToJsonElement(e.content).jsonObject
        PROFILE_FIELDS.mapNotNull { k -> o[k]?.jsonPrimitive?.contentOrNull?.let { k to it } }.toMap()
    }.getOrDefault(emptyMap())

    private fun relaysOf(e: Event): Set<String> = e.tagValues("r").map { it.trimEnd('/') }.toSet()

    fun baseOf(e: Event): Base = when (e.kind) {
        0 -> Base(e.id, fields = profileFields(e))
        3 -> Base(e.id, n = e.tagValues("p").toSet().size)
        10002 -> Base(e.id, n = relaysOf(e).size, items = relaysOf(e))
        else -> Base(e.id)
    }

    /**
     * Avisos para [events] (la actividad de la cuenta [pubkey]). [myApps] = null: aún no se ha elegido
     * (no se avisa de apps hasta entonces). [now] en segundos.
     */
    fun notices(events: Collection<Event>, pubkey: String, myApps: Set<String>?, state: State, now: Long): List<Notice> {
        val mine = events.filter { it.pubkey == pubkey }
        val since = now - RECENT_S
        val out = mutableListOf<Notice>()
        if (myApps != null) {
            val lower = myApps.map { it.lowercase() }.toSet()
            mine.filter { e -> clientOf(e)?.let { it.lowercase() !in lower } == true }.groupBy { clientOf(it)!! }.forEach { (app, l) ->
                val key = "app:${app.lowercase()}"
                if (state.ok[key] == null) out += Notice(key, Kind.APP, l.sortedByDescending { it.createdAt }, app = app)
            }
        }
        for ((kind, k) in listOf(0 to Kind.PROFILE, 3 to Kind.FOLLOWS, 10002 to Kind.RELAYS)) {
            val e = mine.filter { it.kind == kind && it.pubkey == pubkey }.maxByOrNull { it.createdAt } ?: continue
            if (e.createdAt < since || state.ok["k:$kind"] == e.id) continue
            val base = state.base[kind]?.takeIf { it.id != e.id }
            val cur = baseOf(e)
            out += when (kind) {
                0 -> Notice("k:0", k, listOf(e), fields = base?.let { b -> PROFILE_FIELDS.filter { b.fields[it] != cur.fields[it] } }.orEmpty())
                else -> Notice("k:$kind", k, listOf(e), before = base?.n, after = cur.n)
            }
        }
        for ((kind, k) in listOf(5 to Kind.DELETIONS, 9734 to Kind.ZAPS)) {
            val okAt = state.ok["k:$kind"]?.toLongOrNull() ?: 0
            val l = mine.filter { it.kind == kind && it.createdAt >= since && it.createdAt > okAt }.sortedByDescending { it.createdAt }
            if (l.isEmpty()) continue
            val sats = if (kind == 9734) l.sumOf { (it.tag("amount")?.toLongOrNull() ?: 0) / 1000 } else 0
            out += Notice("k:$kind", k, l, sats = sats)
        }
        return out.sortedByDescending { it.last }
    }

    /** «Es mío»: no vuelve a salir (para perfil, seguidos y relés, hasta que cambie otra vez). */
    fun dismiss(state: State, n: Notice): State = when (n.kind) {
        Kind.APP -> state.copy(ok = state.ok + (n.key to "1"))
        Kind.DELETIONS, Kind.ZAPS -> state.copy(ok = state.ok + (n.key to n.last.toString()))
        else -> n.events.first().let { e -> state.copy(ok = state.ok + (n.key to e.id), base = state.base + (e.kind to baseOf(e))) }
    }

    /** Guarda lo actual como «lo visto» la primera vez que se mira cada tipo (para enseñar después qué cambió). */
    fun remember(state: State, events: Collection<Event>, pubkey: String): State {
        var s = state
        for (kind in listOf(0, 3, 10002)) {
            if (s.base[kind] != null) continue
            val e = events.filter { it.kind == kind && it.pubkey == pubkey }.maxByOrNull { it.createdAt } ?: continue
            s = s.copy(base = s.base + (kind to baseOf(e)))
        }
        return s
    }
}

/** «Mis apps» (TAN-007), cifrada para la propia cuenta en NIP-78 (kind 30078) para servir igual en Android y en la web. */
object MyApps {
    const val D = "tansu/my-apps"

    fun encode(apps: Collection<String>): String = buildJsonObject {
        put("v", 1)
        put("apps", buildJsonArray { apps.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().forEach { add(JsonPrimitive(it)) } })
    }.toString()

    fun decode(plain: String?): Set<String>? = runCatching {
        (NostrJson.parseToJsonElement(plain!!).jsonObject["apps"] as JsonArray).map { it.jsonPrimitive.content }.toSet()
    }.getOrNull()
}
