package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.Kinds
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.RelayPool
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Actividad (TAN-006): todo lo firmado por la cuenta, en 5 grupos y sus carpetas. Igual que la web (app.js).
 * Los datos de apps (30078) y las listas NIP-51 siguen en «Datos»; aquí va lo demás.
 */
object Activity {
    /** Una carpeta y sus kinds (null = «otros tipos»: lo que no tiene carpeta propia). */
    data class Folder(val key: String, val kinds: List<Int>?)

    val GROUPS: List<Pair<String, List<Folder>>> = listOf(
        "pub" to listOf(Folder("notes", listOf(1)), Folder("articles", listOf(30023, 30024)), Folder("media", listOf(1063, 20, 21, 22))),
        "inter" to listOf(Folder("reposts", listOf(6, 16)), Folder("reactions", listOf(7)), Folder("zaps", listOf(Kinds.ZAP_REQUEST))),
        "priv" to listOf(Folder("dms", listOf(4, 1059))),
        "acct" to listOf(Folder("account", listOf(0, 3, 10002, 10050))),
        "sys" to listOf(Folder("deletions", listOf(Kinds.DELETION)), Folder("other", null)),
    )
    val FOLDERS: List<Folder> = GROUPS.flatMap { it.second }

    /** Reemplazables (0, 3, 10000–19999) y direccionables (30000–39999): se identifican por dirección, no por id. */
    fun isRepl(kind: Int): Boolean = kind == 0 || kind == 3 || kind in 10000..19999 || kind in 30000..39999

    fun folderOf(e: Event): String = FOLDERS.firstOrNull { f -> f.kinds?.contains(e.kind) == true }?.key ?: "other"

    /** Lo que va en Actividad: no los datos de apps ni las listas (salvo el buzón 10050, que también es «de la cuenta»). */
    fun isActKind(kind: Int): Boolean = kind != Kinds.APP_DATA && (kind !in Lists.KINDS || kind == 10050)

    fun isReply(e: Event): Boolean = e.kind == 1 && e.tags.any { it.firstOrNull() == "e" }

    /** Datos de apps o listas sin cifrar: nunca se reenvían. La actividad pública sí, tal cual (ya firmada). */
    fun noResend(events: List<Event>): Boolean =
        events.any { (it.kind == Kinds.APP_DATA || it.kind in Lists.KINDS) && detectEncoding(it.content) == Encoding.PLAIN }

    /**
     * Junta lo leído de los relays: lo firmado por [pubkey], los sobres NIP-17 dirigidos a ella (1059, firmados con
     * una clave de un solo uso) y las peticiones de zap (9734) que van dentro de los recibos (9735, etiqueta P).
     * De lo reemplazable (perfil, seguidos, relays…) solo queda la versión más nueva.
     */
    fun build(
        pubkey: String, mine: List<RelayPool.RelayResult>, wraps: List<RelayPool.RelayResult>, receipts: List<RelayPool.RelayResult>,
        verify: (Event) -> Boolean = EventSigning::verify,
    ): ActivitySnapshot {
        val ok = HashMap<String, Boolean>()
        fun good(e: Event) = ok.getOrPut(e.id) { verify(e) }
        val events = LinkedHashMap<String, Event>()
        val at = HashMap<String, MutableSet<String>>()
        fun add(url: String, e: Event) { events[e.id] = e; at.getOrPut(url) { HashSet() }.add(e.id) }
        val reached = HashSet<String>()
        val receiptOf = HashMap<String, Event>()
        for (r in mine) { if (r.reached) reached += r.url; for (e in r.events) if (e.pubkey == pubkey && isActKind(e.kind) && good(e)) add(r.url, e) }
        for (r in wraps) for (e in r.events) if (e.kind == 1059 && e.tags.any { it.size > 1 && it[0] == "p" && it[1] == pubkey } && good(e)) add(r.url, e)
        for (r in receipts) for (rc in r.events) {
            if (rc.kind != Kinds.ZAP_RECEIPT || !good(rc)) continue
            val z = rc.tag("description")?.let(Event::fromJson) ?: continue
            if (z.kind == Kinds.ZAP_REQUEST && z.pubkey == pubkey && good(z)) { add(r.url, z); receiptOf[z.id] = rc }
        }
        val newest = HashMap<String, Event>()
        for (e in events.values) if (isRepl(e.kind)) { val o = newest[e.address]; if (o == null || e.createdAt > o.createdAt) newest[e.address] = e }
        events.values.removeAll { isRepl(it.kind) && newest[it.address] !== it }
        val addr = at.mapValues { (_, ids) ->
            ids.mapNotNull(events::get).filter { isRepl(it.kind) }.groupBy { it.address }
                .mapValues { (_, l) -> l.maxWith(compareBy<Event> { it.createdAt }.thenByDescending { it.id }).let { it.id to it.createdAt } }
        }
        return ActivitySnapshot(events, at.mapValues { it.value.filter(events::containsKey).toSet() }, addr, reached, emptySet(), receiptOf)
    }

