package io.github.oluengo.tansu.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Detail
import io.github.oluengo.tansu.data.Snapshot
import io.github.oluengo.tansu.nostr.Nip19
import io.github.oluengo.tansu.ui.common.ago
import io.github.oluengo.tansu.ui.theme.Ts

// «Sigues» y «Te siguen» (pedido por Oscar el 25-12-2026; sin ID): solo para ver y abrir.
// Tansu no cambia la lista de seguidos. «Te siguen» es aproximado (Nostr no guarda seguidores).

internal data class PersonRel(val pk: String, val iFollow: Boolean, val followsMe: Boolean) { val mutual get() = iFollow && followsMe }

internal fun peopleOf(c: AppContainer, k: String): List<PersonRel> {
    val st = c.explorer.state.value
    val me = st.pubkey
    val mine = c.explorer.follows()
    val theirs = st.followers[me]?.list.orEmpty()
    val pks = if (k == "follows") mine.filter { it.length == 64 && it != me } else theirs.keys.toList()
    return pks.map { PersonRel(it, it in mine, it in theirs) }
}

/** Lo mismo que personName / personLabel / personNip05, fuera de Compose (para filtrar y ordenar). */
private fun pNameOf(c: AppContainer, pk: String): String {
    c.accounts.state.value.list.firstOrNull { it.pubkey == pk }?.let { return io.github.oluengo.tansu.ui.common.accountName(it, c.profiles.state.value[pk]) }
    val st = c.explorer.state.value
    return (st.people[pk]?.name ?: st.repliers[pk]?.name)?.let { "@$it" } ?: Nip19.shortNpub(pk)
}
private fun pLabelOf(c: AppContainer, pk: String) = pNameOf(c, pk).let { n -> Nip19.shortNpub(pk).let { if (n == it) it else "$n ($it)" } }
private fun pNipOf(c: AppContainer, pk: String) = c.explorer.state.value.people[pk]?.takeIf { it.nip05ok }?.nip05?.removePrefix("_@")

internal fun npubUri(pk: String) = "nostr:" + Nip19.hexToNpub(pk)
internal fun profileLink(snap: Snapshot?, pk: String) = Detail.SITE + "/e/#" + Nip19.nprofile(pk, snap?.relays.orEmpty().filter { it.startsWith("wss://") })

/** Abre en la app de Nostr que haya por defecto (o avisa si no hay ninguna). */
internal fun openNostr(ctx: android.content.Context, uri: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (_: Exception) { Toast.makeText(ctx, R.string.pp_no_app, Toast.LENGTH_LONG).show() }
}

private val FILTERS = mapOf("follows" to listOf("all", "mutual", "notback", "nonip"), "followers" to listOf("all", "mutual", "notfollowed", "spam"))

@Composable
internal fun PAvatar(c: AppContainer, pk: String, size: Dp = 40.dp) {
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val a = acc.list.firstOrNull { it.pubkey == pk }
    if (a != null) io.github.oluengo.tansu.ui.common.Avatar(a, profiles[a.pubkey], size)
    else Box(Modifier.size(size).clip(CircleShape).background(Ts.colors.accentSoft), contentAlignment = Alignment.Center) {
        Text(personName(c, pk).removePrefix("@").take(1).uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.4f).sp)
    }
}

