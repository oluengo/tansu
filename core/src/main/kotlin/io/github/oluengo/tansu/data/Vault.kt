package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.Filter
import io.github.oluengo.tansu.nostr.Kinds
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.RelayPool
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Firma y cifrado de una cuenta (Amber, bunker…). null = el firmante no respondió o lo rechazó. */
interface AccountCrypto {
    val pubkey: String
    suspend fun sign(unsigned: Event): Event?
    suspend fun nip44Encrypt(plain: String, peer: String): String?
    suspend fun nip44Decrypt(cipher: String, peer: String): String?
    suspend fun nip04Decrypt(cipher: String, peer: String): String?
}

class VaultException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NEEDS_SIGNER, READ_ONLY, OFFLINE, UNREADABLE, TOO_BIG, NOT_ENCRYPTED, WOULD_PUBLISH, WRONG_PASSWORD, NO_KEYS,
        /** Se cortó después de publicar algo (TAN-012): la versión anterior está en la papelera. */
        PARTIAL }
}

/** Lo que hay en Nostr para una cuenta. */
data class Snapshot(
    val pubkey: String, val relays: List<String>, val entries: List<Entry>, val lists: List<Event>, val loadedAt: Long,
    /** Relays que respondieron. */
    val reached: Set<String> = emptySet(),
    /** Por relay: dirección → (id, fecha) de la versión más nueva que tiene ese relay. */
    val index: Map<String, Map<String, Pair<String, Long>>> = emptyMap(),
    /** Por relay: milisegundos que tardó en conectar. */
    val latency: Map<String, Long> = emptyMap(),
    /** Relays de la lista NIP-65 de la cuenta (el resto son los de Tansu). */
    val own: Set<String> = emptySet(),
    /** Relays que devolvieron tantos eventos que quizá cortaron la lista (no se usan para detectar pérdidas). */
    val truncated: Set<String> = emptySet(),
    /** Actividad de la cuenta (TAN-006), si ya se ha leído. */
    val activity: ActivitySnapshot? = null,
) {
    /** La misma instantánea con [act]: sus direcciones (perfil, seguidos, relays…) pasan al índice por relay. */
    fun withActivity(act: ActivitySnapshot?): Snapshot {
        if (act == null) return copy(activity = null)
        val merged = (index.keys + act.addr.keys).associateWith { r ->
            val m = index[r].orEmpty().toMutableMap()
            act.addr[r].orEmpty().forEach { (a, v) -> val o = m[a]; if (o == null || v.second > o.second) m[a] = v }
            m.toMap()
        }
        return copy(activity = act, index = merged)
    }
    /** Todo lo que hay en la cuenta, como grupos de eventos (cada entrada o lista). */
    val items: List<List<Event>> get() = entries.map { it.events } + lists.map { listOf(it) }

    /** Relays de la cuenta que respondieron y tienen [e]. */
    fun holders(e: Event): List<String> = copies(listOf(e)).filter { it.state != RelayCopy.State.MISSING && it.state != RelayCopy.State.UNKNOWN }.map { it.relay }

    /** Porcentaje de lo firmado (datos, listas y actividad) que [relay] tiene al día; null si no respondió. */
    fun share(relay: String): Int? {
        if (relay !in reached) return null
        val all = items + activity?.events?.values?.filter { it.id !in activity.cacheOnly }?.map { listOf(it) }.orEmpty()
        if (all.isEmpty()) return null
        val one = copy(relays = listOf(relay))
        return all.count { one.copies(it).first().state == RelayCopy.State.CURRENT } * 100 / all.size
    }

    /** (al día, antiguos o incompletos, faltan) de la cuenta en [relay]; null si no respondió. */
    fun stats(relay: String): Triple<Int, Int, Int>? {
        if (relay !in reached) return null
        val st = items.map { ev -> copies(ev).first { it.relay == relay }.state }
        return Triple(
            st.count { it == RelayCopy.State.CURRENT },
            st.count { it == RelayCopy.State.OLDER || it == RelayCopy.State.PARTIAL },
            st.count { it == RelayCopy.State.MISSING },
        )
    }

    /** Grupos de eventos que [relay] no tiene o tiene anticuados. */
    fun missingAt(relay: String): List<List<Event>> =
        if (relay !in reached) emptyList() else items.filter { ev -> copies(ev).first { it.relay == relay }.needsSync }

    /** Estado de [events] (una entrada o una lista) en cada relay de la cuenta. */
    fun copies(events: List<Event>): List<RelayCopy> = relays.map { r ->
        if (r !in reached) return@map RelayCopy(r, RelayCopy.State.UNKNOWN)
        val idx = index[r].orEmpty()
        val ids = activity?.at?.get(r)
        // Lo reemplazable, por dirección; lo demás (notas, reacciones…), por id
        val found = events.map { e -> (if (Activity.isRepl(e.kind)) idx[e.address] else if (ids?.contains(e.id) == true) e.id to e.createdAt else null) to e }
        when {
            found.all { (have, e) -> have?.first == e.id } -> RelayCopy(r, RelayCopy.State.CURRENT)
            found.all { (have, _) -> have == null } -> RelayCopy(r, RelayCopy.State.MISSING)
            found.all { (have, _) -> have != null } -> RelayCopy(r, RelayCopy.State.OLDER, found.minOf { it.first!!.second })
            else -> RelayCopy(r, RelayCopy.State.PARTIAL)
        }
    }
}

