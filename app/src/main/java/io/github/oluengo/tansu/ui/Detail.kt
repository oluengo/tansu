package io.github.oluengo.tansu.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Activity
import io.github.oluengo.tansu.data.Detail
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.data.Snapshot
import io.github.oluengo.tansu.data.Suspicious
import io.github.oluengo.tansu.nostr.Bech32
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.EventSigning
import io.github.oluengo.tansu.nostr.Nip19
import io.github.oluengo.tansu.ui.common.Group
import io.github.oluengo.tansu.ui.common.accountName
import io.github.oluengo.tansu.ui.common.ago
import io.github.oluengo.tansu.ui.theme.Ts

// ---------- Más detalle en Actividad (TAN-010) ----------

/** Tipos que se enseñan con quién y a quién, texto y nota a la que van. */
internal val RICH = setOf(1, 6, 7, 16, 9734, 4, 1059, 20, 21, 22, 1063, 30023, 30024)

/** Nombre de una persona: la cuenta (si es tuya), «@nombre» de su perfil o la npub corta. */
@Composable
internal fun personName(c: AppContainer, pk: String?): String {
    pk ?: return "?"
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val st by c.explorer.state.collectAsStateWithLifecycle()
    acc.list.firstOrNull { it.pubkey == pk }?.let { return accountName(it, profiles[pk]) }
    return (st.people[pk]?.name ?: st.repliers[pk]?.name)?.let { "@$it" } ?: Nip19.shortNpub(pk)
}

/** Nombre y npub juntos («@ana (npub1abc…wxyz)»); sin nombre, solo la npub. */
@Composable
internal fun personLabel(c: AppContainer, pk: String?): String {
    pk ?: return "?"
    val n = personName(c, pk); val np = Nip19.shortNpub(pk)
    return if (n == np) np else "$n ($np)"
}

@Composable
internal fun personNip05(c: AppContainer, pk: String?): String? {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    return st.people[pk]?.takeIf { it.nip05ok }?.nip05?.removePrefix("_@")
}

/** El texto con las menciones nostr:npub… cambiadas por nombres. */
@Composable
internal fun plainText(c: AppContainer, t: String): String {
    val re = Regex("nostr:((?:npub|nprofile)1[02-9ac-hj-np-z]+)")
    val pks = re.findAll(t).mapNotNull { m -> mentionPk(m.groupValues[1]) }.toList()
    var out = t
    pks.forEach { pk -> val n = personName(c, pk); out = out.replace(Regex("nostr:(?:npub|nprofile)1[02-9ac-hj-np-z]+")) { m -> if (mentionPk(m.value.removePrefix("nostr:")) == pk) n else m.value } }
    return out
}

/** Clave de una mención npub o nprofile (TLV 0). */
internal fun mentionPk(code: String): String? {
    val (hrp, b) = Bech32.decode(code) ?: return null
    if (hrp == "npub" && b.size == 32) return b.joinToString("") { "%02x".format(it) }
    if (hrp != "nprofile") return null
    var i = 0
    while (i + 2 <= b.size) {
        val t = b[i].toInt() and 0xff; val l = b[i + 1].toInt() and 0xff
        if (i + 2 + l > b.size) return null
        if (t == 0 && l == 32) return b.copyOfRange(i + 2, i + 34).joinToString("") { "%02x".format(it) }
        i += 2 + l
    }
    return null
}

private fun pTo(e: Event) = e.tag("p")

/** «Tú, en respuesta a @ana · hace 2 d · Primal». */
@Composable
internal fun whoLine(c: AppContainer, e: Event, withTail: Boolean = true): AnnotatedString {
    val ctx = LocalContext.current
    val ref = c.explorer.refEvent(e)
    val who = ref?.pubkey ?: pTo(e)
    val name = personLabel(c, who); val nip = personNip05(c, who)
    val you = stringResource(R.string.det_you)
    val app = Suspicious.clientOf(e)
    val tail = " · " + ago(ctx, e.createdAt) + (app?.let { " · $it" } ?: "")
    val person = name + (nip?.let { " · $it ✓" } ?: "")
    val head = when {
        e.kind == 1 && Activity.isReply(e) -> stringResource(R.string.det_reply_to, you, person)
        e.kind == 7 -> stringResource(R.string.det_reacted, person)
        e.kind == 6 || e.kind == 16 -> stringResource(R.string.det_repost, person)
        e.kind == 9734 -> stringResource(R.string.det_zap, (e.tag("amount")?.toLongOrNull()?.let { "%,d".format(it / 1000) } ?: "?") + " sats", personLabel(c, pTo(e)))
        e.kind == 4 -> stringResource(R.string.det_dm_to, personLabel(c, pTo(e)))
        e.kind == 1059 -> stringResource(R.string.det_dm17)
        else -> you
    }
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(head) }
        if (withTail) append(tail)
    }
}

/** Cuándo y con qué app (pie de cada evento). */
@Composable
internal fun whenApp(e: Event): String = ago(LocalContext.current, e.createdAt) + (Suspicious.clientOf(e)?.let { " · $it" } ?: "")

