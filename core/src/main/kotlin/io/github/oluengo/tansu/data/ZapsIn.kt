package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning

/**
 * Zaps recibidos (pedido por Oscar el 26-12-2026; sin ID): los recibos (kind 9735) con tu npub en la etiqueta «p».
 * Los firma el servidor Lightning de quien cobra; dentro va la petición (9734) de quien paga, con su mensaje.
 * Solo se ven: no son eventos tuyos (no van a la actividad, ni a exportar, ni a «En riesgo»). Lo mismo que la web.
 */
object ZapsIn {
    /** [from]: quien paga (null si la petición no trae una firma válida: zap anónimo o roto). [note]: a qué evento va. */
    /** [checked] (TAN-017): el recibo lo firma el servidor Lightning de la dirección (lud16) actual de la cuenta. */
    data class Zap(val id: String, val at: Long, val sats: Long, val from: String?, val message: String, val note: String?, val checked: Boolean = false)

    /** Dirección LNURL-pay de una dirección Lightning (ana@getalby.com → https://getalby.com/.well-known/lnurlp/ana). */
    fun lnurlUrl(lud16: String?): String? {
        val m = Regex("""^([a-z0-9._+-]+)@([a-z0-9.-]+\.[a-z]{2,})$""", RegexOption.IGNORE_CASE).matchEntire(lud16?.trim().orEmpty()) ?: return null
        return "https://${m.groupValues[2].lowercase()}/.well-known/lnurlp/${m.groupValues[1]}"
    }

    /** Clave con la que firma los recibos el servidor (NIP-57: «nostrPubkey» si «allowsNostr»). */
    fun serverKey(json: String): String? = runCatching {
        val o = io.github.oluengo.tansu.nostr.NostrJson.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        val allows = (o["allowsNostr"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
        (o["nostrPubkey"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.lowercase()?.takeIf { allows && Regex("^[0-9a-f]{64}$").matches(it) }
    }.getOrNull()

    /** Sats de una factura BOLT11 (lnbc2500u1… → 250.000); null si no lleva importe. */
    fun bolt11Sats(inv: String?): Long? {
        val m = Regex("^ln(?:bcrt|bc|tbs|tb)(\\d+)([munp]?)1", RegexOption.IGNORE_CASE).find(inv?.trim().orEmpty()) ?: return null
        val n = m.groupValues[1].toBigDecimal()
        val btc = when (m.groupValues[2].lowercase()) { "m" -> n.movePointLeft(3); "u" -> n.movePointLeft(6); "n" -> n.movePointLeft(9); "p" -> n.movePointLeft(12); else -> n }
        return btc.movePointRight(8).toLong()
    }

    fun parse(receipts: Collection<Event>, pubkey: String, server: String? = null, verify: (Event) -> Boolean = EventSigning::verify): List<Zap> =
        receipts.distinctBy { it.id }.mapNotNull { rc ->
            if (rc.kind != 9735 || rc.tagValues("p").none { it == pubkey } || !verify(rc)) return@mapNotNull null
            val req = rc.tag("description")?.let { Event.fromJson(it) }?.takeIf { it.kind == 9734 }
            if (req != null && req.tagValues("p").isNotEmpty() && pubkey !in req.tagValues("p")) return@mapNotNull null
            val sats = bolt11Sats(rc.tag("bolt11")) ?: req?.tag("amount")?.toLongOrNull()?.div(1000) ?: 0
            Zap(rc.id, rc.createdAt, sats, req?.takeIf { verify(it) }?.pubkey, req?.content?.trim()?.take(500).orEmpty(), rc.tag("e") ?: req?.tag("e"), checked = server != null && rc.pubkey == server)
        }.sortedByDescending { it.at }

    /** Zaps enviados (las peticiones 9734 de la cuenta): sats pedidos desde [since] y de siempre. */
    fun sentTotals(requests: Collection<Event>, since: Long): Pair<Long, Long> {
        fun sats(e: Event) = (e.tag("amount")?.toLongOrNull() ?: 0L) / 1000
        val l = requests.filter { it.kind == 9734 }.distinctBy { it.id }
        return l.filter { it.createdAt >= since }.sumOf(::sats) to l.sumOf(::sats)
    }

    /** Sats desde [since] (segundos) y de siempre. */
    fun totals(zaps: List<Zap>, since: Long): Pair<Long, Long> = zaps.filter { it.at >= since }.sumOf { it.sats } to zaps.sumOf { it.sats }
}