/** Dónde está cada dato. OLDER: tiene una versión anterior ([olderAt]); PARTIAL: le faltan partes. */
data class RelayCopy(val relay: String, val state: State, val olderAt: Long? = null) {
    enum class State { CURRENT, OLDER, PARTIAL, MISSING, UNKNOWN }
    val needsSync: Boolean get() = state == State.OLDER || state == State.PARTIAL || state == State.MISSING
}

/** Nombre e imagen públicos de una cuenta (kind 0), solo para reconocerla en la lista. */
data class Profile(val name: String?, val picture: String?)

/** Contenido de una entrada ya descifrado. [manifest]: índice de una copia por partes. */
data class Opened(val text: String, val manifest: JsonObject? = null) {
    val isJson: Boolean get() = runCatching { NostrJson.parseToJsonElement(text); true }.getOrDefault(false)
}

/**
 * Lee y escribe los datos de apps (NIP-78) de una cuenta. Regla de Tansu (ver docs/decisions/0001):
 * **todo lo que publica va cifrado con NIP-44 para la propia cuenta**; nunca publica nada legible.
 */
class Vault(private val pool: RelayPool) {

    private fun now() = System.currentTimeMillis() / 1000


    /** Relays donde vive la cuenta: su lista NIP-65 (todas) más los de Tansu. */
    suspend fun relaysFor(pubkey: String): List<String> = (nip65(pubkey).take(6) + RelayPool.DEFAULT).distinct()

    /** Relays que la cuenta publica en su lista NIP-65. */
    suspend fun nip65(pubkey: String): List<String> {
        val ev = pool.query(RelayPool.INDEXERS + RelayPool.DEFAULT, listOf(Filter(kinds = listOf(Kinds.RELAY_LIST), authors = listOf(pubkey), limit = 1)))
            .let { latestSigned(it)[pubkey] } // TAN-014: solo firmadas
        return ev?.tagsNamed("r")?.mapNotNull { t -> t.getOrNull(1)?.let(RelayPool::normalize) }.orEmpty().distinct()
    }

    suspend fun load(pubkey: String): Snapshot {
        val own = nip65(pubkey)
        val relays = (own.take(6) + RelayPool.DEFAULT).distinct()
        val results = pool.queryEach(
            relays,
            listOf(
                Filter(kinds = listOf(Kinds.APP_DATA), authors = listOf(pubkey), limit = 500),
                Filter(kinds = Lists.KINDS.keys.toList(), authors = listOf(pubkey), limit = 200),
            ),
            timeoutMs = 8_000,
        )
        val verified = HashMap<String, Boolean>()
        fun ok(e: Event) = verified.getOrPut(e.id) { e.pubkey == pubkey && EventSigning.verify(e) }
        val index = results.associate { r ->
            r.url to r.events.filter(::ok).groupBy { it.address }
                .mapValues { (_, l) -> l.maxWith(compareBy<Event> { it.createdAt }.thenByDescending { it.id }).let { it.id to it.createdAt } }
        }
        val events = results.flatMap { it.events }.distinctBy { it.id }.filter(::ok)
        return Snapshot(
            pubkey, relays, AppData.group(events), Lists.latest(events), System.currentTimeMillis(),
            reached = results.filter { it.reached }.map { it.url }.toSet(), index = index,
            latency = results.mapNotNull { r -> r.ms?.let { r.url to it } }.toMap(),
            own = own.toSet(),
            truncated = results.filter { r -> r.events.count { it.kind == Kinds.APP_DATA } >= 450 || r.events.count { it.kind != Kinds.APP_DATA } >= 190 }.map { it.url }.toSet(),
        )
    }