@Composable
internal fun bodyOf(c: AppContainer, e: Event): String = when (e.kind) {
    1, 1063, 20, 21, 22 -> plainText(c, e.content).trim()
    30023, 30024 -> listOfNotNull(e.tag("title"), e.tag("summary")).joinToString(" — ")
    9734 -> if (e.content.isNotEmpty()) stringResource(R.string.det_zap_comment, e.content) else ""
    7 -> if (e.content.isEmpty() || e.content == "+") "♥\uFE0E" else e.content.take(40)
    else -> ""
}

/** Trozo de la nota a la que va (con barra a la izquierda). */
/** Hueco de la nota original mientras se busca (o si no está). */
@Composable
internal fun QuotePending(missing: Boolean) {
    Row(Modifier.padding(vertical = 4.dp).height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Ts.colors.line))
        Text(stringResource(if (missing) R.string.det_ref_none else R.string.det_ref_loading), color = Ts.colors.muted,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 9.dp))
    }
}

@Composable
internal fun Quote(c: AppContainer, ref: Event, lines: Int = 2) {
    Row(Modifier.padding(vertical = 4.dp).height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Ts.colors.line))
        Column(Modifier.padding(start = 9.dp)) {
            Text(personLabel(c, ref.pubkey), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(plainText(c, Detail.embedded(ref)?.content ?: ref.content).take(400), color = Ts.colors.muted,
                style = MaterialTheme.typography.bodySmall, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Enlace público del evento (o null). */
internal fun linkOf(snap: Snapshot, e: Event): String? =
    Detail.link(e, snap.holders(e), snap.activity?.receipts?.get(e.id))

@Composable
internal fun LinkBlock(link: String) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    io.github.oluengo.tansu.ui.common.IconText("🔗 " + link.removePrefix("https://").take(46) + "…", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Ts.colors.accentSoft).padding(10.dp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { clip.setText(AnnotatedString(link)); Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.det_copy_link), maxLines = 1) }
        OutlinedButton(onClick = { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.det_share), maxLines = 1) }
        OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.det_open), maxLines = 1) }
    }
}

/** Cabecera de la ficha: autor (nombre, NIP-05 comprobado, npub), a qué va, texto entero, enlace. */
@Composable
internal fun EvHeader(c: AppContainer, snap: Snapshot, e: Event) {
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    Group {
        if (e.kind != 1059) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            acc.list.firstOrNull { it.pubkey == e.pubkey }?.let { io.github.oluengo.tansu.ui.common.Avatar(it, profiles[it.pubkey], 40.dp) }
            Column(Modifier.weight(1f)) {
                Text(personName(c, e.pubkey), fontWeight = FontWeight.SemiBold)
                Text((personNip05(c, e.pubkey)?.let { "$it ✓ · " } ?: "") + Nip19.shortNpub(e.pubkey), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        c.explorer.refEvent(e)?.let { ref ->
            Text(whoLine(c, e), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            Quote(c, ref, lines = 6)
        }
        if (e.kind in setOf(1, 1063, 20, 21, 22)) Text(plainText(c, e.content), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
        val link = linkOf(snap, e)
        if (link != null) LinkBlock(link)
        else if (e.kind == 4 || e.kind == 1059) Text(stringResource(R.string.det_no_link_dm), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    }
}

/** «Detalles»: fecha exacta, tipo, app, menciones, etiquetas, id y firma. */
@Composable
internal fun EvDetails(c: AppContainer, e: Event) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val ment = e.tags.filter { it.size > 1 && it[0] == "p" }.map { it[1] }.distinct()
    val tags = e.tags.filter { it.size > 1 && it[0] == "t" }.map { "#" + it[1] }.distinct()
    val ok = androidx.compose.runtime.remember(e.id) { EventSigning.verify(e) }
    @Composable fun kv(k: String, v: String, color: androidx.compose.ui.graphics.Color? = null) {
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(k, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
            Text(v, style = MaterialTheme.typography.bodySmall, color = color ?: androidx.compose.ui.graphics.Color.Unspecified, modifier = Modifier.weight(1f))
        }
    }
    Group {
        Text(stringResource(R.string.det_details), fontWeight = FontWeight.SemiBold)
        kv(stringResource(R.string.det_date), java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.MEDIUM).format(java.util.Date(e.createdAt * 1000)))
        kv(stringResource(R.string.det_type), actFolderLabel(Activity.folderOf(e)) + " (kind ${e.kind})")
        Suspicious.clientOf(e)?.let { kv(stringResource(R.string.det_app), it) }
        if (ment.isNotEmpty() && e.kind != 3) kv(stringResource(R.string.det_mentions), ment.take(12).map { personLabel(c, it) }.joinToString(", ") + if (ment.size > 12) " +${ment.size - 12}" else "")
        if (tags.isNotEmpty()) kv(stringResource(R.string.det_tags), tags.take(20).joinToString(" "))
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text("Id", color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
            Text(e.id.take(8) + "…" + e.id.takeLast(6) + " ⧉", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { clip.setText(AnnotatedString(e.id)); Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show() })
        }
        kv(stringResource(R.string.det_sig), if (ok) "✓ " + stringResource(R.string.det_sig_ok) else "✗ " + stringResource(R.string.det_sig_bad), color = if (ok) androidx.compose.ui.graphics.Color(0xFF2E8A5A) else Ts.colors.danger)
    }
}