@Composable
internal fun PeopleScreen(c: AppContainer, snap: Snapshot, k: String, f: String, setF: (String) -> Unit, q: String, setQ: (String) -> Unit, searching: Boolean, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { c.explorer.loadActivity() }
    LaunchedEffect(st.pubkey, snap.activity != null) { if (snap.activity != null) c.explorer.loadFollowers() }
    if (snap.activity == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val fol = st.followers[st.pubkey]
    val all = remember(st.snapshot, fol) { peopleOf(c, k) }
    fun spam(p: PersonRel) = !p.iFollow && st.people[p.pk]?.let { it.name == null } == true
    fun match(p: PersonRel, x: String) = when (x) {
        "mutual" -> p.mutual
        "notback" -> !p.followsMe
        "notfollowed" -> !p.iFollow
        "nonip" -> pNipOf(c, p.pk) == null
        "spam" -> spam(p)
        else -> true
    }
    val ql = q.trim().lowercase()
    // Filtrar y ordenar solo cuando cambia algo (no en cada repintado): con miles de personas pesa
    val list = remember(all, f, ql, st.people) {
        all.filter { p -> match(p, f) && (ql.isEmpty() || (pLabelOf(c, p.pk) + " " + Nip19.hexToNpub(p.pk) + " " + (st.people[p.pk]?.nip05 ?: "")).lowercase().contains(ql)) }
            .map { it to pNameOf(c, it.pk).removePrefix("@").lowercase() }.sortedBy { it.second }.map { it.first }
    }
    val counts = remember(all, st.people) { FILTERS[k].orEmpty().associateWith { x -> all.count { match(it, x) } } }
    // Los nombres de toda la lista (no solo de lo que se ve): si no, al ordenar por nombre faltarían los de abajo
    LaunchedEffect(all.size) { c.explorer.loadPeople(all.take(2000).map { it.pk }) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val cell = { v: String -> if (Regex("[\",\n;]").containsMatchIn(v)) "\"" + v.replace("\"", "\"\"") + "\"" else v }
        val csv = "name,npub,nip05,relation\n" + list.joinToString("") { p ->
            listOf(st.people[p.pk]?.name.orEmpty(), Nip19.hexToNpub(p.pk), pNipOf(c, p.pk).orEmpty(), if (p.mutual) "mutual" else if (k == "follows") "you_follow" else "follows_you").joinToString(",") { cell(it) } + "\n"
        }
        runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } }
            .onSuccess { Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.pp_exported, list.size, list.size), Toast.LENGTH_SHORT).show() }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("people_$k"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        if (searching) item {
            OutlinedTextField(q, setQ, placeholder = { Text(stringResource(R.string.pp_q)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FILTERS[k].orEmpty().forEach { x ->
                    val label = stringResource(when (x) { "mutual" -> R.string.pp_c_mutual; "notback" -> R.string.pp_c_notback; "notfollowed" -> R.string.pp_c_notfollowed; "nonip" -> R.string.pp_c_nonip; "spam" -> R.string.pp_c_spam; else -> R.string.pp_c_all })
                    FilterChip(selected = f == x, onClick = { setF(x) }, label = { Text(if (x == "all") label else "$label · ${counts[x] ?: 0}") })
                }
            }
        }
        if (k == "followers") item {
            Text(stringResource(R.string.pp_approx) + if (fol?.capped == true) " " + stringResource(R.string.pp_capped, "2000") else "", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Ts.colors.lockSoft).padding(10.dp))
            if (fol == null || fol.loading) Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text(stringResource(R.string.pp_loading), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (fol?.failed == true) TextButton(onClick = { c.explorer.loadFollowers(force = true) }) { Text(stringResource(R.string.load_failed) + " · " + stringResource(R.string.retry)) }
        }
        if (list.isEmpty() && !(k == "followers" && fol?.loading != false)) item {
            Text(stringResource(if (all.isNotEmpty()) R.string.act_none_filter else if (k == "follows") R.string.pp_none_follows else R.string.pp_none_followers), color = Ts.colors.muted, modifier = Modifier.padding(10.dp))
        }
        items(list.take(500), key = { it.pk }) { p -> PersonRow(c, k, p) { go(Route.Person(p.pk)) } }
        if (list.isNotEmpty()) item {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pp_sorted), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { export.launch("tansu-$k.csv") }) { Text("⇩ " + stringResource(R.string.pp_export)) }
            }
        }
    }
}