    /** Respuestas de otros a [targets] (notas por id y artículos por dirección): id de la nota → respuestas. */
    fun repliesOf(targets: List<Event>, got: List<Event>, verify: (Event) -> Boolean = EventSigning::verify): Map<String, List<Event>> {
        val ids = targets.map { it.id }.toSet()
        val addrs = targets.filter { it.kind != 1 }.associate { it.address to it.id }
        val out = HashMap<String, MutableList<Event>>()
        for (r in got.distinctBy { it.id }) {
            val to = HashSet<String>()
            for (t in r.tags) {
                if (t.size < 2) continue
                if (t[0] == "e" && t[1] in ids) to += t[1]
                if ((t[0] == "a" || t[0] == "A") && t[1] in addrs) to += addrs.getValue(t[1])
            }
            if (to.isEmpty() || !verify(r)) continue
            to.forEach { out.getOrPut(it) { ArrayList() }.add(r) }
        }
        return out
    }

    /** Petición de borrado NIP-09: e de cada evento, a solo de los reemplazables/direccionables, y k de cada kind. */
    fun deletionTags(events: List<Event>): List<List<String>> =
        events.flatMap { if (isRepl(it.kind)) listOf(listOf("e", it.id), listOf("a", it.address)) else listOf(listOf("e", it.id)) } +
            events.map { it.kind }.distinct().map { listOf("k", it.toString()) }
}

/**
 * La actividad de una cuenta. [at]: relay → ids que tiene; [addr]: relay → dirección → (id, fecha) de lo reemplazable;
 * [cacheOnly]: lo que ya no devuelve ningún relay y solo queda en la copia local.
 */
data class ActivitySnapshot(
    val events: Map<String, Event>,
    val at: Map<String, Set<String>>,
    val addr: Map<String, Map<String, Pair<String, Long>>>,
    val reached: Set<String>,
    val cacheOnly: Set<String>,
    /** Zaps enviados: id de la petición (9734) → su recibo (9735), que es lo que está en los relés (para el enlace). */
    val receipts: Map<String, Event> = emptyMap(),
    /** En cuántos relés se buscaron (y contestaron) los recibos de los zaps enviados. */
    val zapRelays: Int = 0,
) {
    /** Por carpeta, de lo más nuevo a lo más viejo. */
    val folders: Map<String, List<Event>> by lazy { events.values.sortedByDescending { it.createdAt }.groupBy(Activity::folderOf) }

    /** Copia con [relay] teniendo (o no) [events]. */
    fun mark(relay: String, events: List<Event>, has: Boolean): ActivitySnapshot {
        val mine = events.filter { it.id in this.events }
        if (mine.isEmpty()) return this
        val ids = at[relay].orEmpty().let { s -> if (has) s + mine.map { it.id } else s - mine.map { it.id }.toSet() }
        val a = addr[relay].orEmpty().toMutableMap()
        mine.filter { Activity.isRepl(it.kind) }.forEach { e -> if (has) a[e.address] = e.id to e.createdAt else if (a[e.address]?.first == e.id) a.remove(e.address) }
        return copy(at = at + (relay to ids), addr = addr + (relay to a), cacheOnly = if (has) cacheOnly - mine.map { it.id }.toSet() else cacheOnly)
    }

    /** Sin [gone] (borrados con Tansu de todos los relays): salen también de la copia local. */
    fun without(gone: Set<String>): ActivitySnapshot =
        if (gone.isEmpty()) this else copy(events = events - gone, at = at.mapValues { it.value - gone }, cacheOnly = cacheOnly - gone)
}

/**
 * Lo que se sabe de quien responde, para las pistas de spam: si tiene perfil (kind 0), su nombre y «sobre mí»,
 * si tiene algo de hace más de 30 días ([old], null = no se ha mirado) y cuánto repite un mismo texto en sus notas.
 */
data class Replier(val hasProfile: Boolean, val name: String? = null, val about: String = "", val old: Boolean? = null, val same: Int = 0)

/** Pistas de spam en las respuestas (nunca se marca nada solo; son sugerencias). Igual que la web. */
object Spam {
    enum class Hint { NO_PROFILE, NEW_ACCOUNT, SAME_TEXT, LINKS }

    private val LINK = Regex("""https?://|www\.|t\.me/|\.onion\b""", RegexOption.IGNORE_CASE)
    private val URL = Regex("""https?://\S+""")

    fun normText(t: String): String = URL.replace(t.lowercase(), "url").replace(Regex("\\s+"), " ").trim()

    /** Cuántas veces sale cada texto (normalizado, de 8 letras o más) entre todas las respuestas. */
    fun textCounts(replies: Collection<Event>): Map<String, Int> =
        replies.map { normText(it.content) }.filter { it.length >= 8 }.groupingBy { it }.eachCount()

