package io.github.oluengo.tansu.data

import io.github.oluengo.tansu.nostr.NostrJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Qué cambia entre dos versiones de un dato (TAN-005): por campos (vista Visual) y por líneas (vista Código).
 * Solo compara textos ya descifrados en memoria.
 */
object Diff {
    enum class Kind { ADDED, REMOVED, CHANGED }

    /** Un campo que cambia: ruta tipo `ajustes.tema` o `items[3]`, valor antes y después (null = no estaba). */
    data class Field(val path: String, val kind: Kind, val before: String?, val after: String?)

    /** Una línea de la vista Código: ' ' igual, '-' solo en la antigua, '+' solo en la actual. '…' = líneas iguales omitidas. */
    data class Line(val op: Char, val text: String)

    /** Cambios por campo entre dos JSON; null si alguno no es JSON. */
    fun fields(before: String, after: String): List<Field>? {
        fun tree(t: String) = runCatching { NostrJson.parseToJsonElement(t) }.getOrNull()?.takeIf { it is JsonObject || it is JsonArray }
        val a = tree(before) ?: return null
        val b = tree(after) ?: return null
        val fa = LinkedHashMap<String, String>().also { flatten(a, "", it) }
        val fb = LinkedHashMap<String, String>().also { flatten(b, "", it) }
        val out = ArrayList<Field>()
        for ((k, v) in fa) {
            val w = fb[k]
            if (w == null) out += Field(k, Kind.REMOVED, v, null) else if (w != v) out += Field(k, Kind.CHANGED, v, w)
        }
        for ((k, w) in fb) if (k !in fa) out += Field(k, Kind.ADDED, null, w)
        return out
    }

    private fun flatten(e: JsonElement, path: String, out: MutableMap<String, String>) {
        when (e) {
            is JsonObject -> if (e.isEmpty()) out[path.ifEmpty { "·" }] = "{}" else e.forEach { (k, v) -> flatten(v, if (path.isEmpty()) k else "$path.$k", out) }
            is JsonArray -> if (e.isEmpty()) out[path.ifEmpty { "·" }] = "[]" else e.forEachIndexed { i, v -> flatten(v, "$path[$i]", out) }
            is JsonPrimitive -> out[path.ifEmpty { "·" }] = if (e.isString) e.content else e.toString()
            JsonNull -> out[path.ifEmpty { "·" }] = "null"
        }
    }

    /**
     * Diferencias por líneas (LCS), con [context] líneas iguales alrededor de cada cambio.
     * Con textos muy largos (más de [max] líneas) compara sin LCS: lo que sobra al principio y al final.
     */
    fun lines(before: String, after: String, context: Int = 2, max: Int = 4000): List<Line> {
        val a = before.lines(); val b = after.lines()
        var pre = 0
        while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
        val ma = a.subList(pre, a.size - suf); val mb = b.subList(pre, b.size - suf)
        val mid = ArrayList<Line>()
        if (ma.size.toLong() * mb.size <= max.toLong() * max) {
            val n = ma.size; val m = mb.size
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) dp[i][j] = if (ma[i] == mb[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            var i = 0; var j = 0
            while (i < n && j < m) when {
                ma[i] == mb[j] -> { mid += Line(' ', ma[i]); i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> { mid += Line('-', ma[i]); i++ }
                else -> { mid += Line('+', mb[j]); j++ }
            }
            while (i < n) mid += Line('-', ma[i++])
            while (j < m) mid += Line('+', mb[j++])
        } else {
            ma.forEach { mid += Line('-', it) }; mb.forEach { mid += Line('+', it) }
        }
        val all = a.subList(0, pre).map { Line(' ', it) } + mid + a.subList(a.size - suf, a.size).map { Line(' ', it) }
        // Solo el contexto alrededor de los cambios
        val keep = BooleanArray(all.size)
        all.forEachIndexed { k, l -> if (l.op != ' ') for (x in maxOf(0, k - context)..minOf(all.size - 1, k + context)) keep[x] = true }
        val out = ArrayList<Line>()
        var skipped = 0
        all.forEachIndexed { k, l ->
            if (keep[k]) { if (skipped > 0) { out += Line('…', skipped.toString()); skipped = 0 }; out += l } else skipped++
        }
        if (skipped > 0 && out.isNotEmpty()) out += Line('…', skipped.toString())
        return out
    }
}