    suspend fun profiles(pubkeys: List<String>): Map<String, Profile> {
        if (pubkeys.isEmpty()) return emptyMap()
        return pool.query(RelayPool.INDEXERS + RelayPool.DEFAULT, listOf(Filter(kinds = listOf(Kinds.METADATA), authors = pubkeys)))
            .filter { it.pubkey in pubkeys }
            .let(::latestSigned) // TAN-014: el más reciente bien firmado (uno falso no tapa el bueno)
            .mapValues { (_, ev) ->
                val o = runCatching { NostrJson.parseToJsonElement(ev.content) as JsonObject }.getOrNull()
                fun s(k: String) = runCatching { (o?.get(k) as? JsonPrimitive)?.content }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                Profile(s("display_name") ?: s("name"), s("picture")?.takeIf { it.startsWith("https://") })
            }
    }

    // ---------- Actividad (TAN-006) ----------

    /** Un filtro de un relay, página a página (cada relay con su «until»), hasta que no llegue nada nuevo. */
    private suspend fun pageRelay(url: String, filter: Filter, pages: Int = 20): RelayPool.RelayResult {
        val got = LinkedHashMap<String, Event>()
        var until: Long? = null
        var reached = false
        repeat(pages) {
            val r = pool.queryEach(listOf(url), listOf(filter.copy(limit = 500, until = until)), timeoutMs = 9_000).first()
            if (!r.reached) return RelayPool.RelayResult(url, reached, got.values.toList())
            reached = true
            val fresh = r.events.filter { it.id !in got }
            fresh.forEach { got[it.id] = it }
            if (fresh.isEmpty()) return RelayPool.RelayResult(url, true, got.values.toList())
            val oldest = r.events.minOf { it.createdAt }
            until = if (until == oldest) oldest - 1 else oldest
        }
        return RelayPool.RelayResult(url, reached, got.values.toList())
    }

    private suspend fun pageEach(relays: List<String>, filter: Filter) = kotlinx.coroutines.coroutineScope {
        relays.map { u -> async(kotlinx.coroutines.Dispatchers.IO) { pageRelay(u, filter) } }.awaitAll()
    }

    /**
     * Lee toda la actividad de [pubkey] en [relays]. [cached]: lo guardado de otras veces; lo que ya no devuelve
     * ningún relay se pregunta por id y, si sigue sin estar (y no lo borraste tú), queda como «solo en caché».
     */
    suspend fun loadActivity(pubkey: String, relays: List<String>, cached: List<Event>, extraZapRelays: List<String> = emptyList()): Pair<ActivitySnapshot, List<Event>> = kotlinx.coroutines.coroutineScope {
        val mine = async { pageEach(relays, Filter(authors = listOf(pubkey))) }
        val wraps = async { pageEach(relays, Filter(kinds = listOf(1059), tags = mapOf("p" to listOf(pubkey)))) }
        val zr = (relays + extraZapRelays).distinct()
        val zf = Filter(kinds = listOf(Kinds.ZAP_RECEIPT), tags = mapOf("P" to listOf(pubkey)))
        val receipts = async {
            val r1 = pageEach(zr, zf)
            // 2.ª vuelta: los relés que piden las peticiones encontradas
            val more = RelayPool.zapHintRelays(r1.flatMap { it.events }, zr.toSet())
            r1 + (if (more.isEmpty()) emptyList() else pageEach(more, zf))
        }
        val rcs = receipts.await(); val mineRelays = relays.toSet()
        var act = Activity.build(pubkey, mine.await(), wraps.await(), rcs.filter { it.url in mineRelays })
        // Los zaps que solo están en otros relés cuentan (y salen), pero no como «está en tu relé»
        val extra = Activity.build(pubkey, emptyList(), emptyList(), rcs.filter { it.url !in mineRelays })
        val add = extra.events.filterKeys { it !in act.events }
        if (add.isNotEmpty() || extra.receipts.isNotEmpty())
            act = act.copy(events = act.events + add, receipts = extra.receipts + act.receipts)
        act = act.copy(zapRelays = rcs.count { it.reached })
        val missing = cached.filter { !Activity.isRepl(it.kind) && it.id !in act.events }
        val forget = ArrayList<Event>()
        if (missing.isNotEmpty()) {
            val found = missing.chunked(200).flatMap { b -> pool.queryEach(relays, listOf(Filter(ids = b.map { it.id })), timeoutMs = 8_000) }
            var events = act.events.toMutableMap(); val at = act.at.mapValues { it.value.toMutableSet() }.toMutableMap()
            val want = missing.map { it.id }.toSet()
            for (r in found) for (e in r.events) if (e.id in want && EventSigning.verify(e)) { events[e.id] = e; at.getOrPut(r.url) { HashSet() }.add(e.id) }
            val deleted = events.values.filter { it.kind == Kinds.DELETION }.flatMap { it.tagValues("e") }.toSet()
            val gone = missing.filter { it.id !in events }
            forget += gone.filter { it.id in deleted }
            val only = gone.filter { it.id !in deleted && EventSigning.verify(it) }
            only.forEach { events[it.id] = it }
            act = act.copy(events = events, at = at.mapValues { it.value.toSet() }, cacheOnly = only.map { it.id }.toSet())
        }
        act to forget
    }