    /** Máxima repetición de un mismo texto en las últimas notas de una cuenta. */
    fun maxRepeat(notes: List<Event>): Int = notes.map { normText(it.content) }.filter { it.length >= 8 }.groupingBy { it }.eachCount().values.maxOrNull() ?: 0

    /** Pistas de [r]. [who]: lo sabido de su autor (null = aún no se ha mirado). [texts]: cuántas veces sale cada texto en las respuestas. */
    fun hints(r: Event, who: Replier?, texts: Map<String, Int>): List<Pair<Hint, Int>> = buildList {
        if (who != null && !who.hasProfile) add(Hint.NO_PROFILE to 0)
        if (who?.old == false) add(Hint.NEW_ACCOUNT to 0)
        val same = maxOf(texts[normText(r.content)] ?: 0, who?.same ?: 0)
        if (same >= 3) add(Hint.SAME_TEXT to same)
        if (LINK.containsMatchIn(r.content) || LINK.containsMatchIn(who?.about.orEmpty())) add(Hint.LINKS to 0)
    }

    /** «Posible spam»: de alguien a quien no sigues, con dos pistas o más (o el mismo texto repetido). */
    fun maybe(r: Event, me: String, follows: Set<String>, hints: List<Pair<Hint, Int>>): Boolean =
        r.pubkey != me && r.pubkey !in follows && (hints.size >= 2 || hints.any { it.first == Hint.SAME_TEXT })

    /** Perfil (kind 0) → (nombre, «sobre mí»); null si no tiene. */
    fun profileOf(e: Event?): Pair<String?, String>? {
        e ?: return null
        val o = runCatching { NostrJson.parseToJsonElement(e.content) as JsonObject }.getOrNull() ?: return null to ""
        fun s(k: String) = (o[k] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
        return (s("display_name") ?: s("name")) to (s("about") ?: "")
    }
}

/** Exportar y volver a subir: un evento firmado por línea, tal cual (.jsonl). */
object Jsonl {
    fun write(events: Collection<Event>): String = events.joinToString("\n", postfix = "\n") { it.toJson().toString() }

    /** Lo que había en el archivo: los eventos de [pubkey] que verifican, y cuántos no valían o eran de otras cuentas. */
    data class Read(val events: List<Event>, val bad: Int, val other: Int)

    fun read(text: String, pubkey: String, verify: (Event) -> Boolean = EventSigning::verify): Read {
        val t = text.trim()
        val raw: List<Event?> = if (t.startsWith("[")) {
            runCatching { (NostrJson.parseToJsonElement(t) as JsonArray).map { Event.fromJson(it) } }.getOrDefault(emptyList())
        } else t.lines().filter { it.isNotBlank() }.map { Event.fromJson(it) }
        val out = LinkedHashMap<String, Event>()
        var bad = 0; var other = 0
        for (e in raw) {
            if (e == null || !verify(e)) { bad++; continue }
            val wrapForMe = e.kind == 1059 && e.tags.any { it.size > 1 && it[0] == "p" && it[1] == pubkey }
            if (e.pubkey != pubkey && !wrapForMe) { other++; continue }
            out[e.id] = e
        }
        return Read(out.values.toList(), bad, other)
    }
}

/**
 * TAN-010: más detalle en Actividad. A qué evento va cada cosa (respuesta, reacción, repost, zap) y el enlace público
 * a cada evento (oluengo.github.io/tansu/e/#nevent1…). Nunca a los mensajes privados ni a los borradores.
 */
object Detail {
    const val SITE = "https://oluengo.github.io/tansu"
    private val LINKED = setOf(0, 1, 6, 7, 16, 20, 21, 22, 1063, 30023, Kinds.ZAP_REQUEST)

    /** Id del evento al que va [e]: la marca «reply», o la única raíz de una nota, o la última «e». */
    fun refOf(e: Event): String? {
        val es = e.tags.filter { it.size > 1 && it[0] == "e" && it[1].isNotEmpty() }
        if (es.isEmpty()) return null
        return (es.firstOrNull { it.getOrNull(3) == "reply" } ?: es.firstOrNull { it.getOrNull(3) == "root" && e.kind == 1 && es.size == 1 } ?: es.last())[1]
    }

    /** Un repost (6) puede llevar dentro la nota compartida. */
    fun embedded(e: Event): Event? = if (e.kind == 6 && e.content.startsWith("{")) Event.fromJson(e.content)?.takeIf { EventSigning.verify(it) } else null

    /** Enlace público, o null si ese tipo no lleva enlace. Hasta 3 relés wss:// que lo tienen. */
    fun link(e: Event, relays: List<String>, receipt: Event? = null): String? {
        if (e.kind !in LINKED) return null
        val r = relays.filter { it.startsWith("wss://") }.take(3)
        val target = if (e.kind == Kinds.ZAP_REQUEST) receipt ?: return null else e
        return "$SITE/e/#" + io.github.oluengo.tansu.nostr.Nip19.eventCode(target, r)
    }
}
