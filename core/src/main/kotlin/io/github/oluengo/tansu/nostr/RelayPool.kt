package io.github.oluengo.tansu.nostr

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.Collections
import java.util.UUID

/**
 * Cliente de relays mínimo (NIP-01): abre un WebSocket por consulta, recoge eventos hasta EOSE
 * o hasta el tiempo límite, y cierra. También publica (EVENT → OK).
 */
class RelayPool(private val http: OkHttpClient) {

    suspend fun query(
        relays: Collection<String>,
        filters: List<Filter>,
        timeoutMs: Long = 6_000,
    ): List<Event> = coroutineScope {
        relays.distinct().map { url -> async(Dispatchers.IO) { queryOne(url, filters, timeoutMs) } }
            .awaitAll()
            .flatten()
            .distinctBy { it.id }
    }

    /** Lo que respondió un relay: [reached] = se pudo conectar; [ms] = lo que tardó en conectar. */
    data class RelayResult(val url: String, val reached: Boolean, val events: List<Event>, val ms: Long? = null)

    /** Último motivo de rechazo de cada relay al publicar (se borra cuando vuelve a aceptar). */
    val rejections: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()

    /** Como [query], pero relay a relay: para saber en cuáles está cada evento. */
    suspend fun queryEach(
        relays: Collection<String>,
        filters: List<Filter>,
        timeoutMs: Long = 6_000,
    ): List<RelayResult> = coroutineScope {
        relays.distinct().map { url -> async(Dispatchers.IO) { queryOneResult(url, filters, timeoutMs) } }.awaitAll()
    }

    private suspend fun queryOne(url: String, filters: List<Filter>, timeoutMs: Long): List<Event> =
        queryOneResult(url, filters, timeoutMs).events

    private suspend fun queryOneResult(url: String, filters: List<Filter>, timeoutMs: Long): RelayResult =
        if (!allowed(url)) RelayResult(url, false, emptyList()) else withContext(Dispatchers.IO) {
            val opened = java.util.concurrent.atomic.AtomicBoolean(false)
            val t0 = System.nanoTime()
            val openMs = java.util.concurrent.atomic.AtomicLong(-1)
            val events = Collections.synchronizedList(mutableListOf<Event>())
            val done = CompletableDeferred<Unit>()
            val subId = "rs" + UUID.randomUUID().toString().take(8)
            val req = buildJsonArray {
                add("REQ"); add(subId)
                filters.forEach { add(it.toJson()) }
            }.toString()

            val ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened.set(true)
                    openMs.set((System.nanoTime() - t0) / 1_000_000)
                    webSocket.send(req)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val arr = runCatching { NostrJson.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
                    val type = (arr.getOrNull(0) as? JsonPrimitive)?.contentOrNull
                    val sid = (arr.getOrNull(1) as? JsonPrimitive)?.contentOrNull
                    if (sid != subId) return
                    when (type) {
                        "EVENT" -> arr.getOrNull(2)?.let(Event::fromJson)?.let(events::add)
                        "EOSE", "CLOSED" -> done.complete(Unit)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    done.complete(Unit)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    done.complete(Unit)
                }
            })