    /** Respuestas a notas y artículos (de cualquiera), por id de la nota. */
    suspend fun replies(relays: List<String>, targets: List<Event>): Map<String, List<Event>> {
        val notes = targets.filter { it.kind == 1 }; val arts = targets.filter { it.kind == 30023 }
        val got = ArrayList<Event>()
        notes.chunked(100).forEach { b -> got += pool.query(relays, listOf(Filter(kinds = listOf(1), tags = mapOf("e" to b.map { it.id }), limit = 3000)), timeoutMs = 8_000) }
        arts.chunked(100).forEach { b ->
            val a = b.map { it.address }
            got += pool.query(relays, listOf(Filter(kinds = listOf(1, 1111), tags = mapOf("a" to a), limit = 3000), Filter(kinds = listOf(1111), tags = mapOf("A" to a), limit = 3000)), timeoutMs = 8_000)
        }
        return Activity.repliesOf(targets, got)
    }

    /** Lo que se sabe de quien responde: perfil; y, de quien no sigues, si tiene algo de hace más de 30 días y cuánto repite un texto. */
    suspend fun repliers(relays: List<String>, who: List<String>, follows: Set<String>): Map<String, Replier> {
        val rel = (relays + RelayPool.INDEXERS).distinct()
        val out = HashMap<String, Replier>()
        who.chunked(100).forEach { b ->
            val evs = pool.query(rel, listOf(Filter(kinds = listOf(Kinds.METADATA), authors = b)), timeoutMs = 7_000)
            b.forEach { pk -> val p = Spam.profileOf(evs.filter { it.pubkey == pk }.maxByOrNull { it.createdAt }); out[pk] = Replier(p != null, p?.first, p?.second.orEmpty()) }
        }
        val cut = now() - 30 * 86_400
        who.filter { it !in follows }.chunked(20).forEach { b ->
            val recent = pool.query(relays, listOf(Filter(kinds = listOf(1), authors = b, limit = 500)), timeoutMs = 7_000)
            val old = pool.query(rel, listOf(Filter(authors = b, until = cut, limit = 60)), timeoutMs = 7_000)
            b.forEach { pk -> out[pk] = (out[pk] ?: Replier(false)).copy(old = old.any { it.pubkey == pk }, same = Spam.maxRepeat(recent.filter { it.pubkey == pk })) }
        }
        return out
    }

    /** Lo que mandan otros a una nota o artículo, solo como recuento: (♥, reposts, zaps, sats). */
    suspend fun counts(relays: List<String>, e: Event): List<Int> {
        val f = if (e.kind == 1) mapOf("e" to listOf(e.id)) else mapOf("a" to listOf(e.address))
        val got = pool.query(relays, listOf(Filter(kinds = listOf(7, 6, 16, Kinds.ZAP_RECEIPT), tags = f, limit = 3000)), timeoutMs = 8_000).filter { it.pubkey != e.pubkey || it.kind == Kinds.ZAP_RECEIPT }
        val sats = got.filter { it.kind == Kinds.ZAP_RECEIPT }.sumOf { z -> (z.tag("description")?.let(Event::fromJson)?.tag("amount")?.toLongOrNull() ?: 0L) / 1000 }
        return listOf(got.count { it.kind == 7 }, got.count { it.kind == 6 || it.kind == 16 }, got.count { it.kind == Kinds.ZAP_RECEIPT }, sats.toInt())
    }