@Composable
private fun PersonRow(c: AppContainer, k: String, p: PersonRel, onClick: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val person = st.people[p.pk]
    val nip = person?.nip05?.removePrefix("_@")
    val rel = if (p.mutual) stringResource(R.string.pp_mutual) else if (k == "follows") stringResource(R.string.pp_notback_one) else stringResource(R.string.pp_notfollowed_one)
    val relColor = if (p.mutual) androidx.compose.ui.graphics.Color(0xFF2E8B57) else if (k == "follows") Ts.colors.muted else Ts.colors.lock
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 6.dp).testTag("prow"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PAvatar(c, p.pk)
        Column(Modifier.weight(1f)) {
            Text(personLabel(c, p.pk), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row {
                Text((nip?.let { it + if (person.nip05ok) " ✓" else " " + stringResource(R.string.pp_nip_unchecked) } ?: stringResource(R.string.pp_no_nip)) + " · ",
                    color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(rel, color = relColor, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        Text("↗", fontSize = 20.sp, color = Ts.colors.muted, modifier = Modifier.clip(CircleShape).clickable { openNostr(ctx, npubUri(p.pk)) }.padding(8.dp))
    }
}

@Composable
internal fun PersonScreen(c: AppContainer, snap: Snapshot, pk: String, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    LaunchedEffect(pk) { c.explorer.loadPeople(listOf(pk)); c.explorer.loadTheirFollows(pk) }
    LaunchedEffect(snap.activity != null) { if (snap.activity != null) c.explorer.loadFollowers() }
    val p = st.people[pk]
    val mine = remember(st.snapshot) { c.explorer.follows() }
    val theirs = st.followers[st.pubkey]?.list.orEmpty()
    val n = st.theirFollows[pk] ?: 0
    val withMe = remember(st.snapshot, pk) { c.explorer.activityWith(pk) }
    val link = profileLink(snap, pk)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).testTag("person"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PAvatar(c, pk, 64.dp)
            Text(personName(c, pk), fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
            Text(Nip19.shortNpub(pk), fontFamily = FontFamily.Monospace, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            p?.nip05?.let { Text(it.removePrefix("_@") + if (p.nip05ok) " ✓" else " " + stringResource(R.string.pp_nip_unchecked), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall) }
            if (!p?.about.isNullOrEmpty()) Text(plainText(c, p!!.about), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            val rel = when { pk in mine && pk in theirs -> stringResource(R.string.pp_mutual_long); pk in mine -> stringResource(R.string.pp_you_follow); pk in theirs -> stringResource(R.string.pp_follows_you); else -> null }
            val line = listOfNotNull(rel, if (n > 0) stringResource(R.string.pp_they_follow, "%,d".format(n)) else null).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        Button(onClick = { openNostr(ctx, npubUri(pk)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pp_open_app)) }
        OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pp_open_web)) }
        OutlinedButton(onClick = { clip.setText(AnnotatedString(Nip19.hexToNpub(pk))); Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pp_copy_npub)) }
        OutlinedButton(onClick = { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pp_share)) }
        Text(stringResource(R.string.pp_links_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        if (withMe.isNotEmpty()) {
            Section(stringResource(R.string.pp_with_you))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Route.PAct(pk)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(pluralStringResource(R.plurals.pp_with_n, withMe.size, withMe.size), fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.pp_last, ago(ctx, withMe.first().createdAt)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                Text("›", fontSize = 20.sp, color = Ts.colors.muted)
            }
        }
    }
}

@Composable
internal fun PActScreen(c: AppContainer, snap: Snapshot, pk: String, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val l = remember(st.snapshot, pk) { c.explorer.activityWith(pk).take(300) }
    LaunchedEffect(l.size) { c.explorer.loadRefs(l); c.explorer.loadPeople(listOf(pk)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        if (l.isEmpty()) item { Text(stringResource(R.string.act_none), color = Ts.colors.muted, modifier = Modifier.padding(10.dp)) }
        items(l, key = { it.id }) { e -> EvRow(c, snap, e, null) { go(Route.Ev(e.id)) } }
    }
}
