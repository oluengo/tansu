package io.github.oluengo.tansu.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil.compose.AsyncImage
import io.github.oluengo.tansu.data.AppSettings
import io.github.oluengo.tansu.data.People
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.foundation.layout.Spacer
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

/** Fotos de las personas (de serie, sí; se quitan en Ajustes › Vista). Solo https://; si no carga, la inicial. */
@Composable
internal fun photosOn(c: AppContainer): Boolean = c.settings.flow.collectAsStateWithLifecycle(initialValue = AppSettings()).value.photos

@Composable
internal fun PAvatar(c: AppContainer, pk: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val photos = photosOn(c)
    val a = acc.list.firstOrNull { it.pubkey == pk }
    if (a != null) Box(modifier) { io.github.oluengo.tansu.ui.common.Avatar(a, profiles[a.pubkey], size) }
    else Box(modifier.size(size).clip(CircleShape).background(Ts.colors.accentSoft), contentAlignment = Alignment.Center) {
        Text(personName(c, pk).removePrefix("@").take(1).uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.4f).sp)
        st.people[pk]?.picture?.takeIf { photos && it.startsWith("https://") }?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** Botón pequeño, solo con el icono (su nombre al mantener pulsado y para el lector de pantalla). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SmallIcon(icon: ImageVector, label: String, tag: String? = null, onClick: () -> Unit) {
    TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(), tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState()) {
        Box(Modifier.size(36.dp).clip(CircleShape).border(1.dp, Ts.colors.line, CircleShape).clickable(onClick = onClick).semantics { contentDescription = label }.let { if (tag != null) it.testTag(tag) else it },
            contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(18.dp), tint = Ts.colors.muted) }
    }
}

@Composable
internal fun PeopleScreen(c: AppContainer, snap: Snapshot, k: String, f: String, setF: (String) -> Unit, q: String, setQ: (String) -> Unit, searching: Boolean, go: (Route) -> Unit,
                          menu: Boolean = false, setMenu: (Boolean) -> Unit = {}) {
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
    // .csv con todo el perfil de cada persona (lo que se ve con el filtro puesto)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val csv = People.CSV_HEAD + "\n" + list.joinToString("") { p ->
            val x = st.people[p.pk]
            People.csvRow(p.pk, x?.profile(), x?.nip05ok == true, if (p.mutual) "mutual" else if (k == "follows") "you_follow" else "follows_you") + "\n"
        }
        runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } }
            .onSuccess { Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.pp_exported, list.size, list.size), Toast.LENGTH_SHORT).show() }
    }
    // Copia de tu lista de seguidos: el evento firmado tal cual (.json)
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val e = c.explorer.myFollows() ?: return@rememberLauncherForActivityResult
        uri ?: return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write((e.toJson().toString() + "\n").toByteArray()) } }
            .onSuccess { Toast.makeText(ctx, R.string.fv_saved_json, Toast.LENGTH_SHORT).show() }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
        val e = People.parseFollowFile(text, st.pubkey.orEmpty())
        if (e == null) Toast.makeText(ctx, R.string.fv_bad_file, Toast.LENGTH_LONG).show() else { c.explorer.fvFile = e; go(Route.FVersion("file")) }
    }
    Box(Modifier.fillMaxWidth().wrapContentSize(Alignment.TopEnd)) {
        DropdownMenu(expanded = menu, onDismissRequest = { setMenu(false) }) {
            @Composable fun item(icon: ImageVector, text: String, tag: String, on: () -> Unit) =
                DropdownMenuItem(leadingIcon = { Icon(icon, null, tint = Ts.colors.muted) }, text = { Text(text) }, onClick = { setMenu(false); on() }, modifier = Modifier.testTag(tag))
            if (k == "follows") {
                val n = remember(st.followVersions, st.fvTick, st.snapshot) { c.explorer.followVersions().size }
                item(Icons.Outlined.FileDownload, stringResource(R.string.fv_save_json), "fv_save_json") { if (c.explorer.myFollows() == null) Toast.makeText(ctx, R.string.fv_none_current, Toast.LENGTH_SHORT).show() else saveJson.launch("tansu-follows.json") }
                item(Icons.Outlined.FileUpload, stringResource(R.string.fv_restore_file), "fv_restore") { openFile.launch(arrayOf("application/json", "text/plain", "*/*")) }
                item(Icons.Outlined.History, stringResource(R.string.fv_versions) + if (n > 0) " · $n" else "", "fv_versions") { go(Route.FVersions) }
                item(Icons.Outlined.PhoneAndroid, stringResource(R.string.fv_save_device), "fv_device") { Toast.makeText(ctx, if (c.explorer.saveDeviceVersion()) R.string.fv_saved_device else R.string.fv_none_current, Toast.LENGTH_SHORT).show() }
                HorizontalDivider()
            }
            item(Icons.Outlined.TableChart, stringResource(R.string.pp_export_all), "pp_export") { export.launch("tansu-$k.csv") }
        }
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
        if (k == "followers" && fol != null && fol.at > 0) item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("fol_saved"), verticalAlignment = Alignment.CenterVertically) {
                Text((if (fol.loading) stringResource(R.string.pp_updating) else stringResource(R.string.pp_saved, ago(ctx, fol.at / 1000).replaceFirstChar { it.lowercase() })) + if (fol.stale) " · " + stringResource(R.string.pp_saved_offline) else "",
                    color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
                TextButton(onClick = { c.explorer.loadFollowers(force = true) }, enabled = !fol.loading) { Text(stringResource(R.string.pp_refresh)) }
            }
        }
        if (k == "followers") item {
            Text(stringResource(R.string.pp_approx) + if (fol?.capped == true) " " + stringResource(R.string.pp_capped, "2000") else "", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Ts.colors.lockSoft).padding(10.dp))
            if (fol == null || (fol.loading && fol.at == 0L)) Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text(stringResource(R.string.pp_loading), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (fol?.failed == true) TextButton(onClick = { c.explorer.loadFollowers(force = true) }) { Text(stringResource(R.string.load_failed) + " · " + stringResource(R.string.retry)) }
        }
        if (list.isEmpty() && !(k == "followers" && (fol == null || (fol.loading && fol.at == 0L)))) item {
            Text(stringResource(if (all.isNotEmpty()) R.string.act_none_filter else if (k == "follows") R.string.pp_none_follows else R.string.pp_none_followers), color = Ts.colors.muted, modifier = Modifier.padding(10.dp))
        }
        items(list.take(500), key = { it.pk }) { p -> PersonRow(c, k, p) { go(Route.Person(p.pk)) } }
        if (list.isNotEmpty()) item {
            Text(stringResource(R.string.pp_sorted), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, start = 6.dp))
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
        IconButton(onClick = { openNostr(ctx, npubUri(p.pk)) }, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.pp_open_app), Modifier.size(18.dp), tint = Ts.colors.muted) }
    }
}

