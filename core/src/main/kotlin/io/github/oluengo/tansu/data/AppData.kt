package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.Kinds
import io.github.oluengo.tansu.nostr.latestByAddress
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Cómo está guardado el contenido de un evento. Tansu solo escribe [NIP44]. */
enum class Encoding { NIP44, NIP04, PLAIN, EMPTY }

fun detectEncoding(content: String): Encoding {
    val t = content.trim()
    if (t.isEmpty()) return Encoding.EMPTY
    if ("?iv=" in t) return Encoding.NIP04
    if (t.startsWith("{") || t.startsWith("[")) return Encoding.PLAIN
    val b = runCatching { Base64.getDecoder().decode(t) }.getOrNull()
    return if (b != null && b.size >= 99 && b[0] == 2.toByte()) Encoding.NIP44 else Encoding.PLAIN
}

/**
 * Una «carpeta-archivo» del explorador: un dato de app (NIP-78, kind 30078).
 * Si existen eventos `d/0`, `d/1`… además de `d`, es una copia por partes (formato de Usus:
 * índice en `d` y el contenido comprimido con gzip, en base64, repartido en las partes).
 * Formato nuevo (USU-016, TAN-012): el índice lleva `["set","<id>"]` (8 cifras hexadecimales) y sus partes van en
 * `d/<id>/0`, `d/<id>/1`…; así una copia a medias nunca mezcla partes nuevas y viejas.
 */
data class Entry(
    /** Prefijo de la etiqueta d antes de la primera «/» (wavestr, usus…); "" si no tiene. */
    val app: String,
    val d: String,
    val main: Event,
    val parts: List<Event> = emptyList(),
    /** Formato nuevo: el id de las partes que valen (etiqueta «set» del índice); null en el antiguo. */
    val set: String? = null,
    /** Partes que no son de esta copia (de copias anteriores o cortadas a medias): restos que se pueden borrar. */
    val leftovers: List<Event> = emptyList(),
) {
    val chunked: Boolean get() = parts.isNotEmpty()
    /** Nombre dentro de su carpeta: la etiqueta d sin el prefijo de la app. */
    val name: String get() = if (app.isEmpty()) d else d.removePrefix("$app/").ifEmpty { d }
    val encoding: Encoding get() = detectEncoding(main.content)
    val updatedAt: Long get() = (parts + main).maxOf { it.createdAt }
    val bytes: Int get() = (parts + main).sumOf { it.content.length }
    val events: List<Event> get() = parts + main
}

object AppData {
    /** Nombres visibles de las apps conocidas (el resto se muestra con su prefijo). */
    val KNOWN = mapOf(
        "wavestr" to "Wavestr",
        "usus" to "Usus",
        "kiroku" to "Kiroku",
        "bitacora" to "Bitácora",
    )

    private val PART = Regex("^(.+)/(\\d+)$")
    private val SET_PART = Regex("^(.+)/([0-9a-f]{8})/(\\d+)$")
    val SET_ID = Regex("^[0-9a-f]{8}$")

    fun appOf(d: String): String = if ('/' in d) d.substringBefore('/') else ""

    /**
     * Agrupa los eventos 30078 de un autor en entradas (las partes se unen a su índice).
     * Con «set» en el índice, solo valen las partes `d/<set>/N`; sin «set», `d/N` (formato antiguo).
     * Las demás partes de esa entrada quedan como restos ([Entry.leftovers]).
     */
    fun group(events: List<Event>): List<Entry> {
        val latest = events.filter { it.kind == Kinds.APP_DATA && it.tag("d") != null }.latestByAddress()
        val byD = latest.associateBy { it.tag("d")!! }
        val legacy = mutableMapOf<String, MutableList<Pair<Int, Event>>>()
        val sets = mutableMapOf<String, MutableMap<String, MutableList<Pair<Int, Event>>>>()
        val mains = mutableListOf<Event>()
        for ((d, e) in byD) {
            val sm = SET_PART.matchEntire(d)
            val m = PART.matchEntire(d)
            when {
                sm != null && byD.containsKey(sm.groupValues[1]) ->
                    sets.getOrPut(sm.groupValues[1]) { mutableMapOf() }.getOrPut(sm.groupValues[2]) { mutableListOf() } += sm.groupValues[3].toInt() to e
                m != null && byD.containsKey(m.groupValues[1]) ->
                    legacy.getOrPut(m.groupValues[1]) { mutableListOf() } += m.groupValues[2].toInt() to e
                else -> mains += e
            }
        }
        fun sorted(l: List<Pair<Int, Event>>?) = l.orEmpty().sortedBy { it.first }.map { it.second }
        return mains.map { e ->
            val d = e.tag("d")!!
            val set = e.tag("set")?.takeIf { SET_ID.matches(it) }
            val mine = sets[d].orEmpty()
            if (set != null) Entry(appOf(d), d, e, sorted(mine[set]), set, sorted(legacy[d]) + mine.filterKeys { it != set }.values.flatMap { sorted(it) })
            else Entry(appOf(d), d, e, sorted(legacy[d]), null, mine.values.flatMap { sorted(it) })
        }.sortedWith(compareBy<Entry> { it.app.isEmpty() }.thenBy { it.app }.thenByDescending { it.updatedAt })
    }

    /** Un id nuevo para las partes (8 cifras hexadecimales), distinto de [avoid]. */
    fun newSetId(avoid: String? = null): String {
        val r = java.security.SecureRandom()
        while (true) { val id = (0 until 4).joinToString("") { "%02x".format(r.nextInt(256)) }; if (id != avoid) return id }
    }

    // ---------- Formato por partes (Usus) ----------

    /** Caracteres por parte: NIP-44 cifra hasta 64 KB; Usus usa 40 000. */
    const val PART_SIZE = 40_000

    fun gzipB64(text: String): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun gunzipB64(b64: String): String =
        GZIPInputStream(ByteArrayInputStream(Base64.getDecoder().decode(b64.trim()))).use { String(it.readBytes(), Charsets.UTF_8) }

    fun chunks(text: String, size: Int = PART_SIZE): List<String> =
        if (text.isEmpty()) listOf("") else (text.indices step size).map { text.substring(it, minOf(text.length, it + size)) }

    /** Etiquetas de una petición de borrado (NIP-09) para todos los eventos de una entrada. */
    fun deletionTags(events: List<Event>): List<List<String>> =
        Activity.deletionTags(events)
}
