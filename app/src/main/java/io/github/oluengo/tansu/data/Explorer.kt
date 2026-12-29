package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.RelayPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import io.github.oluengo.tansu.nostr.Signer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Estado del explorador para la cuenta activa: lo que hay en Nostr, lo ya descifrado (solo en memoria)
 * y las operaciones (guardar, copiar a otra cuenta, borrar, restaurar). Todo lo que se publica va cifrado.
 */
class Explorer(
    private val infoClient: io.github.oluengo.tansu.nostr.RelayInfoClient,
    private val pool: io.github.oluengo.tansu.nostr.RelayPool,
    private val accounts: AccountsRepository,
    private val signer: Signer,
    private val vault: Vault,
    val trash: Trash,
    private val scope: CoroutineScope,
    private val stats: RelayStats,
    private val reputation: RelayReputation,
    /** Copia local de la actividad firmada de cada cuenta (TAN-006), tal cual; lo privado sigue cifrado. */
    private val activityDir: java.io.File? = null,
    /** Para comprobar NIP-05 (TAN-010). */
    private val http: okhttp3.OkHttpClient? = null,
) {
    sealed interface Load {
        data object Loading : Load
        data class Ready(val snapshot: Snapshot) : Load
        data object Failed : Load
    }

    data class State(
        val pubkey: String? = null,
        val load: Load = Load.Loading,
        val refreshing: Boolean = false,
        /** Contenido descifrado por etiqueta d (solo en memoria; se olvida al cambiar de cuenta). */
        val opened: Map<String, Opened> = emptyMap(),
        /** Copias de Kiroku protegidas con contraseña ya abiertas (d → texto), solo en memoria. */
        val unsealed: Map<String, String> = emptyMap(),
        /** Elementos privados de listas NIP-51 descifrados, por dirección. */
        val listPrivate: Map<String, List<List<String>>> = emptyMap(),
        /** Fichas NIP-11 por relay (null = no publica ficha o no respondió). */
        val info: Map<String, io.github.oluengo.tansu.nostr.RelayInfo?> = emptyMap(),
        /** Último motivo de rechazo de cada relay. */
        val rejections: Map<String, String> = emptyMap(),
        /** Monitores NIP-66 por relay. */
        val monitors: Map<String, MonitorInfo> = emptyMap(),
        /** Relay → seguidos de la cuenta que lo usan (null = aún no se sabe). */
        val follows: Map<String, Int>? = null,
        /** Cambia cuando cambia el historial local (para volver a pintar). */
        val statsTick: Int = 0,
        /** Actividad (TAN-006): leyéndose / no se pudo leer. */
        val actLoading: Boolean = false,
        val actFailed: Boolean = false,
        /** Respuestas por id de nota, lo sabido de quien responde y los recuentos de lo que mandan otros (♥, reposts, zaps, sats). */
        val replies: Map<String, List<Event>> = emptyMap(),
        val repliers: Map<String, Replier> = emptyMap(),
        val counts: Map<String, List<Int>> = emptyMap(),
        /** ¿Clave filtrada? (TAN-007): la comprobación en curso o su resultado (solo en memoria). */
        val leak: LeakState? = null,
        /** «Mis apps» por cuenta (TAN-007): ausente = aún sin leer; apps = null = aún sin elegir. */
        val myApps: Map<String, MyAppsState> = emptyMap(),
        /** Cambia al marcar «Es mío» (para volver a pintar). */
        val susTick: Int = 0,
        /** TAN-010: personas que salen en Actividad (nombre y NIP-05 comprobado) y eventos a los que va cada cosa. */
        val people: Map<String, Person> = emptyMap(),
        val followers: Map<String, Followers> = emptyMap(),
        /** A cuántas personas sigue cada una (-1: no se encontró su lista). */
        val theirFollows: Map<String, Int> = emptyMap(),
        /** Relés que usa cada persona (su NIP-65); null = buscándolos. */
        val relaysOf: Map<String, List<io.github.oluengo.tansu.data.People.RelayUse>?> = emptyMap(),
        /** Versiones de tu lista de seguidos que guarda cada relé, por cuenta (null = buscándolas). */
        val followVersions: Map<String, Map<String, List<Event>>?> = emptyMap(),
        /** Zaps recibidos por cuenta (null = buscándolos; vacío también si no se pudo). */
        val zapsIn: Map<String, List<io.github.oluengo.tansu.data.ZapsIn.Zap>?> = emptyMap(),
        val zapsInFailed: Set<String> = emptySet(),
        /** Cambia al guardar o quitar una versión en el dispositivo (para volver a pintar). */
        val fvTick: Int = 0,
        val refs: Map<String, Event> = emptyMap(),
        /** Notas buscadas que no estaban en ningún relé. */
        val refsMissing: Set<String> = emptySet(),
    ) {
        val snapshot: Snapshot? get() = (load as? Load.Ready)?.snapshot
    }

    /** [at]: cuándo se buscó (ms); si no se encontró nombre, se vuelve a buscar pasado un día. */
    data class Person(
        val name: String?, val nip05: String?, val nip05ok: Boolean = false, val at: Long = 0, val about: String = "",
        /** Todo el perfil (foto, portada, web, Lightning…); false en lo guardado antes de la 0.5.5, que se vuelve a pedir. */
        val full: Boolean = false, val uname: String? = null, val dname: String? = null, val picture: String? = null, val banner: String? = null,
        val website: String? = null, val lud16: String? = null, val pdate: Long = 0,
    ) {
        fun profile() = io.github.oluengo.tansu.data.People.Profile(uname, dname, nip05, about, picture, banner, website, lud16, pdate)
    }
    /** «Te siguen» de una cuenta (aproximado): quién tiene su npub en su lista de seguidos (kind 3). */
    data class Followers(val loading: Boolean = false, val failed: Boolean = false, val list: Map<String, Long> = emptyMap(), val capped: Boolean = false,
        /** Cuándo se guardó (ms); [stale]: al actualizar no contestaron los relés y se queda lo guardado. */
        val at: Long = 0, val stale: Boolean = false)

    enum class LeakPhase { INTRO, SIGN, WAIT, TIMEOUT, SAFE, LEAKED }
    data class LeakState(val pubkey: String, val phase: LeakPhase, val t0: Long = 0, val result: Leak.Result? = null, val at: Long = 0, val error: Throwable? = null)
    data class MyAppsState(val loading: Boolean = false, val apps: Set<String>? = null, val readOnly: Boolean = false)

    /** Paso actual de una operación larga (p. ej. «3 de 5» firmas). */
    data class Progress(val step: Int, val total: Int)

    private val FOLLOWERS_MAX = 2000
    /** Comprobar NIP-05: como mucho 4 webs a la vez (con listas grandes, 50 a la vez agotaban la memoria). */
    private val nip05Gate = kotlinx.coroutines.sync.Semaphore(4)
    /** Lo pesado (firmas, JSON) fuera del hilo de la pantalla: con miles de eventos, Android cerraba la app por no responder. */
    private suspend fun <T> cpu(block: () -> T): T = withContext(Dispatchers.Default) { block() }
    /** De cada autor, su evento más reciente con firma válida (solo se comprueba lo necesario, no todas las copias). */
    private fun latestValidByAuthor(evs: List<Event>): Map<String, Event> =
        evs.groupBy { it.pubkey }.mapNotNull { (pk, l) -> l.distinctBy { it.id }.sortedByDescending { it.createdAt }.firstOrNull { io.github.oluengo.tansu.nostr.EventSigning.verify(it) }?.let { pk to it } }.toMap()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    private val cache = HashMap<String, Snapshot>()
    private val monCache = java.util.concurrent.ConcurrentHashMap<String, MonitorInfo>()
    private val monAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val followsCache = java.util.concurrent.ConcurrentHashMap<String, Map<String, Int>>()

    /** Señales de fiabilidad de [relay] para la cuenta activa (todas opcionales). */
    fun signals(relay: String): RelaySignals {
        val st = _state.value
        val snap = st.snapshot
        val mon = st.monitors[relay]
        val hist = stats.history(relay)
        val ret = st.pubkey?.let { stats.retention(it, relay) }
        return RelaySignals(
            monOnline = mon?.online, monTotal = mon?.total, monLast = mon?.last,
            histOk = hist?.first, histTotal = hist?.second,
            lost = ret?.first, kept = ret?.second,
            follows = st.follows?.let { it[relay] ?: 0 },
            ms = snap?.latency?.get(relay) ?: mon?.ms,
        )
    }

    fun rating(relay: String): RelayRating? = RelayRating.of(signals(relay))

    /** Pide a los monitores lo que saben de [relays] (como mucho cada 30 min por relay). */
    fun askMonitors(relays: Collection<String>) {
        val t = System.currentTimeMillis()
        val todo = relays.filter { (monAsked[it] ?: 0) < t - 30 * 60_000 }
        if (todo.isEmpty()) return
        todo.forEach { monAsked[it] = t }
        scope.launch {
            val m = try { reputation.monitors(todo) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
            monCache.putAll(m)
            _state.update { it.copy(monitors = HashMap(monCache)) }
        }
    }
    // HashMap sincronizado: un relay sin ficha se guarda como null (ConcurrentHashMap no admite null)
    private val infoCache: MutableMap<String, io.github.oluengo.tansu.nostr.RelayInfo?> = java.util.Collections.synchronizedMap(HashMap())

    /** Vuelve a leer la ficha de un relay (y recarga). */
    fun reloadInfo(relay: String) { infoCache.remove(relay); refresh() }

    /** Ficha de un relay que no es de la cuenta (p. ej. añadido a mano). */
    suspend fun infoOf(relay: String): io.github.oluengo.tansu.nostr.RelayInfo? {
        askMonitors(listOf(relay))
        if (!infoCache.containsKey(relay)) infoCache[relay] = infoClient.fetch(relay)
        _state.update { it.copy(info = synchronized(infoCache) { HashMap(infoCache) }) }
        return infoCache[relay]
    }

    /** Copia a [relay] los datos elegidos (cada uno, sus eventos tal cual). Devuelve cuántos datos llegaron. */
    suspend fun copyItemsTo(relay: String, todo: List<List<Event>>): Result<Int> = attempt {
        var n = 0
        todo.forEachIndexed { i, ev -> _progress.value = Progress(i + 1, todo.size); if (runCatching { vault.copyTo(listOf(relay), ev) }.isSuccess) { n++; markAt(relay, ev, true) } }
        if (todo.isNotEmpty() && n == 0) throw VaultException(VaultException.Reason.OFFLINE)
        refresh()
        n
    }
    private var loadJob: Job? = null

    fun start() {
        scope.launch {
            accounts.state.map { it.current?.pubkey }.distinctUntilChanged().collect { pk ->
                val cached = pk?.let { cache[it] }
                _state.value = State(
                    pk, if (cached != null) Load.Ready(cached) else Load.Loading,
                    info = synchronized(infoCache) { HashMap(infoCache) }, monitors = HashMap(monCache), follows = pk?.let { followsCache[it] },
                )
                if (pk != null) refresh()
            }
        }
    }

    fun refresh() {
        val pk = _state.value.pubkey ?: return
        loadJob?.cancel()
        _state.update { it.copy(refreshing = true) }
        loadJob = scope.launch {
            val r = try { vault.load(pk) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (_state.value.pubkey != pk) return@launch
            val r2 = r?.let { carry(it) }
            if (r2 != null) { cache[pk] = r2; runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { stats.record(r) } } }
            _state.update {
                it.copy(
                    load = when {
                        r2 != null -> Load.Ready(r2)
                        it.load is Load.Ready -> it.load
                        else -> Load.Failed
                    },
                    refreshing = false,
                    rejections = HashMap(pool.rejections),
                    statsTick = it.statsTick + 1,
                )
            }
            if (r != null) {
                askMonitors(r.relays)
                if (!followsCache.containsKey(pk)) scope.launch {
                    val f = try { reputation.follows(pk, r.relays) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                    if (f != null) { followsCache[pk] = f; if (_state.value.pubkey == pk) _state.update { it.copy(follows = f) } }
                }
            }
            // Fichas NIP-11 de los relays que aún no tenemos (se guardan mientras la app está abierta)
            r?.relays?.filter { !infoCache.containsKey(it) }?.takeIf { it.isNotEmpty() }?.let { missing ->
                infoCache.putAll(try { infoClient.fetchAll(missing) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() })
                _state.update { it.copy(info = synchronized(infoCache) { HashMap(infoCache) }) }
            }
        }
    }

    private fun account(): Account = accounts.current ?: throw VaultException(VaultException.Reason.READ_ONLY)

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: VaultException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(VaultException(VaultException.Reason.OFFLINE, e))
    } finally {
        _progress.value = null
    }

    suspend fun open(entry: Entry): Result<Opened> = attempt {
        _state.value.opened[entry.d]?.let { return@attempt it }
        val o = vault.open(entry, signer.crypto(account()))
        _state.update { it.copy(opened = it.opened + (entry.d to o)) }
        o
    }

    suspend fun openList(e: Event): Result<List<List<String>>> = attempt {
        _state.value.listPrivate[e.address]?.let { return@attempt it }
        val plain = vault.decode(e.content, signer.crypto(account()))
        val items = Lists.parsePrivate(plain) ?: throw VaultException(VaultException.Reason.UNREADABLE)
        _state.update { it.copy(listPrivate = it.listPrivate + (e.address to items)) }
        items
    }

    /** Guarda el texto editado (cifrado). Solo entradas ya descifradas y cifradas con NIP-44. */
    suspend fun save(entry: Entry, text: String): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val old = _state.value.opened[entry.d] ?: throw VaultException(VaultException.Reason.UNREADABLE)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        trash.add(a.pubkey, entry)
        vault.write(signer.crypto(a), snap.relays, entry.d, text, old.manifest, entry) { i, n -> _progress.value = Progress(i, n) }
        _state.update { it.copy(opened = it.opened + (entry.d to old.copy(text = text))) }
        refresh()
    }

    /** Guarda una lista NIP-51 editada (privados cifrados; públicos solo se quitan). Copia la anterior a la papelera. */
    suspend fun saveList(e: Event, public: List<List<String>>, private: List<List<String>>): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        // Si tenía parte privada, hay que haberla descifrado antes para no perderla.
        if (Lists.hasPrivate(e) && _state.value.listPrivate[e.address] == null) throw VaultException(VaultException.Reason.UNREADABLE)
        val label = e.tag("title") ?: e.tag("d")?.takeIf { it.isNotEmpty() } ?: "kind ${e.kind}"
        trash.add(a.pubkey, label, listOf(e))
        val saved = vault.writeList(signer.crypto(a), snap.relays, e, public, private)
        val lists = snap.lists.map { if (it.address == e.address) saved else it }
        _state.update {
            it.copy(
                load = Load.Ready(snap.copy(lists = lists)).also { r -> cache[a.pubkey] = r.snapshot },
                listPrivate = it.listPrivate + (saved.address to private),
            )
        }
    }

    /** Copia la entrada a otra cuenta: se descifra con esta y se vuelve a cifrar para la otra. */
    suspend fun copyTo(entry: Entry, target: Account): Result<Unit> = attempt {
        if (!target.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val opened = _state.value.opened[entry.d] ?: open(entry).getOrThrow()
        val relays = vault.relaysFor(target.pubkey)
        // TAN-012: lo que ya hubiera en esa cuenta va antes a su papelera (y su fecha cuenta para escribir después)
        val existing = vault.entryAt(relays, target.pubkey, entry.d) ?: cache[target.pubkey]?.entries?.firstOrNull { it.d == entry.d }
        if (existing != null) trash.add(target.pubkey, existing)
        vault.write(signer.crypto(target), relays, entry.d, opened.text, opened.manifest, existing, newFormat = entry.set != null) { i, n ->
            _progress.value = Progress(i, n)
        }
        cache.remove(target.pubkey)
    }

    /** Copia una entrada o lista (eventos ya firmados) a los relays de la cuenta donde falta. Devuelve en cuántos. */
    suspend fun syncCopies(events: List<Event>): Result<Int> = attempt {
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val targets = snap.copies(events).filter { it.needsSync }.map { it.relay }
        val n = vault.syncCopies(snap, events)
        targets.forEach { markAt(it, events, true) }
        refresh()
        n
    }

    /** Copia los eventos tal cual a un relay concreto (puede ser uno que no esté en la lista de la cuenta). */
    suspend fun copyToRelay(events: List<Event>, relay: String): Result<Int> = attempt {
        val n = vault.copyTo(listOf(relay), events)
        markAt(relay, events, true)
        refresh()
        n
    }

    /** Borra solo de un relay (NIP-09 enviado únicamente a ese relay). Antes guarda copia en la papelera. */
    suspend fun deleteFromRelay(events: List<Event>, label: String, relay: String): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        trash.add(a.pubkey, label, events)
        val dv = vault.deleteFrom(signer.crypto(a), listOf(relay), events)
        markAt(relay, events, false); forgetIfGone(events)
        if (_state.value.snapshot?.relays?.any { it != relay } == true) partialDel.add(dv.id)
        stats.forget(a.pubkey, events.map { it.address }, relay)
        refresh()
    }

    /** Borra en Nostr (NIP-09) tras guardar una copia local en la papelera. */
    /** Borra los restos de una entrada (partes que no son de su copia: de una anterior o cortada a medias). TAN-012. */
    suspend fun deleteLeftovers(entry: Entry): Result<Int> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val n = vault.deleteLeftovers(signer.crypto(a), snap.relays, entry)
        reloadNow()
        n
    }

    suspend fun delete(entry: Entry): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val item = trash.add(a.pubkey, entry)
        try {
            vault.delete(signer.crypto(a), snap.relays, entry)
        } catch (e: Exception) {
            trash.remove(item.id)
            throw e
        }
        _state.update { s ->
            s.copy(
                opened = s.opened - entry.d,
                load = Load.Ready(snap.copy(entries = snap.entries.filterNot { it.d == entry.d })).also { cache[a.pubkey] = it.snapshot },
            )
        }
    }

    /** Vuelve a publicar una copia de la papelera con su cuenta. */
    suspend fun restore(item: TrashItem): Result<Unit> = attempt {
        val a = accounts.find(item.pubkey) ?: throw VaultException(VaultException.Reason.READ_ONLY)
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val relays = vault.relaysFor(a.pubkey)
        if (item.events.none { it.kind == io.github.oluengo.tansu.nostr.Kinds.APP_DATA || it.kind in Lists.KINDS }) {
            // Actividad (notas, reacciones…): se vuelve a subir tal cual, ya firmada; no se firma nada nuevo
            val per = vault.upload(relays, item.events) { i, n -> _progress.value = Progress(i, n) }
            if (per.values.all { it == 0 }) throw VaultException(VaultException.Reason.OFFLINE)
            saveCache(a.pubkey, item.events)
            trash.remove(item.id)
            if (a.pubkey == _state.value.pubkey) { refresh(); loadActivity(force = true) }
            return@attempt
        }
        val crypto = signer.crypto(a)
        // TAN-012: siempre después de lo que hay ahora en esas direcciones (si no, los relés se quedarían con lo de ahora)
        val addrs = item.events.map { it.address }.toSet()
        val now0 = (cache[a.pubkey] ?: _state.value.snapshot?.takeIf { it.pubkey == a.pubkey })?.let { s -> s.entries.flatMap { it.events + it.leftovers } + s.lists }
            .orEmpty().filter { it.address in addrs }.maxOfOrNull { it.createdAt + 1 } ?: 0
        var i = 0
        item.events.forEach { e ->
            _progress.value = Progress(++i, item.events.size)
            vault.republish(crypto, relays, listOf(e), now0)
        }
        trash.remove(item.id)
        cache.remove(a.pubkey)
        if (a.pubkey == _state.value.pubkey) refresh()
    }

    // ---------- Operaciones en grupo ----------

    /** Resultado en un relay: hechos, fallidos (con el último motivo del relay) y, al borrar, los que siguen ahí. */
    data class RelayOutcome(val relay: String, val done: Int, val failed: Int = 0, val reason: String? = null, val ignored: Int = 0, val skipped: Int = 0)

    /** Un dato elegido: sus eventos y cómo se llama (para la papelera). */
    data class Pick(val key: String, val label: String, val events: List<Event>)

    /** Lo que tiene [relay] de [p] según la última carga (null = no lo sabemos: no respondió o no es de la cuenta). */
    fun hasAt(relay: String, p: Pick): Boolean? {
        val snap = _state.value.snapshot ?: return null
        if (relay !in snap.reached) return null
        return snap.copies(p.events).firstOrNull { it.relay == relay }?.state?.let { it != RelayCopy.State.MISSING }
    }

    /** Lo que le falta (o tiene anticuado) a [relay]; si no lo sabemos, todo. */
    fun missingAt(relay: String, p: Pick): Boolean {
        val snap = _state.value.snapshot ?: return true
        if (relay !in snap.reached) return true
        return snap.copies(p.events).firstOrNull { it.relay == relay }?.needsSync ?: true
    }

    /** Copia a varios relays lo que les falta de [picks]. Lo sin cifrar se salta (nunca se reenvía nada legible). */
    suspend fun groupCopy(relays: List<String>, picks: List<Pick>): Result<List<RelayOutcome>> = attempt {
        val ok = picks.filter { p -> !Activity.noResend(p.events) }
        val jobs = relays.associateWith { r -> ok.filter { missingAt(r, it) } }
        val total = jobs.values.sumOf { it.size }.coerceAtLeast(1)
        var step = 0
        val out = jobs.map { (r, todo) ->
            var done = 0
            todo.forEach { p ->
                _progress.value = Progress(++step, total)
                if (runCatching { vault.copyTo(listOf(r), p.events) }.isSuccess) { done++; markAt(r, p.events, true) }
            }
            RelayOutcome(r, done, todo.size - done, if (done < todo.size) pool.rejections[r] else null, skipped = picks.size - ok.size)
        }
        _progress.value = null
        reloadNow()
        out
    }

    /**
     * Borra [picks] de varios relays: una petición NIP-09 por relay (en tandas de 50 datos).
     * Lo que se quedaría sin ninguna copia va antes a la papelera (cifrado, como estaba).
     * Al acabar vuelve a cargar y cuenta lo que cada relay sigue teniendo (no todos hacen caso del borrado).
     */
    suspend fun groupDeleteFrom(relays: List<String>, picks: List<Pick>): Result<List<RelayOutcome>> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        orphans(relays, picks).forEach { trash.add(a.pubkey, it.label, it.events) }
        val crypto = signer.crypto(a)
        val jobs = relays.associateWith { r -> picks.filter { hasAt(r, it) != false } }
        val total = jobs.values.sumOf { (it.size + 49) / 50 }.coerceAtLeast(1)
        var step = 0
        val sent = jobs.map { (r, todo) ->
            var done = 0
            todo.chunked(50).forEach { chunk ->
                _progress.value = Progress(++step, total)
                runCatching { vault.deleteFrom(crypto, listOf(r), chunk.flatMap { it.events }) }.onSuccess { dv ->
                    done += chunk.size; markAt(r, chunk.flatMap { it.events }, false)
                    if (snap.relays.any { it !in relays }) partialDel.add(dv.id)
                }
            }
            stats.forget(a.pubkey, todo.flatMap { p -> p.events.map { it.address } }, r)
            Triple(r, todo, done)
        }
        _progress.value = null
        forgetIfGone(picks.flatMap { it.events })
        val after = reloadNow() ?: snap
        sent.map { (r, todo, done) ->
            val still = if (r in after.reached) todo.count { p -> after.copies(p.events).firstOrNull { it.relay == r }?.state.let { it != null && it != RelayCopy.State.MISSING } } else 0
            RelayOutcome(r, done - still.coerceAtMost(done), todo.size - done, if (done < todo.size) pool.rejections[r] else null, ignored = still)
        }
    }

    /** Datos de [picks] que, borrados de [relays], no quedarían en ningún otro relay que respondió. */
    fun orphans(relays: List<String>, picks: List<Pick>): List<Pick> {
        val snap = _state.value.snapshot ?: return emptyList()
        return picks.filter { p -> snap.copies(p.events).none { it.relay !in relays && it.state != RelayCopy.State.MISSING && it.state != RelayCopy.State.UNKNOWN } }
    }

    /** Copia varias entradas a otra cuenta (se descifran y se vuelven a cifrar para ella). Devuelve cuántas. */
    suspend fun groupCopyToAccount(entries: List<Entry>, target: Account): Result<Int> = attempt {
        if (!target.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        var n = 0
        entries.forEachIndexed { i, e ->
            _progress.value = Progress(i + 1, entries.size)
            if (copyTo(e, target).isSuccess) n++
        }
        _progress.value = null
        if (entries.isNotEmpty() && n == 0) throw VaultException(VaultException.Reason.OFFLINE)
        n
    }

    /** Carga ahora (esperando) y actualiza el estado. */
    private suspend fun reloadNow(): Snapshot? {
        val pk = _state.value.pubkey ?: return null
        loadJob?.cancel()
        val r = (try { vault.load(pk) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } ?: return null).let(::carry)
        cache[pk] = r
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { stats.record(r) } }
        if (_state.value.pubkey == pk) _state.update { it.copy(load = Load.Ready(r), refreshing = false, rejections = HashMap(pool.rejections), statsTick = it.statsTick + 1) }
        return r
    }

    // ---------- Actividad (TAN-006) ----------

    /** Lo que «Elegir por antigüedad» deja elegido al abrir la carpeta (nunca nada por defecto). */
    @Volatile var preselect: Set<String>? = null

    /** La nueva instantánea con la actividad que ya se había leído (las copias y borrados se apuntan con [markAt]). */
    private fun carry(r: Snapshot): Snapshot {
        val old = _state.value.snapshot?.takeIf { it.pubkey == r.pubkey }?.activity ?: cache[r.pubkey]?.activity
        return if (old != null) r.withActivity(old) else r
    }

    private fun setSnapshot(s: Snapshot) {
        cache[s.pubkey] = s
        if (_state.value.pubkey == s.pubkey) _state.update { it.copy(load = Load.Ready(s)) }
    }

    /** Tras copiar o borrar en un relay, se apunta ahí mismo (sin volver a leer toda la actividad). */
    private fun markAt(relay: String, events: List<Event>, has: Boolean) {
        val s = _state.value.snapshot ?: return
        val act = s.activity ?: return
        setSnapshot(s.withActivity(act.mark(relay, events, has)))
    }

    /** Lo borrado con Tansu que ya no queda en ningún relay sale de la actividad y de la copia local (la papelera lo guarda). */
    private fun forgetIfGone(events: List<Event>) {
        val s = _state.value.snapshot ?: return
        val act = s.activity ?: return
        val gone = events.filter { it.id in act.events && !Activity.isRepl(it.kind) && s.holders(it).isEmpty() }.map { it.id }.toSet()
        if (gone.isEmpty()) return
        setSnapshot(s.withActivity(act.without(gone)))
        dropCache(s.pubkey, gone)
    }

    private fun cacheFile(pk: String) = activityDir?.let { java.io.File(it, "$pk.jsonl") }
    private fun readCache(pk: String): List<Event> = runCatching { cacheFile(pk)?.takeIf { it.exists() }?.readLines()?.mapNotNull(Event::fromJson) }.getOrNull().orEmpty()
    private fun writeCache(pk: String, events: Collection<Event>) { runCatching { cacheFile(pk)?.let { f -> f.parentFile?.mkdirs(); val t = java.io.File(f.path + ".tmp"); t.writeText(Jsonl.write(events)); t.renameTo(f) } } }
    private fun saveCache(pk: String, add: List<Event>) { writeCache(pk, (readCache(pk) + add).distinctBy { it.id }) }
    private fun dropCache(pk: String, ids: Set<String>) { writeCache(pk, readCache(pk).filter { it.id !in ids }) }

    /** Lee toda la actividad de la cuenta (al entrar en Actividad, Relés o Herramientas; o con [force]). */
    fun loadActivity(force: Boolean = false) {
        val pk = _state.value.pubkey ?: return
        val s0 = _state.value.snapshot ?: return
        if (_state.value.actLoading || (s0.activity != null && !force)) return
        _state.update { it.copy(actLoading = true, actFailed = false) }
        scope.launch {
            val r = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val (act, forget) = vault.loadActivity(pk, s0.relays, readCache(pk), RelayPool.DEFAULT + RelayPool.ZAP_EXTRA)
                    writeCache(pk, (readCache(pk).filter { e -> forget.none { it.id == e.id } } + act.events.values.filter { !Activity.isRepl(it.kind) }).distinctBy { it.id })
                    act
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (_state.value.pubkey != pk) return@launch
            val s = _state.value.snapshot
            if (r != null && s != null) setSnapshot(s.withActivity(r))
            _state.update { it.copy(actLoading = false, actFailed = r == null) }
        }
    }

    /** Respuestas a [events] (notas y artículos) y, después, lo que se sabe de quien responde (para las pistas). */
    fun loadReplies(events: List<Event>) {
        val st0 = _state.value
        val snap = st0.snapshot ?: return
        val todo = events.filter { (it.kind == 1 || it.kind == 30023) && it.id !in repliesAsked }
        if (todo.isEmpty()) return
        repliesAsked += todo.map { it.id }
        scope.launch {
            val got = try { vault.replies(snap.relays, todo) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
            if (_state.value.pubkey != snap.pubkey) return@launch
            val all = todo.associate { it.id to emptyList<Event>() } + got
            _state.update { it.copy(replies = it.replies + all) }
            val who = got.values.flatten().map { it.pubkey }.distinct().filter { it != snap.pubkey && it !in _state.value.repliers }
            if (who.isEmpty()) return@launch
            val info = try { vault.repliers(snap.relays, who, follows()) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
            if (_state.value.pubkey == snap.pubkey) _state.update { it.copy(repliers = it.repliers + info) }
        }
    }
    private val repliesAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    fun loadCounts(e: Event) {
        val snap = _state.value.snapshot ?: return
        if (e.id in _state.value.counts || !countsAsked.add(e.id)) return
        scope.launch {
            val c = try { vault.counts(snap.relays, e) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { null } ?: return@launch
            _state.update { it.copy(counts = it.counts + (e.id to c)) }
        }
    }
    private val countsAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Seguidos de la cuenta (su kind 3) y silenciados (10000: público y, si ya se descifró, privado). */
    fun follows(): Set<String> = _state.value.snapshot?.activity?.folders?.get("account")?.firstOrNull { it.kind == 3 }?.tagValues("p")
        ?.map { it.trim().lowercase() }?.filter { io.github.oluengo.tansu.nostr.Nip19.isHex64(it) }?.toSet().orEmpty()
    fun muted(): Set<String> {
        val st = _state.value
        val l = st.snapshot?.lists?.firstOrNull { it.kind == 10000 } ?: return emptySet()
        return (l.tags + st.listPrivate[l.address].orEmpty()).filter { it.size > 1 && it[0] == "p" }.map { it[1] }.toSet()
    }

    /** Pistas de una respuesta y si parece spam (nunca se marca nada solo). */
    fun hints(r: Event): List<Pair<Spam.Hint, Int>> {
        val st = _state.value
        return Spam.hints(r, st.repliers[r.pubkey], Spam.textCounts(st.replies.values.flatten()))
    }
    fun maybeSpam(r: Event, follows: Set<String> = follows()): Boolean = Spam.maybe(r, _state.value.pubkey.orEmpty(), follows, hints(r))

    /** «Es spam»: silenciar en la lista de silenciados (privada) y, solo si se pide, denunciar (NIP-56, público). */
    suspend fun spam(pubkeys: List<String>, replies: List<Event>, mute: Boolean, report: Boolean): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val crypto = signer.crypto(a)
        if (mute) {
            val old = snap.lists.firstOrNull { it.kind == 10000 }
            if (old != null) trash.add(a.pubkey, old.tag("title") ?: "kind 10000", listOf(old))
            val saved = vault.mute(crypto, snap.relays, old, pubkeys)
            if (saved != null) {
                val priv = Lists.parsePrivate(vault.decode(saved.content, crypto)).orEmpty()
                val lists = if (old == null) snap.lists + saved else snap.lists.map { if (it.address == saved.address) saved else it }
                setSnapshot(snap.copy(lists = lists).withActivity(snap.activity))
                _state.update { it.copy(listPrivate = it.listPrivate + (saved.address to priv)) }
            }
        }
        if (report) pubkeys.forEach { pk -> vault.report(crypto, snap.relays, pk, replies.filter { it.pubkey == pk }.map { it.id }) }
    }

    /** Todo lo firmado de la cuenta (datos, listas y actividad, también lo que solo está en caché), una línea por evento. */
    fun exportAll(): String {
        val s = _state.value.snapshot ?: return ""
        val all = (s.entries.flatMap { it.events } + s.lists + s.activity?.events?.values.orEmpty()).distinctBy { it.id }.sortedBy { it.createdAt }
        return Jsonl.write(all)
    }

    fun readImport(text: String): Jsonl.Read = Jsonl.read(text, _state.value.pubkey.orEmpty())

    /** Vuelve a subir eventos tal cual (ya firmados) a [relays]. */
    suspend fun upload(relays: List<String>, events: List<Event>): Result<Map<String, Int>> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val per = vault.upload(relays, events) { i, n -> _progress.value = Progress(i, n) }
        reloadNow(); loadActivity(force = true)
        per
    }

    /** Peticiones de borrado que se mandaron a propósito solo a algunos relays: «Reenviar mis borrados» no las extiende. */
    private val partialDel = object {
        private val f = activityDir?.let { java.io.File(it, "partialdel.txt") }
        fun all(): Set<String> = runCatching { f?.takeIf { it.exists() }?.readLines()?.toSet() }.getOrNull().orEmpty()
        fun add(id: String) { runCatching { f?.let { it.parentFile?.mkdirs(); it.writeText((all() + id).toList().takeLast(2000).joinToString("\n")) } } }
    }

    /** Borrados que se reenviarían (sin los parciales) y, por relay, cuántos le faltan. */
    fun resendPlan(): Triple<List<Event>, Map<String, Int>, Int> {
        val s = _state.value.snapshot ?: return Triple(emptyList(), emptyMap(), 0)
        val all = s.activity?.folders?.get("deletions").orEmpty()
        val skip = partialDel.all()
        val dels = all.filter { it.id !in skip }
        val relays = s.relays.filter { it in s.reached }
        return Triple(dels, relays.associateWith { r -> dels.count { r !in s.holders(it) } }, all.size - dels.size)
    }

    /** Reenviar mis borrados: cada petición, tal cual, a los relays de la cuenta que no la tienen. */
    suspend fun resendDeletions(): Result<List<RelayOutcome>> = attempt {
        val (dels, miss, _) = resendPlan()
        val s = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val total = miss.values.sum().coerceAtLeast(1)
        var step = 0
        miss.keys.map { r ->
            val todo = dels.filter { r !in s.holders(it) }
            var done = 0
            todo.forEach { e -> _progress.value = Progress(++step, total); if (runCatching { vault.copyTo(listOf(r), listOf(e)) }.isSuccess) { done++; markAt(r, listOf(e), true) } }
            RelayOutcome(r, done, todo.size - done, if (done < todo.size) pool.rejections[r] else null)
        }
    }

    // ---------- Más detalle en Actividad (TAN-010) ----------

    /** Cuándo se pidió el perfil de cada persona (para no pedirlo en bucle). */
    private val peopleAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val FV_MAX = 20
    private val refsAsked = java.util.Collections.synchronizedSet(HashSet<String>())
    private val peopleFile get() = activityDir?.let { java.io.File(it, "people.json") }

    /** Caché de nombres en el dispositivo (solo nombre y NIP-05 de quien sale en tu actividad). */
    private fun readPeople(): Map<String, Person> = runCatching {
        val o = io.github.oluengo.tansu.nostr.NostrJson.parseToJsonElement(peopleFile!!.readText()) as kotlinx.serialization.json.JsonObject
        o.mapValues { (_, v) ->
            val p = v as kotlinx.serialization.json.JsonObject
            fun f(k: String) = (p[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            Person(f("name"), f("nip05"), (p["ok"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true", (p["at"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 0, f("about").orEmpty(),
                full = (p["full"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true", uname = f("uname"), dname = f("dname"), picture = f("picture"), banner = f("banner"),
                website = f("website"), lud16 = f("lud16"), pdate = (p["pdate"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 0)
        }
    }.getOrDefault(emptyMap())

    private fun savePeople(m: Map<String, Person>) = runCatching {
        // Hasta 3.000 personas (antes 800: con listas grandes, los nombres se perdían y se volvían a pedir)
        val keep = m.entries.toList().takeLast(3000)
        peopleFile?.let { f ->
            f.parentFile?.mkdirs()
            f.writeText(kotlinx.serialization.json.buildJsonObject {
                keep.forEach { (k, p) -> put(k, kotlinx.serialization.json.buildJsonObject { p.name?.let { put("name", kotlinx.serialization.json.JsonPrimitive(it)) }; p.nip05?.let { put("nip05", kotlinx.serialization.json.JsonPrimitive(it)) }; if (p.about.isNotEmpty()) put("about", kotlinx.serialization.json.JsonPrimitive(p.about)); put("ok", kotlinx.serialization.json.JsonPrimitive(p.nip05ok)); put("at", kotlinx.serialization.json.JsonPrimitive(p.at))
                    if (p.full) put("full", kotlinx.serialization.json.JsonPrimitive(true))
                    listOf("uname" to p.uname, "dname" to p.dname, "picture" to p.picture, "banner" to p.banner, "website" to p.website, "lud16" to p.lud16).forEach { (k, v) -> v?.let { put(k, kotlinx.serialization.json.JsonPrimitive(it)) } }
                    if (p.pdate > 0) put("pdate", kotlinx.serialization.json.JsonPrimitive(p.pdate)) }) }
            }.toString())
        }
    }

    /** NIP-57: «nostrPubkey» del servidor LNURL de una dirección Lightning (null si no se puede saber). */
    private suspend fun lnServerKey(lud16: String?): String? = withContext(Dispatchers.IO) {
        val url = io.github.oluengo.tansu.data.ZapsIn.lnurlUrl(lud16) ?: return@withContext null
        val c = http ?: return@withContext null
        runCatching {
            c.newBuilder().callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build().newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                val src = r.body?.source() ?: return@use null
                if (!r.isSuccessful || src.request(64L * 1024 + 1)) return@use null
                io.github.oluengo.tansu.data.ZapsIn.serverKey(src.buffer.readUtf8())
            }
        }.getOrNull()
    }

    private suspend fun checkNip05(pk: String, nip05: String): Boolean = withContext(Dispatchers.IO) {
        val m = Regex("""^([^@\s]+)@([a-z0-9.-]+\.[a-z]{2,})$""", RegexOption.IGNORE_CASE).matchEntire(nip05) ?: return@withContext false
        val c = http ?: return@withContext false
        nip05Gate.withPermit { runCatching {
            c.newBuilder().callTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
                .newCall(okhttp3.Request.Builder().url("https://${m.groupValues[2]}/.well-known/nostr.json?name=${java.net.URLEncoder.encode(m.groupValues[1], "UTF-8")}").build())
                .execute().use { r ->
                    // Algunas webs devuelven su lista entera (varios MB): más de 256 kB, no se lee y queda «sin comprobar»
                    val src = r.body?.source() ?: return@use false
                    if (src.request(256L * 1024 + 1)) return@use false
                    val o = io.github.oluengo.tansu.nostr.NostrJson.parseToJsonElement(src.buffer.readUtf8()) as kotlinx.serialization.json.JsonObject
                    ((o["names"] as? kotlinx.serialization.json.JsonObject)?.get(m.groupValues[1]) as? kotlinx.serialization.json.JsonPrimitive)?.content == pk
                }
        }.getOrDefault(false) }
    }

    /** Perfiles (kind 0) de las personas que salen, por tandas y en caché. NIP-05 solo si se comprueba. */
    fun loadPeople(pubkeys: Collection<String>) {
        if (_state.value.people.isEmpty()) readPeople().takeIf { it.isNotEmpty() }?.let { m -> _state.update { it.copy(people = m + it.people) } }
        val now = System.currentTimeMillis()
        // Solo claves válidas: una etiqueta «p» mal formada en la petición hace que el relé rechace la tanda entera
        val miss = pubkeys.map { it.trim().lowercase() }.distinct().filter { pk ->
            val p = _state.value.people[pk]
            io.github.oluengo.tansu.nostr.Nip19.isHex64(pk) && (p == null || !p.full || (p.name == null && now - p.at > 24 * 3600 * 1000L)) && now - (peopleAsked[pk] ?: 0) > 120_000 && peopleAsked.put(pk, now).let { true }
        }
        if (miss.isEmpty()) return
        val relays = (RelayPool.INDEXERS + (_state.value.snapshot?.relays.orEmpty()) + RelayPool.DEFAULT).distinct()
        scope.launch {
            for (part in miss.chunked(50)) {
                val evs = try { pool.query(relays, listOf(io.github.oluengo.tansu.nostr.Filter(kinds = listOf(0), authors = part)), 8000) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                // Si no llega nada de la tanda (relés que no contestan), no se apunta como «sin nombre»: se vuelve a pedir pasados 2 minutos
                if (evs.isEmpty()) continue
                val latest = cpu { latestValidByAuthor(evs.filter { it.kind == 0 }) }
                val got = cpu { part.associateWith { pk ->
                    // Todo el perfil (para la ficha y el .csv); fotos y portada solo por https://
                    val pr = latest[pk]?.let { io.github.oluengo.tansu.data.People.profile(it) }
                    Person(pr?.shown, pr?.nip05, false, System.currentTimeMillis(), pr?.about.orEmpty(), full = true, uname = pr?.name, dname = pr?.displayName,
                        picture = pr?.picture, banner = pr?.banner, website = pr?.website, lud16 = pr?.lud16, pdate = pr?.createdAt ?: 0)
                } }
                // Los nombres, en cuanto llegan; el NIP-05 se comprueba después, en paralelo
                _state.update { it.copy(people = it.people + got) }
                val checked = got.filterValues { it.nip05 != null }.map { (pk, p) -> async { pk to p.copy(nip05ok = checkNip05(pk, p.nip05!!)) } }.awaitAll()
                if (checked.isNotEmpty()) _state.update { it.copy(people = it.people + checked) }
            }
            val all = _state.value.people
            withContext(Dispatchers.IO) { savePeople(all) }
        }
    }

    // «Sigues» y «Te siguen» (pedido por Oscar el 25-12-2026): solo para ver y abrir; Tansu no cambia la lista de seguidos.
    // «Te siguen» es aproximado: listas de seguidos (kind 3) con la npub de la cuenta, en sus relés y los de Tansu (hasta 2.000).
    // «Te siguen» se guarda en el dispositivo con su fecha: al entrar se enseña lo guardado y solo se vuelve a buscar
    // si tiene más de 1 día (o al tocar «Actualizar»).
    private fun followersFile(pk: String) = activityDir?.let { java.io.File(it, "followers-$pk.json") }
    private fun readFollowers(pk: String): Followers? = runCatching {
        val o = io.github.oluengo.tansu.nostr.NostrJson.parseToJsonElement(followersFile(pk)!!.readText()) as kotlinx.serialization.json.JsonObject
        val l = (o["list"] as kotlinx.serialization.json.JsonObject).mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content.toLong() }
        Followers(list = l, capped = (o["capped"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true", at = (o["at"] as kotlinx.serialization.json.JsonPrimitive).content.toLong())
    }.getOrNull()
    private fun saveFollowers(pk: String, f: Followers) = runCatching {
        followersFile(pk)?.let { file ->
            file.parentFile?.mkdirs()
            file.writeText(kotlinx.serialization.json.buildJsonObject {
                put("at", kotlinx.serialization.json.JsonPrimitive(f.at)); put("capped", kotlinx.serialization.json.JsonPrimitive(f.capped))
                put("list", kotlinx.serialization.json.buildJsonObject { f.list.forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) } })
            }.toString())
        }
    }

    fun loadFollowers(force: Boolean = false) {
        val st = _state.value
        val pk = st.pubkey ?: return
        val cur = st.followers[pk] ?: readFollowers(pk)?.also { f -> _state.update { it.copy(followers = it.followers + (pk to f)) } }
        if (cur != null && (cur.loading || (!force && (cur.failed || System.currentTimeMillis() - cur.at < 24 * 3600 * 1000L)))) return
        val relays = (st.snapshot?.relays.orEmpty() + RelayPool.DEFAULT).distinct()
        _state.update { it.copy(followers = it.followers + (pk to (cur ?: Followers()).copy(loading = true, failed = false))) }
        scope.launch {
            val f = try {
                val evs = pool.query(relays, listOf(io.github.oluengo.tansu.nostr.Filter(kinds = listOf(3), tags = mapOf("p" to listOf(pk)), limit = FOLLOWERS_MAX)), 8000)
                val m = cpu { latestValidByAuthor(evs.filter { it.pubkey != pk && it.kind == 3 }).mapValues { it.value.createdAt } }
                // Los relés no contestan: se queda lo guardado
                if (m.isEmpty() && cur?.list?.isNotEmpty() == true) cur.copy(loading = false, stale = true)
                else Followers(list = m, capped = evs.distinctBy { it.pubkey }.size >= FOLLOWERS_MAX, at = System.currentTimeMillis()).also { withContext(Dispatchers.IO) { saveFollowers(pk, it) } }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { cur?.takeIf { it.list.isNotEmpty() }?.copy(loading = false, stale = true) ?: Followers(failed = true) }
            _state.update { it.copy(followers = it.followers + (pk to f)) }
        }
    }

    fun loadTheirFollows(pk: String) {
        if (pk in _state.value.theirFollows) return
        _state.update { it.copy(theirFollows = it.theirFollows + (pk to 0)) }
        val relays = (RelayPool.INDEXERS + _state.value.snapshot?.relays.orEmpty() + RelayPool.DEFAULT).distinct()
        scope.launch {
            val n = try {
                val evs = pool.query(relays, listOf(io.github.oluengo.tansu.nostr.Filter(kinds = listOf(3), authors = listOf(pk), limit = 1)), 6000)
                cpu { latestValidByAuthor(evs.filter { it.kind == 3 })[pk]?.tagValues("p")?.size ?: -1 }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { -1 }
            _state.update { it.copy(theirFollows = it.theirFollows + (pk to n)) }
        }
    }

    /**
     * Zaps recibidos (pedido por Oscar el 26-12-2026; sin ID): recibos 9735 con la npub de la cuenta en «p», en sus relés y los de Tansu.
     * Solo se ven: no son eventos de la cuenta (no van a la actividad, ni a exportar, ni a «En riesgo»).
     */
    /** En cuántos relés se buscaron (y contestaron) los recibos de los zaps recibidos, por cuenta. */
    val zapInRelays = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun loadZapsIn(force: Boolean = false) {
        val st = _state.value
        val pk = st.pubkey ?: return
        if (pk in st.zapsIn && !force) return
        _state.update { it.copy(zapsIn = it.zapsIn + (pk to null), zapsInFailed = it.zapsInFailed - pk) }
        val relays = (st.snapshot?.relays.orEmpty() + RelayPool.DEFAULT + RelayPool.ZAP_EXTRA).distinct()
        scope.launch {
            try {
                val zf = io.github.oluengo.tansu.nostr.Filter(kinds = listOf(9735), tags = mapOf("p" to listOf(pk)), limit = 2000)
                val each = pool.queryEach(relays, listOf(zf, io.github.oluengo.tansu.nostr.Filter(kinds = listOf(0), authors = listOf(pk), limit = 3)), 8000).toMutableList()
                // 2.ª vuelta: los relés que piden las peticiones encontradas
                val more = RelayPool.zapHintRelays(each.flatMap { it.events }.filter { it.kind == 9735 }, relays.toSet())
                if (more.isNotEmpty()) each += pool.queryEach(more, listOf(zf), 8000)
                val evs = each.flatMap { it.events }.distinctBy { it.id }
                zapInRelays[pk] = each.count { it.reached }
                // TAN-017: la clave del servidor Lightning de la dirección (lud16) actual de la cuenta, para comprobar los recibos
                val lud16 = Vault.latestSigned(evs.filter { it.kind == 0 && it.pubkey == pk })[pk]?.let { People.profile(it).lud16 }
                val server = lnServerKey(lud16)
                val l = cpu { io.github.oluengo.tansu.data.ZapsIn.parse(evs.filter { it.kind == 9735 }, pk, server) }
                _state.update { it.copy(zapsIn = it.zapsIn + (pk to l)) }
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                _state.update { it.copy(zapsIn = it.zapsIn + (pk to emptyList()), zapsInFailed = it.zapsInFailed + pk) }
            }
        }
    }

    /** Relés que usa [pk]: su lista NIP-65 (kind 10002), «lee», «escribe» o las dos. */
    fun loadRelaysOf(pk: String) {
        if (pk in _state.value.relaysOf) return
        _state.update { it.copy(relaysOf = it.relaysOf + (pk to null)) }
        val relays = (RelayPool.INDEXERS + _state.value.snapshot?.relays.orEmpty() + RelayPool.DEFAULT).distinct()
        scope.launch {
            val l = try {
                val evs = pool.query(relays, listOf(io.github.oluengo.tansu.nostr.Filter(kinds = listOf(10002), authors = listOf(pk), limit = 3)), 6000)
                cpu { latestValidByAuthor(evs.filter { it.kind == 10002 })[pk]?.let { io.github.oluengo.tansu.data.People.nip65(it) }.orEmpty() }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            _state.update { it.copy(relaysOf = it.relaysOf + (pk to l)) }
        }
    }

    // ---------- Copia y versiones de tu lista de seguidos (pedido por Oscar el 26-12-2026; sin ID) ----------
    // Versiones: las que guardan los relés (de la cuenta, de Tansu e índices) y las que guardas tú en este dispositivo
    // (solo a mano, hasta 20). Restaurar enseña antes qué cambia y firma una lista nueva (la actual va antes a la papelera).

    /** La lista leída de un archivo («Restaurar desde un archivo…»), mientras se enseña qué cambia. */
    var fvFile: Event? = null

    /** Tu lista de seguidos actual (kind 3). */
    fun myFollows(): Event? = _state.value.snapshot?.activity?.folders?.get("account")?.firstOrNull { it.kind == 3 }

    private fun fverFile(pk: String) = activityDir?.let { java.io.File(it, "fver-$pk.jsonl") }
    fun deviceVersions(pk: String = _state.value.pubkey.orEmpty()): List<Event> =
        runCatching { Jsonl.read(fverFile(pk)!!.readText(), pk).events.filter { it.kind == 3 }.sortedByDescending { it.createdAt } }.getOrDefault(emptyList())

    /** Guarda la lista actual en este dispositivo (solo a mano). */
    fun saveDeviceVersion(): Boolean {
        val pk = _state.value.pubkey ?: return false
        val e = myFollows() ?: return false
        val l = (listOf(e) + deviceVersions(pk).filter { it.id != e.id }).sortedByDescending { it.createdAt }.take(FV_MAX)
        val ok = runCatching { fverFile(pk)!!.also { it.parentFile?.mkdirs() }.writeText(Jsonl.write(l)) }.isSuccess
        _state.update { it.copy(fvTick = it.fvTick + 1) }
        return ok
    }
    fun forgetDeviceVersion(id: String) {
        val pk = _state.value.pubkey ?: return
        runCatching { fverFile(pk)!!.writeText(Jsonl.write(deviceVersions(pk).filter { it.id != id })) }
        _state.update { it.copy(fvTick = it.fvTick + 1) }
    }

    data class FollowVersion(val event: Event, val relays: Set<String>, val device: Boolean)

    /** Todas las versiones conocidas, de la más nueva a la más vieja (la actual incluida). */
    fun followVersions(): List<FollowVersion> {
        val st = _state.value
        val pk = st.pubkey ?: return emptyList()
        val m = LinkedHashMap<String, FollowVersion>()
        fun add(e: Event, relay: String?, device: Boolean) {
            if (e.kind != 3 || e.pubkey != pk) return
            val o = m[e.id] ?: FollowVersion(e, emptySet(), false)
            m[e.id] = o.copy(relays = if (relay != null) o.relays + relay else o.relays, device = o.device || device)
        }
        val cur = myFollows()
        cur?.let { e -> add(e, null, false); st.snapshot?.holders(e)?.forEach { add(e, it, false) } }
        st.followVersions[pk].orEmpty().forEach { (u, l) -> l.forEach { add(it, u, false) } }
        deviceVersions(pk).forEach { add(it, null, true) }
        return m.values.sortedByDescending { it.event.createdAt }
    }

    fun loadFollowVersions(force: Boolean = false) {
        val st = _state.value
        val pk = st.pubkey ?: return
        if (pk in st.followVersions && !force) return
        _state.update { it.copy(followVersions = it.followVersions + (pk to null)) }
        val relays = (st.snapshot?.relays.orEmpty() + RelayPool.DEFAULT + RelayPool.INDEXERS).distinct()
        scope.launch {
            val m = try { withContext(Dispatchers.Default) { vault.followVersions(relays, pk) } } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
            _state.update { it.copy(followVersions = it.followVersions + (pk to m)) }
        }
    }

    /**
     * Restaurar tu lista de seguidos: si es tu lista más reciente (un archivo) se reenvía tal cual; si no, se firma una nueva
     * (toda la versión, o solo añadir las que faltan). La actual va antes a la papelera ([trashLabel]).
     */
    suspend fun restoreFollows(v: Event, addOnly: Boolean, trashLabel: String): Result<Event> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val cur = myFollows()
        val saved = if (!addOnly && io.github.oluengo.tansu.data.People.resendAsIs(v, cur)) {
            if (pool.publish(snap.relays, v) == 0) throw VaultException(VaultException.Reason.OFFLINE); v
        } else {
            if (cur != null) trash.add(a.pubkey, trashLabel, listOf(cur))
            vault.publishFollows(signer.crypto(a), snap.relays, io.github.oluengo.tansu.data.People.restoreTags(v, cur, addOnly),
                if (addOnly) cur?.content.orEmpty() else v.content, io.github.oluengo.tansu.data.People.restoreAt(System.currentTimeMillis() / 1000, cur))
        }
        // La lista nueva pasa a ser la actual (sin volver a leer toda la actividad)
        val s2 = _state.value.snapshot
        val act = s2?.activity
        if (s2 != null && act != null) {
            val evs = act.events - (cur?.id ?: "") + (saved.id to saved)
            var na = act.copy(events = evs)
            snap.relays.forEach { r -> na = na.mark(r, listOf(saved), true) }
            setSnapshot(s2.withActivity(na))
        }
        saved
    }

    /** Lo tuyo que va a [pk]: respuestas, reacciones, zaps y menciones (etiqueta p). */
    fun activityWith(pk: String): List<Event> =
        _state.value.snapshot?.activity?.folders?.values?.flatten().orEmpty().filter { e -> e.kind != 3 && e.tags.any { it.size > 1 && it[0] == "p" && it[1] == pk } }.sortedByDescending { it.createdAt }

    /** Los eventos a los que van respuestas, reacciones, reposts y zaps (un trozo de su texto en la lista). */
    fun loadRefs(events: Collection<Event>) {
        val snap = _state.value.snapshot ?: return
        val emb = events.mapNotNull { Detail.embedded(it) }
        if (emb.isNotEmpty()) _state.update { it.copy(refs = it.refs + emb.associateBy { e -> e.id }) }
        val have = _state.value.refs.keys + snap.activity?.events?.keys.orEmpty()
        val ids = events.mapNotNull { Detail.refOf(it) }.filter { it !in have && refsAsked.add(it) }.distinct()
        if (ids.isEmpty()) return
        // Las notas de otros suelen estar en sus relés: los de la cuenta, las pistas de la etiqueta «e» y los de Tansu
        val hints = events.flatMap { ev -> ev.tags.filter { it.size > 2 && it[0] == "e" && it[2].startsWith("wss://") }.map { it[2] } }.distinct().take(20)
        val relays = (snap.relays + hints + RelayPool.DEFAULT).distinct()
        scope.launch {
            for (part in ids.chunked(150)) {
                val got = try { pool.query(relays, listOf(io.github.oluengo.tansu.nostr.Filter(ids = part)), 6000) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val want = part.toSet()
                val ok = cpu { got.filter { it.id in want }.distinctBy { it.id }.filter { io.github.oluengo.tansu.nostr.EventSigning.verify(it) } }
                val found = ok.map { it.id }.toSet()
                _state.update { it.copy(refs = it.refs + ok.associateBy { e -> e.id }, refsMissing = it.refsMissing + part.filter { id -> id !in found }) }
                loadPeople(ok.map { it.pubkey })
            }
        }
    }

    /** El evento al que va [e] (si ya se tiene). */
    fun refEvent(e: Event): Event? {
        val st = _state.value
        Detail.embedded(e)?.let { return it }
        val id = Detail.refOf(e) ?: return null
        return st.refs[id] ?: st.snapshot?.activity?.events?.get(id)
    }

    /** ¿Se buscó ya la nota a la que va [e] y no estaba? */
    fun refMissing(e: Event): Boolean = Detail.refOf(e)?.let { it in _state.value.refsMissing && refEvent(e) == null } ?: false

    // ---------- ¿Clave filtrada? (TAN-007) ----------

    private var leakJob: kotlinx.coroutines.Job? = null

    /** Abre la pantalla: si no hay una comprobación en marcha para esta cuenta, empieza por el aviso. */
    fun leakOpen() {
        val pk = _state.value.pubkey ?: return
        val l = _state.value.leak
        if (l?.pubkey != pk || l.phase !in setOf(LeakPhase.SIGN, LeakPhase.WAIT)) _state.update { it.copy(leak = LeakState(pk, LeakPhase.INTRO)) }
    }

    /** Firma la petición, la manda a los relés del servicio y espera la respuesta hasta [Leak.TIMEOUT_S]. Nunca da nada por bueno. */
    fun leakCheck() {
        val a = accounts.current ?: return
        if (!a.canSign) return
        leakJob?.cancel()
        _state.update { it.copy(leak = LeakState(a.pubkey, LeakPhase.SIGN)) }
        leakJob = scope.launch {
            val crypto = signer.crypto(a)
            val req = try { vault.leakRequest(crypto) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val offline = (e as? VaultException)?.reason == VaultException.Reason.OFFLINE
                _state.update { it.copy(leak = if (offline) LeakState(a.pubkey, LeakPhase.TIMEOUT, error = e) else LeakState(a.pubkey, LeakPhase.INTRO, error = e)) }
                return@launch
            }
            val t0 = System.currentTimeMillis()
            _state.update { it.copy(leak = LeakState(a.pubkey, LeakPhase.WAIT, t0)) }
            var out = LeakState(a.pubkey, LeakPhase.TIMEOUT)
            while (System.currentTimeMillis() - t0 < Leak.TIMEOUT_S * 1000) {
                val left = Leak.TIMEOUT_S * 1000 - (System.currentTimeMillis() - t0)
                val ans = try { vault.leakAnswer(req, left.coerceIn(1000, 6000)) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                if (ans != null) {
                    val r = try { crypto.nip44Decrypt(ans.content, Leak.SERVICE)?.let(Leak::parse) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                    if (r != null) {
                        val at = System.currentTimeMillis()
                        out = LeakState(a.pubkey, if (r.status == Leak.Status.LEAKED) LeakPhase.LEAKED else LeakPhase.SAFE, t0, r, at)
                        runCatching { leakFile(a.pubkey)?.let { f -> f.parentFile?.mkdirs(); f.writeText("$at ${r.status.name.lowercase()}") } }
                    }
                    break
                }
                if (System.currentTimeMillis() - t0 < Leak.TIMEOUT_S * 1000 - 3000) kotlinx.coroutines.delay(3000) else break
            }
            if (_state.value.leak?.pubkey == a.pubkey) _state.update { it.copy(leak = out) }
        }
    }

    private fun leakFile(pk: String) = activityDir?.let { java.io.File(it, "leak-$pk.txt") }

    /** Fecha (ms) y resultado de la última comprobación; es lo único que se guarda. */
    fun lastLeak(pk: String): Pair<Long, Boolean>? = runCatching {
        leakFile(pk)?.takeIf { it.exists() }?.readText()?.trim()?.split(' ')?.let { (at, s) -> at.toLong() to (s == "leaked") }
    }.getOrNull()

    // ---------- Actividad que quizá no es tuya (TAN-007) ----------

    /** «Mis apps» de la cuenta activa: se lee y descifra de su copia NIP-78 (tansu/my-apps) una vez por sesión. */
    fun loadMyApps() {
        val a = accounts.current ?: return
        val snap = _state.value.snapshot ?: return
        if (snap.pubkey != a.pubkey || a.pubkey in _state.value.myApps) return
        val e = snap.entries.firstOrNull { it.d == MyApps.D }
        if (e == null || !a.canSign) { _state.update { it.copy(myApps = it.myApps + (a.pubkey to MyAppsState(readOnly = !a.canSign && e != null))) }; return }
        _state.update { it.copy(myApps = it.myApps + (a.pubkey to MyAppsState(loading = true))) }
        scope.launch {
            val apps = try { MyApps.decode(vault.open(e, signer.crypto(a)).text) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { null }
            _state.update { it.copy(myApps = it.myApps + (a.pubkey to MyAppsState(apps = apps))) }
        }
    }

    suspend fun saveMyApps(apps: Collection<String>): Result<Unit> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
        val text = MyApps.encode(apps)
        vault.write(signer.crypto(a), snap.relays, MyApps.D, text, null, snap.entries.firstOrNull { it.d == MyApps.D })
        _state.update { it.copy(myApps = it.myApps + (a.pubkey to MyAppsState(apps = MyApps.decode(text))), opened = it.opened - MyApps.D) }
        reloadNow()
    }

    private fun susFile(pk: String) = activityDir?.let { java.io.File(it, "sus-$pk.json") }
    private fun susState(pk: String): Suspicious.State = Suspicious.State.parse(runCatching { susFile(pk)?.takeIf { it.exists() }?.readText() }.getOrNull())
    private fun susSave(pk: String, s: Suspicious.State) { runCatching { susFile(pk)?.let { f -> f.parentFile?.mkdirs(); f.writeText(s.toJson()) } } }

    /** Avisos de la cuenta activa (vacío hasta que se lee la actividad). La primera vez guarda lo visto, para enseñar después qué cambió. */
    fun notices(): List<Suspicious.Notice> {
        val st = _state.value
        val snap = st.snapshot ?: return emptyList()
        val act = snap.activity ?: return emptyList()
        val s0 = susState(snap.pubkey)
        val s = Suspicious.remember(s0, act.events.values, snap.pubkey)
        if (s != s0) susSave(snap.pubkey, s)
        return Suspicious.notices(act.events.values, snap.pubkey, st.myApps[snap.pubkey]?.apps, s, System.currentTimeMillis() / 1000)
    }

    /** Apps con las que está firmada la actividad de la cuenta. */
    fun appsUsed(): List<Suspicious.AppUse> {
        val snap = _state.value.snapshot ?: return emptyList()
        return Suspicious.apps(snap.activity?.events?.values.orEmpty().filter { it.pubkey == snap.pubkey })
    }

    /** «Es mío»: una app pasa a «Mis apps» (si se puede firmar); lo demás no vuelve a salir. */
    suspend fun dismiss(n: Suspicious.Notice): Result<Unit> {
        val pk = _state.value.pubkey ?: return Result.success(Unit)
        val mine = _state.value.myApps[pk]?.apps
        if (n.kind == Suspicious.Kind.APP && mine != null && accounts.current?.canSign == true) return saveMyApps(mine + n.app!!)
        susSave(pk, Suspicious.dismiss(susState(pk), n))
        _state.update { it.copy(susTick = it.susTick + 1) }
        return Result.success(Unit)
    }

    /** Al quitar una cuenta se olvida lo que había en memoria. */
    fun forget(pubkey: String) { cache.remove(pubkey); kirokuKeys.remove(pubkey) }

    // ---------- Búsqueda en todas las cuentas y carpetas (TAN-004) ----------

    /** Un resultado: cuenta, clave ("e:<d>" o "l:<dirección>"), nombre, app y, si fue en el contenido, un trozo. */
    data class Hit(val pubkey: String, val key: String, val label: String, val app: String, val snippet: String?)

    /** Por qué una cuenta no se buscó entera: no cargó, solo lectura (solo nombres) o el firmante no descifró. */
    enum class SearchNote { OFFLINE, READ_ONLY, SIGNER }

    data class SearchState(
        val query: String = "", val content: Boolean = false, val running: Boolean = false,
        val current: String? = null, val done: Int = 0, val total: Int = 0,
        val hits: List<Hit> = emptyList(), val notes: Map<String, SearchNote> = emptyMap(),
    )

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    /** Textos descifrados para buscar (cuenta|clave → texto). Solo en memoria; se vacía al salir de la búsqueda. */
    private val contentCache = HashMap<String, String>()
    private var searchJob: Job? = null

    /**
     * Busca [query] por nombre en todas las cuentas y carpetas y, con [content], también dentro de cada dato
     * (descifrándolo con el firmante de su cuenta). Nada se guarda: ni textos ni índice.
     */
    fun searchAll(query: String, content: Boolean, listLabel: (Event) -> String, appLabel: (String) -> String) {
        searchJob?.cancel()
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) { _search.value = SearchState(); return }
        val list = accounts.state.value.list
        _search.value = SearchState(query, content, running = true, total = list.size)
        searchJob = scope.launch {
            val hits = ArrayList<Hit>()
            val notes = LinkedHashMap<String, SearchNote>()
            for ((i, a) in list.withIndex()) {
                _search.update { it.copy(current = a.pubkey, done = i) }
                val snap = cache[a.pubkey] ?: try { vault.load(a.pubkey).also { cache[a.pubkey] = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                if (snap == null) { notes[a.pubkey] = SearchNote.OFFLINE; continue }
                if (content && !a.canSign) notes[a.pubkey] = SearchNote.READ_ONLY
                var decrypt = content && a.canSign
                val crypto = if (decrypt) signer.crypto(a) else null
                val items = snap.entries.map { e -> Triple("e:${e.d}", e.d, e.app) to e.events } + snap.lists.map { l -> Triple("l:${l.address}", listLabel(l), "") to listOf(l) }
                for ((meta, events) in items) {
                    val (key, label, app) = meta
                    if (needle in label.lowercase() || (app.isNotEmpty() && needle in appLabel(app).lowercase())) { hits += Hit(a.pubkey, key, label, app, null); continue }
                    if (!decrypt || crypto == null) continue
                    val ck = a.pubkey + "|" + key
                    val text = contentCache[ck] ?: try {
                        vault.comparable(events, crypto, kirokuKeys[a.pubkey]).also { contentCache[ck] = it }
                    } catch (e: CancellationException) { throw e } catch (e: VaultException) {
                        if (e.reason == VaultException.Reason.NEEDS_SIGNER) { notes[a.pubkey] = SearchNote.SIGNER; decrypt = false }
                        null
                    } catch (_: Exception) { null }
                    val at = text?.lowercase()?.indexOf(needle) ?: -1
                    if (text != null && at >= 0) {
                        val from = maxOf(0, at - 30); val to = minOf(text.length, at + needle.length + 50)
                        hits += Hit(a.pubkey, key, label, app, (if (from > 0) "…" else "") + text.substring(from, to).replace('\n', ' ') + if (to < text.length) "…" else "")
                    }
                }
                _search.update { it.copy(hits = hits.toList(), notes = notes.toMap()) }
            }
            _search.update { it.copy(running = false, current = null, done = list.size, hits = hits.toList(), notes = notes.toMap()) }
        }
    }

    /** La última carga de una cuenta, si la hay (sin red). */
    fun cached(pubkey: String): Snapshot? = cache[pubkey]

    /** Al salir de la búsqueda: se olvidan los textos descifrados y los resultados. */
    fun clearSearch() { searchJob?.cancel(); contentCache.clear(); _search.value = SearchState() }

    // ---------- Datos en riesgo (TAN-003) ----------

    /** Lo que solo está en un relay, solo en relays de 1–2★ o que algún relay ha perdido. */
    fun risk(listLabel: (Event) -> String): List<Risk.Item> {
        val st = _state.value
        val snap = st.snapshot ?: return emptyList()
        val pk = st.pubkey ?: return emptyList()
        return Risk.of(snap, { rating(it)?.stars }, stats.lost(pk), listLabel)
    }

    // ---------- Comparar versiones entre relays (TAN-005) ----------

    /** La versión antigua que tiene un relay y la actual, como texto (descifrado solo en memoria). */
    data class Comparison(val older: String, val current: String, val olderAt: Long)

    suspend fun compareAt(relay: String, events: List<Event>): Result<Comparison> = attempt {
        val a = account()
        if (!a.canSign) throw VaultException(VaultException.Reason.READ_ONLY)
        val crypto = signer.crypto(a)
        val old = vault.versionAt(relay, a.pubkey, events)
        if (old.isEmpty()) throw VaultException(VaultException.Reason.OFFLINE)
        val k = kirokuKeys[a.pubkey]
        Comparison(vault.comparable(old, crypto, k), vault.comparable(events, crypto, k), old.last().createdAt)
    }

    // ---------- Copias de Kiroku protegidas con contraseña (TAN-001) ----------

    /** Clave maestra de Kiroku por cuenta, tras escribir la contraseña. Solo en memoria. */
    private val kirokuKeys = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    fun kirokuUnlocked(): Boolean = _state.value.pubkey?.let { kirokuKeys.containsKey(it) } == true

    /**
     * Abre una parte de Kiroku v3: con [password] la primera vez (se lee la parte «Claves del cifrado» de la
     * misma cuenta); después, con la clave que queda en memoria. Nada se guarda ni se publica.
     */
    suspend fun unlockKiroku(entry: Entry, password: String?): Result<String> = attempt {
        val a = account()
        val o = open(entry).getOrThrow()
        val master = kirokuKeys[a.pubkey] ?: run {
            if (password.isNullOrEmpty()) throw VaultException(VaultException.Reason.WRONG_PASSWORD)
            val snap = _state.value.snapshot ?: throw VaultException(VaultException.Reason.OFFLINE)
            val keys = snap.entries.firstOrNull { it.d == KirokuSeal.KEYS_D } ?: throw VaultException(VaultException.Reason.NO_KEYS)
            val cfg = KirokuSeal.keysFile(open(keys).getOrThrow().text) ?: throw VaultException(VaultException.Reason.NO_KEYS)
            try { KirokuSeal.unlock(cfg, password) } catch (_: KirokuSeal.WrongPassword) { throw VaultException(VaultException.Reason.WRONG_PASSWORD) }
        }
        val text = try { KirokuSeal.opened(o.text, master) } catch (e: Exception) { throw VaultException(VaultException.Reason.WRONG_PASSWORD, e) }
        kirokuKeys[a.pubkey] = master
        _state.update { it.copy(unsealed = it.unsealed + (entry.d to text)) }
        text
    }

    /** Olvida la clave de Kiroku de la cuenta y lo abierto con ella. */
    fun lockKiroku() {
        _state.value.pubkey?.let { kirokuKeys.remove(it) }
        _state.update { it.copy(unsealed = emptyMap()) }
    }
}
