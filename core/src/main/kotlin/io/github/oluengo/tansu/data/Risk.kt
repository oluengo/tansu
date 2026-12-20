package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event

/**
 * Datos en riesgo (TAN-003): los que solo están en un relay, solo en relays de 1–2★, o que algún relay ha
 * perdido (y sigue sin tener). Solo cuentan los relays que respondieron en la última carga.
 */
object Risk {
    enum class Why { ONLY_ONE, LOW_RATED, LOST, CACHE_ONLY }

    /** [key] como en la selección: "e:<d>", "l:<dirección>" o "v:<id>" (actividad). [holders]: relays que lo tienen. [lostBy]: relays que lo perdieron. */
    data class Item(val key: String, val label: String, val events: List<Event>, val why: Set<Why>, val holders: List<String>, val lostBy: List<String>)

    fun of(snap: Snapshot, stars: (String) -> Int?, lost: Map<String, Set<String>>, listLabel: (Event) -> String = { it.address }): List<Item> {
        val items = snap.entries.map { Triple("e:${it.d}", it.d, it.events) } + snap.lists.map { Triple("l:${it.address}", listLabel(it), listOf(it)) }
        return items.mapNotNull { (key, label, ev) ->
            val copies = snap.copies(ev).filter { it.relay in snap.reached }
            val holders = copies.filter { it.state != RelayCopy.State.MISSING && it.state != RelayCopy.State.UNKNOWN }.map { it.relay }
            if (holders.isEmpty()) return@mapNotNull null
            val addresses = ev.map { it.address }.toSet()
            val lostBy = copies.filter { c -> c.state == RelayCopy.State.MISSING && lost[c.relay].orEmpty().any { it in addresses } }.map { it.relay }
            val why = buildSet {
                if (holders.size == 1) add(Why.ONLY_ONE)
                if (holders.all { (stars(it) ?: 3) <= 2 }) add(Why.LOW_RATED)
                if (lostBy.isNotEmpty()) add(Why.LOST)
            }
            if (why.isEmpty()) null else Item(key, label, ev, why, holders, lostBy)
        } + activity(snap, stars)
    }

    /** Actividad (TAN-006): lo que solo está en un relay, solo en relays de 1–2★, o ya en ninguno (solo en la copia local). */
    private fun activity(snap: Snapshot, stars: (String) -> Int?): List<Item> {
        val act = snap.activity ?: return emptyList()
        return act.events.values.mapNotNull { e ->
            val key = "v:${e.id}"
            if (e.id in act.cacheOnly) return@mapNotNull Item(key, e.id, listOf(e), setOf(Why.CACHE_ONLY), emptyList(), emptyList())
            val holders = snap.holders(e)
            if (holders.isEmpty()) return@mapNotNull null
            val why = buildSet { if (holders.size == 1) add(Why.ONLY_ONE); if (holders.all { (stars(it) ?: 3) <= 2 }) add(Why.LOW_RATED) }
            if (why.isEmpty()) null else Item(key, e.id, listOf(e), why, holders, emptyList())
        }
    }
}