/** Ficha de una persona: portada, foto, nombre, NIP-05, npub, botones pequeños, descripción, web, Lightning y los relés que usa. Sin notas. */
@Composable
internal fun PersonScreen(c: AppContainer, snap: Snapshot, pk: String, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    LaunchedEffect(pk) { c.explorer.loadPeople(listOf(pk)); c.explorer.loadTheirFollows(pk); c.explorer.loadRelaysOf(pk) }
    LaunchedEffect(snap.activity != null) { if (snap.activity != null) c.explorer.loadFollowers() }
    val p = st.people[pk]
    val photos = photosOn(c)
    val mine = remember(st.snapshot) { c.explorer.follows() }
    val theirs = st.followers[st.pubkey]?.list.orEmpty()
    val n = st.theirFollows[pk] ?: 0
    val withMe = remember(st.snapshot, pk) { c.explorer.activityWith(pk) }
    val link = profileLink(snap, pk)
    val rl = st.relaysOf[pk]
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("person")) {
        Box(Modifier.fillMaxWidth().height(96.dp).background(Ts.colors.accentSoft)) {
            p?.banner?.takeIf { photos && it.startsWith("https://") }?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Column(Modifier.padding(horizontal = 16.dp).offset(y = (-32).dp)) {
            PAvatar(c, pk, 64.dp, Modifier.border(3.dp, MaterialTheme.colorScheme.background, CircleShape))
            Text(personName(c, pk), fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
            Text((p?.nip05?.let { it.removePrefix("_@") + (if (p.nip05ok) " ✓" else " " + stringResource(R.string.pp_nip_unchecked)) + " · " } ?: "") + Nip19.shortNpub(pk),
                color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallIcon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.pp_open_app), "p_open") { openNostr(ctx, npubUri(pk)) }
                SmallIcon(Icons.Outlined.Public, stringResource(R.string.pp_open_web), "p_web") { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
                SmallIcon(Icons.Outlined.ContentCopy, stringResource(R.string.pp_copy_npub), "p_copy") { clip.setText(AnnotatedString(Nip19.hexToNpub(pk))); Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show() }
                SmallIcon(Icons.Outlined.Share, stringResource(R.string.pp_share), "p_share") { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }
            }
            if (!p?.about.isNullOrEmpty()) Text(plainText(c, p!!.about), modifier = Modifier.padding(top = 8.dp))
            People.websiteUrl(p?.website)?.let { w ->
                Row(Modifier.padding(top = 6.dp).clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(w))) } }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Link, null, Modifier.size(16.dp), tint = Ts.colors.muted)
                    Text(w.removePrefix("https://").removePrefix("http://").trimEnd('/'), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            p?.lud16?.let { l ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Bolt, null, Modifier.size(16.dp), tint = Ts.colors.muted)
                    Text(l, color = Ts.colors.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            val rel = when { pk in mine && pk in theirs -> stringResource(R.string.pp_mutual_long); pk in mine -> stringResource(R.string.pp_you_follow); pk in theirs -> stringResource(R.string.pp_follows_you); else -> null }
            val date = p?.pdate?.takeIf { it > 0 }?.let { stringResource(R.string.pp_profile_of, fmtDay(it)) }
            val line = listOfNotNull(rel, if (n > 0) stringResource(R.string.pp_they_follow, "%,d".format(n)) else null, date).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp).offset(y = (-24).dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Section(stringResource(R.string.pp_relays) + if (!rl.isNullOrEmpty()) " · ${rl.size}" else "")
            when {
                rl == null -> Text(stringResource(R.string.pp_relays_wait), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                rl.isEmpty() -> Text(stringResource(R.string.pp_relays_none), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp).testTag("p_relays")) {
                    rl.forEachIndexed { i, x ->
                        if (i > 0) HorizontalDivider(color = Ts.colors.line)
                        Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Dns, null, Modifier.size(15.dp), tint = Ts.colors.muted)
                            Text(x.url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(stringResource(if (x.read && x.write) R.string.pp_rw else if (x.write) R.string.pp_w else R.string.pp_r), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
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
}

internal fun fmtDay(sec: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(java.util.Date(sec * 1000))

// ---------- Versiones de tu lista de seguidos ----------

@Composable
internal fun FVersionsScreen(c: AppContainer, snap: Snapshot, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { c.explorer.loadActivity(); c.explorer.loadFollowVersions() }
    if (snap.activity == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val cur = remember(st.snapshot) { c.explorer.myFollows() }
    val l = remember(st.followVersions, st.fvTick, st.snapshot) { c.explorer.followVersions() }
    val loading = st.pubkey !in st.followVersions || st.followVersions[st.pubkey] == null
    LazyColumn(Modifier.fillMaxSize().testTag("fversions"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item { Text(stringResource(R.string.fv_intro), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) }
        if (loading) item { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) } }
        if (l.isEmpty() && !loading) item { Text(stringResource(R.string.fv_none), color = Ts.colors.muted, modifier = Modifier.padding(10.dp)) }
        items(l, key = { it.event.id }) { v ->
            val d = People.diff(v.event, cur)
            val isCur = cur != null && v.event.id == cur.id
            val where = (v.relays.map { it.removePrefix("wss://").removePrefix("ws://").trimEnd('/') }.take(4) + if (v.device) listOf(stringResource(R.string.fv_on_device)) else emptyList()).joinToString(", ").ifEmpty { "—" }
            val delta = if (isCur) stringResource(R.string.fv_current) else listOfNotNull(d.missing.size.takeIf { it > 0 }?.let { "+$it" }, d.extra.size.takeIf { it > 0 }?.let { "−$it" }).joinToString(" ").ifEmpty { stringResource(R.string.fv_same) }
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp)).background(if (isCur) Ts.colors.accentSoft else MaterialTheme.colorScheme.surface)
                .clickable { go(Route.FVersion(v.event.id)) }.padding(12.dp).testTag("fver"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(fmtDay(v.event.createdAt) + " · " + pluralStringResource(R.plurals.fv_people, d.size, d.size), fontWeight = FontWeight.SemiBold)
                    Text("$delta · " + stringResource(R.string.fv_in, where), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!isCur) Text("›", fontSize = 20.sp, color = Ts.colors.muted)
            }
        }
    }
}

@Composable
internal fun FVersionScreen(c: AppContainer, snap: Snapshot, id: String, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val canSign = acc.list.firstOrNull { it.pubkey == st.pubkey }?.canSign == true
    val cur = remember(st.snapshot) { c.explorer.myFollows() }
    val file = id == "file"
    val v = remember(st.followVersions, st.fvTick, st.snapshot, id) { if (file) c.explorer.fvFile?.let { io.github.oluengo.tansu.data.Explorer.FollowVersion(it, emptySet(), false) } else c.explorer.followVersions().firstOrNull { it.event.id == id } }
    if (v == null) { Text(stringResource(R.string.fv_none), color = Ts.colors.muted, modifier = Modifier.padding(16.dp)); return }
    val d = remember(v, cur) { People.diff(v.event, cur) }
    val isCur = cur != null && v.event.id == cur.id
    LaunchedEffect(d) { c.explorer.loadPeople((d.missing + d.extra).take(400)) }
    var all by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Boolean?>(null) } // true = añadir solo las que faltan
    val names = { l: List<String> -> l.take(if (all) 400 else 6).joinToString(", ") { pNameOf(c, it) } + if (!all && l.size > 6) ", …" else "" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("fversion"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text((if (file) stringResource(R.string.fv_file) + " (" + fmtDay(v.event.createdAt) + ")" else fmtDay(v.event.createdAt)) + " · " + pluralStringResource(R.plurals.fv_people, d.size, d.size), fontWeight = FontWeight.SemiBold)
            Text(stringResource(if (isCur) R.string.fv_is_current else R.string.fv_vs_current), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            if (d.missing.isNotEmpty()) {
                Text(pluralStringResource(R.plurals.fv_missing, d.missing.size, d.missing.size), color = androidx.compose.ui.graphics.Color(0xFF2E8B57), fontWeight = FontWeight.SemiBold)
                Text(names(d.missing), style = MaterialTheme.typography.bodySmall)
            }
            if (d.extra.isNotEmpty()) {
                Text(pluralStringResource(R.plurals.fv_extra, d.extra.size, d.extra.size), color = Ts.colors.lock, fontWeight = FontWeight.SemiBold)
                Text(names(d.extra), style = MaterialTheme.typography.bodySmall)
            }
            if (!all && (d.missing.size > 6 || d.extra.size > 6)) TextButton(onClick = { all = true }) { Text(stringResource(R.string.fv_see_all)) }
        }
        if (!isCur && (d.missing.isNotEmpty() || d.extra.isNotEmpty())) {
            if (canSign) {
                Button(onClick = { ask = false }, modifier = Modifier.fillMaxWidth().testTag("fv_restore_all")) { Text(stringResource(R.string.fv_restore_this)) }
                if (d.missing.isNotEmpty() && d.extra.isNotEmpty()) OutlinedButton(onClick = { ask = true }, modifier = Modifier.fillMaxWidth().testTag("fv_add")) { Text(pluralStringResource(R.plurals.fv_add_missing, d.missing.size, d.missing.size)) }
                Text(stringResource(R.string.fv_sign_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            } else Text(stringResource(R.string.fv_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        if (v.device) TextButton(onClick = { c.explorer.forgetDeviceVersion(v.event.id); Toast.makeText(ctx, R.string.fv_forgot, Toast.LENGTH_SHORT).show(); back() }) {
            Text(stringResource(R.string.fv_forget), color = Ts.colors.danger)
        }
    }
    ask?.let { addOnly ->
        val resend = !addOnly && file && People.resendAsIs(v.event, cur)
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(stringResource(if (addOnly) R.string.fv_add_title else R.string.fv_restore_this)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (addOnly) pluralStringResource(R.plurals.fv_confirm_add, d.missing.size, d.missing.size) else if (resend) stringResource(R.string.fv_confirm_resend) else stringResource(R.string.fv_confirm_all, d.missing.size.toString(), d.extra.size.toString()))
                    Text(stringResource(if (resend) R.string.fv_resend_note else R.string.fv_sign_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                val label = stringResource(R.string.fv_trash_title)
                TextButton(onClick = {
                    ask = null
                    scope.launch {
                        c.explorer.restoreFollows(v.event, addOnly, label)
                            .onSuccess { Toast.makeText(ctx, if (addOnly) R.string.fv_done_add else R.string.fv_done, Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(ctx, io.github.oluengo.tansu.ui.common.errorText(ctx, it), Toast.LENGTH_LONG).show() }
                    }
                }) { Text(stringResource(if (addOnly) R.string.fv_add_go else R.string.fv_restore_go), color = if (addOnly) MaterialTheme.colorScheme.primary else Ts.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(R.string.cancel)) } },
        )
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

// ---------- Zaps recibidos (pedido por Oscar el 26-12-2026; sin ID) ----------

@Composable
internal fun ZapsInScreen(c: AppContainer, snap: Snapshot, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(st.pubkey) { c.explorer.loadZapsIn() }
    val l = st.zapsIn[st.pubkey]
    if (l == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    LaunchedEffect(l.size) {
        c.explorer.loadPeople(l.take(600).mapNotNull { it.from })
        c.explorer.loadRefs(l.take(300).mapNotNull { z -> z.note?.let { io.github.oluengo.tansu.nostr.Event(z.id, "", z.at, 9735, listOf(listOf("e", it)), "", "") } })
    }
    LazyColumn(Modifier.fillMaxSize().testTag("zapsin"), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item { ZapTotals(c, sentFirst = false) }
        if (st.pubkey in st.zapsInFailed) item { TextButton(onClick = { c.explorer.loadZapsIn(force = true) }) { Text(stringResource(R.string.load_failed) + " · " + stringResource(R.string.retry)) } }
        else if (l.isEmpty()) item { Text(stringResource(R.string.zi_none), color = Ts.colors.muted, modifier = Modifier.padding(10.dp)) }
        items(l.take(500), key = { it.id }) { z ->
            val ref = z.note?.let { st.refs[it] ?: snap.activity?.events?.get(it) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).let { m -> z.from?.let { f -> m.clickable { go(Route.Person(f)) } } ?: m }.padding(vertical = 8.dp, horizontal = 6.dp).testTag("zrow"),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val from = z.from
                if (from != null) PAvatar(c, from) else Box(Modifier.size(40.dp).clip(CircleShape).background(Ts.colors.accentSoft), contentAlignment = Alignment.Center) { Text("?", color = MaterialTheme.colorScheme.primary) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text((z.from?.let { personLabel(c, it) } ?: stringResource(R.string.zi_anon)) + " · " + "%,d sats".format(z.sats), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (ref != null) Quote(c, ref)
                    if (z.message.isNotEmpty()) Text(plainText(c, z.message), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(ago(ctx, z.at) + (if (z.checked) "" else " · " + stringResource(R.string.zi_unchecked)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Text(stringResource(R.string.zi_check_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp)) }
        item { Text(stringResource(R.string.zi_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp)) }
    }
}

/**
 * Pedido por Oscar (27-12-2026, sin ID): totales de zaps en una tabla pequeña, filas Enviados / Recibidos y columnas
 * Últimos 30 días / Total; la fila de la pantalla, primero y en negrita (igual que la web).
 */
@Composable
internal fun ZapTotals(c: AppContainer, sentFirst: Boolean) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    LaunchedEffect(st.pubkey) { c.explorer.loadZapsIn() }
    val since = System.currentTimeMillis() / 1000 - 30 * 86400L
    val recv = st.zapsIn[st.pubkey]?.takeIf { st.pubkey !in st.zapsInFailed }?.let { io.github.oluengo.tansu.data.ZapsIn.totals(it, since) }
    val act = st.snapshot?.activity
    val sent = act?.let { io.github.oluengo.tansu.data.ZapsIn.sentTotals(it.folders["zaps"].orEmpty(), since) }
    fun n(v: Pair<Long, Long>?, i: Int) = v?.let { "%,d sats".format(if (i == 0) it.first else it.second) } ?: "…"
    val rows = if (sentFirst) listOf(R.string.zt_sent to sent, R.string.zt_recv to recv) else listOf(R.string.zt_recv to recv, R.string.zt_sent to sent)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 14.dp, vertical = 8.dp).testTag("zaptotals")) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.zt_month), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.2f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Text(stringResource(R.string.zt_all), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.2f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        rows.forEachIndexed { i, (label, v) ->
            val w = if (i == 0) FontWeight.Bold else FontWeight.Normal
            val col = if (i == 0) MaterialTheme.colorScheme.onSurface else Ts.colors.muted
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(stringResource(label), fontWeight = w, color = col, modifier = Modifier.weight(1f))
                Text(n(v, 0), fontWeight = w, color = col, modifier = Modifier.weight(1.2f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Text(n(v, 1), fontWeight = w, color = col, modifier = Modifier.weight(1.2f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
        Text(stringResource(R.string.zt_note, maxOf(act?.zapRelays ?: 0, c.explorer.zapInRelays[st.pubkey] ?: 0)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
    }
}