    /**
     * «Es spam»: añade [pubkeys] a la parte privada (cifrada) de la lista de silenciados (10000), conservando lo
     * que ya tenga, público y privado. [old]: la lista actual (null = no tiene). Devuelve la nueva, o null si ya estaban.
     */
    suspend fun mute(crypto: AccountCrypto, relays: List<String>, old: Event?, pubkeys: List<String>): Event? {
        val priv = if (old != null && Lists.hasPrivate(old)) Lists.parsePrivate(decode(old.content, crypto)) ?: throw VaultException(VaultException.Reason.UNREADABLE) else emptyList()
        val have = (old?.tags.orEmpty() + priv).filter { it.size > 1 && it[0] == "p" }.map { it[1] }.toSet()
        val add = pubkeys.distinct().filter { it !in have }.map { listOf("p", it) }
        if (add.isEmpty()) return null
        val plain = Lists.privateJson(priv + add)
        if (plain.toByteArray().size > 65_000) throw VaultException(VaultException.Reason.TOO_BIG)
        val enc = crypto.nip44Encrypt(plain, crypto.pubkey) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
        if (detectEncoding(enc) != Encoding.NIP44) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
        return publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, 10000, old?.tags.orEmpty(), enc, maxOf(now(), (old?.createdAt ?: 0) + 1)))
    }

    /** Denuncia pública (NIP-56) de [pubkey] como spam, con sus respuestas [ids]. Solo si se pide: es pública. */
    suspend fun report(crypto: AccountCrypto, relays: List<String>, pubkey: String, ids: List<String>): Event =
        publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, 1984, listOf(listOf("p", pubkey, "spam")) + ids.map { listOf("e", it, "spam") }, ""))

    /** Firma y envía una lista de seguidos nueva (kind 3, pública): al restaurar una versión o añadir las que faltan. */
    suspend fun publishFollows(crypto: AccountCrypto, relays: List<String>, tags: List<List<String>>, content: String, createdAt: Long): Event =
        publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, 3, tags, content, createdAt))

    /** Las versiones de la lista de seguidos de [pubkey] que guarda cada relé (la mayoría, solo la última). */
    suspend fun followVersions(relays: List<String>, pubkey: String): Map<String, List<Event>> =
        pool.queryEach(relays, listOf(Filter(kinds = listOf(3), authors = listOf(pubkey), limit = 50)), 8000)
            .associate { r -> r.url to r.events.filter { it.pubkey == pubkey && it.kind == 3 && EventSigning.verify(it) } }

    /** Vuelve a subir eventos tal cual (ya firmados) a [relays]: relay → cuántos aceptó. */
    suspend fun upload(relays: List<String>, events: List<Event>, onStep: (Int, Int) -> Unit = { _, _ -> }): Map<String, Int> {
        val per = relays.associateWith { 0 }.toMutableMap()
        events.forEachIndexed { i, e -> onStep(i + 1, events.size); relays.forEach { r -> if (pool.publish(listOf(r), e) > 0) per[r] = per.getValue(r) + 1 } }
        return per
    }

    // ---------- Leer ----------

    suspend fun open(entry: Entry, crypto: AccountCrypto): Opened {
        val first = decode(entry.main.content, crypto)
        if (!entry.chunked) return Opened(first)
        val manifest = runCatching { NostrJson.parseToJsonElement(first) as JsonObject }.getOrNull()
            ?: throw VaultException(VaultException.Reason.UNREADABLE)
        val n = runCatching { manifest["parts"]!!.jsonPrimitive.int }.getOrNull() ?: entry.parts.size
        if (entry.parts.size < n) throw VaultException(VaultException.Reason.UNREADABLE)
        val z = StringBuilder()
        entry.parts.take(n).forEach { z.append(decode(it.content, crypto)) }
        val text = runCatching { AppData.gunzipB64(z.toString()) }.getOrElse { throw VaultException(VaultException.Reason.UNREADABLE, it) }
        return Opened(text, manifest)
    }

    /**
     * La versión que tiene [relay] de un dato, sin descifrar: la entrada NIP-78 con sus partes, o la lista NIP-51.
     * Para comparar antes de sobrescribirla (TAN-005). Lista vacía si el relay no la tiene o no responde.
     */
    suspend fun versionAt(relay: String, pubkey: String, events: List<Event>): List<Event> {
        val main = events.last()
        val d = main.tag("d")
        val got = if (main.kind == Kinds.APP_DATA && d != null) {
            pool.query(listOf(relay), listOf(Filter(kinds = listOf(Kinds.APP_DATA), authors = listOf(pubkey), tags = mapOf("d" to listOf(d) + (0 until 300).map { "$d/$it" }))), timeoutMs = 8_000)
        } else {
            pool.query(listOf(relay), listOf(Filter(kinds = listOf(main.kind), authors = listOf(pubkey), tags = d?.let { mapOf("d" to listOf(it)) } ?: emptyMap(), limit = 5)), timeoutMs = 8_000)
        }
        val mine = got.filter { it.pubkey == pubkey && EventSigning.verify(it) }
        // Como en Entry.events: las partes primero y la entrada principal al final
        return if (main.kind == Kinds.APP_DATA) mine.sortedBy { if (it.tag("d") == d) 1 else 0 } else listOfNotNull(mine.maxByOrNull { it.createdAt })
    }

    /**
     * Un dato como texto para comparar versiones: las entradas, descifradas (y, si son de Kiroku v3 y se da
     * [kirokuKey], abiertas); las listas, como JSON con sus elementos públicos y privados. Solo en memoria.
     */
    suspend fun comparable(events: List<Event>, crypto: AccountCrypto, kirokuKey: ByteArray? = null): String {
        val main = events.last()
        if (main.kind == Kinds.APP_DATA) {
            val e = AppData.group(events).firstOrNull { it.d == main.tag("d") } ?: throw VaultException(VaultException.Reason.UNREADABLE)
            val t = open(e, crypto).text
            return if (kirokuKey != null && KirokuSeal.isSealed(t)) runCatching { KirokuSeal.opened(t, kirokuKey) }.getOrDefault(t) else t
        }
        val priv = if (main.content.isBlank()) emptyList() else Lists.parsePrivate(decode(main.content, crypto)) ?: emptyList()
        fun arr(l: List<List<String>>) = kotlinx.serialization.json.JsonArray(l.map { t -> kotlinx.serialization.json.JsonArray(t.map(::JsonPrimitive)) })
        return JsonObject(mapOf("public" to arr(main.tags.filter { it.firstOrNull() != "d" }), "private" to arr(priv))).toString()
    }

    suspend fun decode(content: String, crypto: AccountCrypto): String = when (detectEncoding(content)) {
        Encoding.NIP44 -> crypto.nip44Decrypt(content, crypto.pubkey) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
        Encoding.NIP04 -> crypto.nip04Decrypt(content, crypto.pubkey) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
        Encoding.PLAIN, Encoding.EMPTY -> content
    }

    // ---------- Escribir (siempre cifrado) ----------

    /** Un evento que escribir: su etiqueta d, el texto sin cifrar y etiquetas de más (la «set» del índice). */
    data class Write(val d: String, val plain: String, val extra: List<List<String>> = emptyList())

    /**
     * Plan de escritura (TAN-012): en orden de publicación (las partes primero y el índice al final) y las etiquetas d
     * que se borran después, solo si el índice se publicó.
     * - [setId] ≠ null (formato nuevo): partes en `d/<setId>/N`, índice con `["set", setId]`; se borran todas las partes
     *   anteriores ([old] y sus restos). Si se corta, la copia anterior sigue entera.
     * - Formato antiguo: partes en `d/N` (como siempre); se borran solo las que sobran.
     * - Sin [manifest] (un solo evento): se borran las partes que tuviera.
     */
    fun plan(d: String, text: String, manifest: JsonObject?, old: Entry?, setId: String? = null): Pair<List<Write>, List<String>> {
        val oldParts = (old?.parts.orEmpty() + old?.leftovers.orEmpty()).mapNotNull { it.tag("d") }
        if (manifest == null) return listOf(Write(d, text)) to oldParts
        val z = AppData.gzipB64(text)
        val parts = AppData.chunks(z)
        val m = buildJsonObject {
            manifest.forEach { (k, v) -> if (k !in setOf("parts", "len", "t")) put(k, v) }
            put("parts", parts.size); put("len", z.length); put("t", System.currentTimeMillis())
        }.toString()
        if (setId != null) {
            val writes = parts.mapIndexed { i, p -> Write("$d/$setId/$i", p) } + Write(d, m, listOf(listOf("set", setId)))
            val keep = writes.map { it.d }.toSet()
            return writes to oldParts.filter { it !in keep }
        }
        val writes = parts.mapIndexed { i, p -> Write("$d/$i", p) } + Write(d, m)
        val n = old?.takeIf { it.set == null }?.parts?.size ?: 0
        return writes to (parts.size until n).map { "$d/$it" }
    }

    /** Fecha de lo que se escribe: ahora, y siempre después de lo que había (si no, los relés se quedarían con lo viejo). */
    fun writeAt(now: Long, old: Entry?): Long = maxOf(now, (old?.let { (it.events + it.leftovers).maxOf { e -> e.createdAt } } ?: 0) + 1)

    /**
     * Guarda [text] en la entrada [d] de la cuenta de [crypto] (cifrado con NIP-44 para ella).
     * [manifest] ≠ null: copia por partes, en el formato de [old] (o el nuevo si [newFormat]). [old]: lo que había
     * (para la fecha y lo que se borra). Si se corta después de publicar algo: [VaultException.Reason.PARTIAL].
     */
    suspend fun write(
        crypto: AccountCrypto, relays: List<String>, d: String, text: String, manifest: JsonObject?, old: Entry? = null,
        newFormat: Boolean = old?.set != null, onStep: (Int, Int) -> Unit = { _, _ -> },
    ): List<Event> {
        val setId = if (manifest != null && newFormat) AppData.newSetId(old?.set) else null
        val (writes, extra) = plan(d, text, manifest, old, setId)
        val me = crypto.pubkey
        val at = writeAt(now(), old)
        val out = mutableListOf<Event>()
        try {
            writes.forEachIndexed { i, w ->
                onStep(i + 1, writes.size)
                if (w.plain.toByteArray().size > 65_000) throw VaultException(VaultException.Reason.TOO_BIG)
                val enc = crypto.nip44Encrypt(w.plain, me) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
                if (detectEncoding(enc) != Encoding.NIP44) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
                out += publish(crypto, relays, EventSigning.unsigned(me, Kinds.APP_DATA, listOf(listOf("d", w.d)) + w.extra, enc, at))
            }
        } catch (e: VaultException) {
            if (out.isNotEmpty()) throw VaultException(VaultException.Reason.PARTIAL, e)
            throw e
        }
        if (extra.isNotEmpty()) deleteAddrs(crypto, relays, extra, at)
        return out
    }

    /** Borra los restos de una entrada (partes de copias anteriores o cortadas). Devuelve cuántos. */
    suspend fun deleteLeftovers(crypto: AccountCrypto, relays: List<String>, entry: Entry): Int {
        val ds = entry.leftovers.mapNotNull { it.tag("d") }
        if (ds.isEmpty()) return 0
        if (!deleteAddrs(crypto, relays, ds, maxOf(now(), entry.leftovers.maxOf { it.createdAt } + 1))) throw VaultException(VaultException.Reason.OFFLINE)
        return ds.size
    }

    private suspend fun deleteAddrs(crypto: AccountCrypto, relays: List<String>, ds: List<String>, at: Long): Boolean {
        val me = crypto.pubkey
        val tags = ds.map { listOf("a", "${Kinds.APP_DATA}:$me:$it") } + listOf(listOf("k", Kinds.APP_DATA.toString()))
        return runCatching { publish(crypto, relays, EventSigning.unsigned(me, Kinds.DELETION, tags, "", at)) }.isSuccess
    }

    /**
     * Lo que tiene una cuenta en la entrada [d] (con sus partes y restos), leído de [relays]: para guardarlo en la
     * papelera antes de sobrescribirlo al copiar desde otra cuenta (TAN-012). null si no tiene nada.
     */
    suspend fun entryAt(relays: List<String>, pubkey: String, d: String): Entry? {
        val f = { ds: List<String> -> Filter(kinds = listOf(Kinds.APP_DATA), authors = listOf(pubkey), tags = mapOf("d" to ds)) }
        val got = pool.query(relays, listOf(f(listOf(d) + (0 until 300).map { "$d/$it" })), timeoutMs = 8_000).filter { it.pubkey == pubkey && EventSigning.verify(it) }.toMutableList()
        val set = got.filter { it.tag("d") == d }.maxByOrNull { it.createdAt }?.tag("set")?.takeIf { AppData.SET_ID.matches(it) }
        if (set != null) got += pool.query(relays, listOf(f((0 until 300).map { "$d/$set/$it" })), timeoutMs = 8_000).filter { it.pubkey == pubkey && EventSigning.verify(it) }
        return AppData.group(got).firstOrNull { it.d == d }
    }

    /**
     * Guarda una lista NIP-51 editada: mismas etiquetas de cabecera (d, title…), los públicos que queden
     * (solo se pueden quitar, nunca añadir) y los privados cifrados con NIP-44 para la propia cuenta.
     */
    suspend fun writeList(
        crypto: AccountCrypto, relays: List<String>, original: Event,
        public: List<List<String>>, private: List<List<String>>,
    ): Event {
        if (original.pubkey != crypto.pubkey) throw VaultException(VaultException.Reason.READ_ONLY)
        if (!Lists.onlyRemovesPublic(original, public)) throw VaultException(VaultException.Reason.WOULD_PUBLISH)
        val content = if (private.isEmpty()) "" else {
            val plain = Lists.privateJson(private)
            if (plain.toByteArray().size > 65_000) throw VaultException(VaultException.Reason.TOO_BIG)
            val enc = crypto.nip44Encrypt(plain, crypto.pubkey) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
            if (detectEncoding(enc) != Encoding.NIP44) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
            enc
        }
        val at = maxOf(now(), original.createdAt + 1)
        return publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, original.kind, Lists.metaTags(original) + public, content, at))
    }

    /**
     * Copia [events] tal cual (ya firmados y cifrados) a los relays donde faltan o están anticuados.
     * No firma nada nuevo. Devuelve en cuántos relays quedó completo.
     */
    suspend fun syncCopies(snapshot: Snapshot, events: List<Event>): Int {
        val targets = snapshot.copies(events).filter { it.needsSync }.map { it.relay }
        if (targets.isEmpty()) return 0
        var okRelays = targets.toSet()
        if (Activity.noResend(events)) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
        for (e in events) {
            val accepted = targets.filter { pool.publish(listOf(it), e) > 0 }.toSet()
            okRelays = okRelays intersect accepted
        }
        if (okRelays.isEmpty()) throw VaultException(VaultException.Reason.OFFLINE)
        return okRelays.size
    }

    /** Copia [events] tal cual (ya firmados y cifrados) a [relays] concretos. Devuelve en cuántos quedó completo. */
    suspend fun copyTo(relays: List<String>, events: List<Event>): Int {
        if (Activity.noResend(events)) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
        var ok = relays.toSet()
        for (e in events) ok = ok intersect relays.filter { pool.publish(listOf(it), e) > 0 }.toSet()
        if (ok.isEmpty()) throw VaultException(VaultException.Reason.OFFLINE)
        return ok.size
    }

    /** Petición de borrado (NIP-09) solo a [relays] concretos; los demás no cambian. */
    suspend fun deleteFrom(crypto: AccountCrypto, relays: List<String>, events: List<Event>): Event =
        publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, Kinds.DELETION, AppData.deletionTags(events), ""))

    /** Petición de borrado (NIP-09) de todos los eventos de la entrada. */
    suspend fun delete(crypto: AccountCrypto, relays: List<String>, entry: Entry): Event =
        publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, Kinds.DELETION, AppData.deletionTags(entry.events + entry.leftovers), ""))

    /**
     * Vuelve a publicar eventos ya cifrados (papelera) con fecha nueva: los relays rechazan la versión
     * antigua tras un borrado, pero el contenido sigue siendo válido porque está cifrado para la misma cuenta.
     */
    suspend fun republish(crypto: AccountCrypto, relays: List<String>, events: List<Event>, after: Long = 0): List<Event> {
        val at = maxOf(now(), after) // TAN-012: siempre después de lo que hay ahora en esas direcciones
        return events.map { e ->
            // Nunca se vuelve a publicar contenido legible (las listas pueden ir sin contenido).
            if (detectEncoding(e.content) == Encoding.PLAIN) throw VaultException(VaultException.Reason.NOT_ENCRYPTED)
            publish(crypto, relays, EventSigning.unsigned(crypto.pubkey, e.kind, e.tags, e.content, at))
        }
    }

    // ---------- ¿Clave filtrada? (TAN-007) ----------

    /** Petición al servicio de BigBrotr (5300), firmada por la cuenta, solo a los relés del servicio. */
    suspend fun leakRequest(crypto: AccountCrypto): Event =
        publish(crypto, Leak.RELAYS, EventSigning.unsigned(crypto.pubkey, Leak.REQUEST, Leak.requestTags(), "check", now()))

    /** La respuesta (6300) a [req], si ya está: la que cita la petición o, si no, la más nueva. */
    suspend fun leakAnswer(req: Event, timeoutMs: Long): Event? =
        pool.query(Leak.RELAYS, listOf(Filter(kinds = listOf(Leak.RESPONSE), authors = listOf(Leak.SERVICE), tags = mapOf("p" to listOf(req.pubkey)), since = req.createdAt - 5)), timeoutMs)
            .filter { EventSigning.verify(it) }
            .sortedWith(compareByDescending<Event> { req.id in it.tagValues("e") }.thenByDescending { it.createdAt })
            .firstOrNull()

    private suspend fun publish(crypto: AccountCrypto, relays: List<String>, unsigned: Event): Event {
        val signed = crypto.sign(unsigned) ?: throw VaultException(VaultException.Reason.NEEDS_SIGNER)
        if (!EventSigning.verify(signed) || signed.pubkey != crypto.pubkey) throw VaultException(VaultException.Reason.NEEDS_SIGNER)
        if (pool.publish(relays, signed) == 0) throw VaultException(VaultException.Reason.OFFLINE)
        return signed
    }

    companion object {
        /** Por autor, su evento más reciente con firma válida (TAN-014: perfiles y NIP-65 sin firmar no cuentan). */
        fun latestSigned(events: List<Event>): Map<String, Event> = events.groupBy { it.pubkey }
            .mapNotNull { (pk, l) -> l.sortedByDescending { it.createdAt }.firstOrNull { EventSigning.verify(it) }?.let { pk to it } }.toMap()
        /** Texto legible de un índice de copia por partes, para mostrarlo. */
        fun manifestInfo(m: JsonObject): Map<String, String> =
            m.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap()
    }
}