            try {
                withTimeoutOrNull(timeoutMs) { done.await() }
            } finally {
                runCatching { ws.send(buildJsonArray { add("CLOSE"); add(subId) }.toString()) }
                runCatching { ws.close(1000, null) }
            }
            RelayResult(url, opened.get(), events.toList(), openMs.get().takeIf { it >= 0 })
        }

    /**
     * Petición y respuesta (NWC): se suscribe a [response] y publica [request] en cada relay;
     * devuelve el primer evento que llegue (y que acepte [accept]) o null si se agota el tiempo.
     */
    suspend fun roundTrip(
        relays: Collection<String>, request: Event, response: Filter, timeoutMs: Long = 45_000,
        accept: (Event) -> Boolean = { true },
    ): Event? =
        withContext(Dispatchers.IO) {
            val result = CompletableDeferred<Event?>()
            val subId = "rt" + UUID.randomUUID().toString().take(8)
            val req = buildJsonArray { add("REQ"); add(subId); add(response.toJson()) }.toString()
            val pub = buildJsonArray { add("EVENT"); add(request.toJson()) }.toString()
            val sockets = relays.distinct().map { url ->
                http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(req)
                        webSocket.send(pub)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val arr = runCatching { NostrJson.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
                        if ((arr.getOrNull(0) as? JsonPrimitive)?.contentOrNull == "EVENT" &&
                            (arr.getOrNull(1) as? JsonPrimitive)?.contentOrNull == subId
                        ) arr.getOrNull(2)?.let(Event::fromJson)?.takeIf { runCatching { accept(it) }.getOrDefault(false) }?.let { result.complete(it) }
                    }
                })
            }
            try {
                withTimeoutOrNull(timeoutMs) { result.await() }
            } finally {
                sockets.forEach { ws -> runCatching { ws.send(buildJsonArray { add("CLOSE"); add(subId) }.toString()); ws.close(1000, null) } }
            }
        }

    /** Publica en cada relay y devuelve cuántos lo aceptaron (mensaje OK con true). */
    suspend fun publish(relays: Collection<String>, event: Event, timeoutMs: Long = 8_000): Int =
        publishDetailed(relays, event, timeoutMs).count { it.ok }

    /** Resultado de publicar en un relay: [reason] = motivo del rechazo (mensaje OK del relay) o del fallo. */
    data class PublishResult(val url: String, val ok: Boolean, val reason: String?)

    suspend fun publishDetailed(relays: Collection<String>, event: Event, timeoutMs: Long = 8_000): List<PublishResult> = coroutineScope {
        relays.distinct().map { url -> async(Dispatchers.IO) { publishOne(url, event, timeoutMs) } }.awaitAll().onEach {
            if (it.ok) rejections.remove(it.url) else rejections[it.url] = it.reason ?: "sin respuesta"
        }
    }

    private suspend fun publishOne(url: String, event: Event, timeoutMs: Long): PublishResult = if (!allowed(url)) PublishResult(url, false, "ws://") else withContext(Dispatchers.IO) {
        val ok = CompletableDeferred<Pair<Boolean, String?>>()
        val notice = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val msg = buildJsonArray { add("EVENT"); add(event.toJson()) }.toString()
        val ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(msg) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val arr = runCatching { NostrJson.parseToJsonElement(text) as JsonArray }.getOrNull() ?: return
                val type = (arr.getOrNull(0) as? JsonPrimitive)?.contentOrNull
                if (type == "OK" && (arr.getOrNull(1) as? JsonPrimitive)?.contentOrNull == event.id) {
                    val accepted = (arr.getOrNull(2) as? JsonPrimitive)?.contentOrNull == "true"
                    ok.complete(accepted to (arr.getOrNull(3) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() })
                } else if (type == "CLOSED" || type == "NOTICE") {
                    // Algunos relays avisan así (p. ej. auth-required) antes del OK. TAN-017: se guarda el motivo, pero
                    // se sigue esperando el OK (un NOTICE cualquiera no es un rechazo)
                    (arr.lastOrNull() as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { notice.set(it) }
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ok.complete(false to (response?.let { "HTTP ${it.code}" } ?: "sin conexión"))
            }
        })
        try {
            val (accepted, reason) = withTimeoutOrNull(timeoutMs) { ok.await() } ?: (false to (notice.get() ?: "sin respuesta"))
            PublishResult(url, accepted, reason)
        } finally { runCatching { ws.close(1000, null) } }
    }

    companion object {
        /** Relays por defecto: generales + índice de perfiles/listas. */
        val BUILTIN = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net",
        )

        /** Relays de Tansu: los de serie o los que haya puesto el usuario en Ajustes. */
        @Volatile
        var DEFAULT: List<String> = BUILTIN

        /** Normaliza lo que escribe el usuario: añade wss:// si falta; null si no es un relay válido. */
        fun normalize(input: String): String? {
            val t = input.trim().trimEnd('/').lowercase()
            if (t.isEmpty() || t.any { it.isWhitespace() }) return null
            val u = if ("://" in t) t else "wss://$t"
            val ok = (u.startsWith("wss://") || u.startsWith("ws://")) && u.substringAfter("://").let { h -> h.contains('.') || h.startsWith("localhost") }
            return u.takeIf { ok && allowed(it) }
        }

        /** Host de una dirección ws(s)://, http(s)://: sin usuario, puerto ni ruta; IPv6 sin corchetes. */
        fun hostOf(url: String): String {
            val rest = url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
            return if (rest.startsWith("[")) rest.substringAfter('[').substringBefore(']').lowercase() else rest.substringBefore(':').lowercase()
        }

        /**
         * TAN-009: direcciones privadas, a las que se permite ws:// (sin cifrar): Tailscale (100.64.0.0/10 y *.ts.net),
         * la red de casa (10.x, 172.16–31.x, 192.168.x) y el propio móvil (localhost, 127.x, ::1).
         */
        fun isLocalHost(host: String): Boolean {
            val h = host.lowercase().trimEnd('.')
            if (h == "localhost" || h == "::1" || h.endsWith(".ts.net")) return true
            val p = h.split('.').map { it.toIntOrNull() ?: return false }
            if (p.size != 4 || p.any { it !in 0..255 }) return false
            return p[0] == 10 || p[0] == 127 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168) || (p[0] == 100 && p[1] in 64..127)
        }

        fun isLocal(url: String): Boolean = isLocalHost(hostOf(url))

        /** wss:// siempre; ws:// solo a direcciones privadas ([isLocal]). */
        fun allowed(url: String): Boolean = url.startsWith("wss://") || (url.startsWith("ws://") && isLocal(url))
        val INDEXERS = listOf(
            "wss://purplepag.es",
        )

        /**
         * Zaps: los recibos los guarda el servidor Lightning en los relés que pide quien paga (a menudo los de quien
         * cobra), así que se buscan también en estos y en los que salen en los recibos encontrados ([zapHintRelays]).
         */
        val ZAP_EXTRA = listOf("wss://nostr.mom", "wss://relay.snort.social", "wss://offchain.pub")

        /** Relés que piden las peticiones de zap de [receipts] (etiqueta «relays»): los 10 que más salen, sin [seen]. */
        fun zapHintRelays(receipts: Collection<Event>, seen: Set<String>): List<String> {
            val n = HashMap<String, Int>()
            for (rc in receipts) {
                val req = rc.tag("description")?.let { Event.fromJson(it) }?.takeIf { it.kind == 9734 } ?: continue
                for (u in req.tags.firstOrNull { it.firstOrNull() == "relays" }.orEmpty().drop(1)) {
                    val r = u.trim().trimEnd('/')
                    if (Regex("^wss://[^\\s/]+.*", RegexOption.IGNORE_CASE).matches(r) && r !in seen) n[r] = (n[r] ?: 0) + 1
                }
            }
            return n.entries.sortedByDescending { it.value }.take(10).map { it.key }
        }
    }
}
