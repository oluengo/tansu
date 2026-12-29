@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.oluengo.tansu.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Account
import io.github.oluengo.tansu.data.Activity
import io.github.oluengo.tansu.data.Detail
import io.github.oluengo.tansu.data.AppSettings
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.data.Jsonl
import io.github.oluengo.tansu.data.RelayCopy
import io.github.oluengo.tansu.data.Risk
import io.github.oluengo.tansu.data.Snapshot
import io.github.oluengo.tansu.data.Spam
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.nostr.Nip19
import io.github.oluengo.tansu.nostr.RelayPool
import io.github.oluengo.tansu.ui.common.Badge
import io.github.oluengo.tansu.ui.common.EmptyNote
import io.github.oluengo.tansu.ui.common.Group
import io.github.oluengo.tansu.ui.common.ago
import io.github.oluengo.tansu.ui.common.errorText
import io.github.oluengo.tansu.ui.common.fullDate
import kotlinx.coroutines.launch
import io.github.oluengo.tansu.ui.theme.Ts

// ---------- Actividad (TAN-006): lo firmado por la cuenta, en 5 grupos. Igual que la web. ----------

internal fun evKey(id: String) = "v:$id"

private val ICON = mapOf(
    "notes" to "✎", "articles" to "❡", "media" to "▤", "reposts" to "⟲", "reactions" to "♥", "zaps" to "⚡",
    "dms" to "✉", "account" to "◉", "deletions" to "⌫", "other" to "?",
)

private fun res(ctx: Context, name: String): Int = ctx.resources.getIdentifier(name, "string", ctx.packageName)
private fun str(ctx: Context, name: String, vararg a: Any): String = res(ctx, name).let { if (it == 0) name else ctx.getString(it, *a) }

@Composable
internal fun actFolderLabel(k: String): String = str(LocalContext.current, "act_f_$k")

private fun firstLine(t: String) = t.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

/** Título de un evento para las listas (como evTitle en la web). */
internal fun evTitle(ctx: Context, e: Event): String {
    val c = e.content
    return when (e.kind) {
        1 -> firstLine(c).ifEmpty { ctx.getString(R.string.act_t_empty) }
        30023, 30024 -> e.tag("title") ?: e.tag("d") ?: ctx.getString(R.string.act_t_article)
        1063 -> e.tag("alt") ?: e.tag("summary") ?: firstLine(c).ifEmpty { ctx.getString(R.string.act_t_file) }
        20, 21, 22 -> e.tag("title") ?: firstLine(c).ifEmpty { ctx.getString(R.string.act_t_media) }
        6 -> ctx.getString(R.string.act_t_repost)
        16 -> ctx.getString(R.string.act_t_repost_k, e.tag("k") ?: "?")
        7 -> ctx.getString(R.string.act_t_reaction, if (c.isEmpty() || c == "+") "♥\uFE0E" else c.take(20))
        9734 -> ctx.getString(R.string.act_t_zap, e.tag("amount")?.toLongOrNull()?.let { "%,d".format(it / 1000) } ?: "?")
        4, 1059 -> ctx.getString(R.string.act_t_dm)
        0 -> ctx.getString(R.string.act_t_profile, io.github.oluengo.tansu.data.Spam.profileOf(e)?.first ?: "—")
        3 -> ctx.getString(R.string.act_t_follows, e.tagValues("p").size.toString())
        10002 -> ctx.getString(R.string.act_t_relays, e.tagValues("r").size.toString())
        10050 -> ctx.getString(R.string.act_t_dmrelays, e.tagValues("relay").size.toString())
        5 -> ctx.getString(R.string.act_t_deletion, e.tags.count { it.firstOrNull() == "e" || it.firstOrNull() == "a" }.toString())
        else -> ctx.getString(R.string.act_t_kind, e.kind.toString())
    }
}

private fun evMeta(ctx: Context, e: Event, replies: Int?): String = buildList {
    add(fullDate(e.createdAt))
    val to = e.tag("p")
    if (Activity.isReply(e)) add(if (to != null) ctx.getString(R.string.act_m_reply_to, Nip19.shortNpub(to)) else ctx.getString(R.string.act_m_reply))
    if (e.kind in setOf(4, 6, 7, 16, 9734) && to != null) add(ctx.getString(R.string.act_m_to, Nip19.shortNpub(to)))
    if (e.kind == 1059) add(ctx.getString(R.string.act_m_wrap))
    if (e.kind == 30024) add(ctx.getString(R.string.act_m_draft))
    if (replies != null && replies > 0) add("↳ " + ctx.resources.getQuantityString(R.plurals.act_replies, replies, replies))
}.joinToString(" · ")

@Composable
internal fun relaysTabLabel(snap: Snapshot?, events: List<Event>): String {
    val label = stringResource(R.string.f_relays)
    snap ?: return label
    val cp = snap.copies(events)
    return "$label · ${cp.count { it.state == RelayCopy.State.CURRENT }}/${cp.count { it.state != RelayCopy.State.UNKNOWN }}"
}

/** Pestañas de la ficha (Contenido · Relés · Respuestas), la misma para todo. */
@Composable
internal fun FichaTabs(tab: Int, labels: List<String>, onTab: (Int) -> Unit) {
    TabRow(selectedTabIndex = tab.coerceIn(0, labels.lastIndex), containerColor = Color.Transparent) {
        labels.forEachIndexed { i, l -> Tab(selected = tab == i, onClick = { onTab(i) }, text = { Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
    }
}

/** Pide una fecha (AAAA-MM-DD) y devuelve el instante (segundos) en que empieza ese día. */
@Composable
internal fun DateDialog(title: String, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    var text by remember { mutableStateOf(java.time.LocalDate.now().minusYears(1).toString()) }
    val date = runCatching { java.time.LocalDate.parse(text.trim()) }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, isError = date == null, placeholder = { Text("2025-12-31") })
                Text(stringResource(R.string.act_sel_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(enabled = date != null, onClick = { date?.let { onPick(it.atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()) } }) { Text(stringResource(R.string.act_sel_choose)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun year(e: Event) = java.time.Instant.ofEpochSecond(e.createdAt).atZone(java.time.ZoneId.systemDefault()).year

/** La carpeta [k] con el filtro [f] (all, posts, replies, withreplies, risk o un año) y la búsqueda [q] en el texto. */
internal fun actList(snap: Snapshot, k: String, f: String, q: String, risky: List<Risk.Item>, replies: Map<String, List<Event>> = emptyMap()): List<Event> {
    val all = snap.activity?.folders?.get(k).orEmpty()
    val needle = q.trim().lowercase()
    val risk = if (f == "risk") risky.map { it.key }.toSet() else emptySet()
    return all.filter { e ->
        val okF = when {
            f == "all" -> true
            f == "posts" -> !Activity.isReply(e)
            f == "replies" -> Activity.isReply(e)
            f == "withreplies" -> !replies[e.id].isNullOrEmpty()
            f == "risk" -> evKey(e.id) in risk
            f.length == 4 && f.all(Char::isDigit) -> year(e) == f.toInt()
            else -> true
        }
        okF && (needle.isEmpty() || (e.kind != 4 && e.kind != 1059 && needle in (e.content + " " + (e.tag("title") ?: "")).lowercase()))
    }
}

@Composable
private fun ActIcon(k: String) {
    val (bg, fg) = when (k) {
        "notes", "articles", "media", "reposts", "reactions", "zaps" -> Color(0x1F2E8B57) to Color(0xFF2E8B57)
        "dms" -> Ts.colors.accentSoft to MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceVariant to Ts.colors.muted
    }
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(bg), contentAlignment = Alignment.Center) { io.github.oluengo.tansu.ui.common.Glyph(ICON[k] ?: "?", fg) }
}

@Composable
private fun ActLoading(c: AppContainer, snap: Snapshot): Boolean {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    if (snap.activity != null) return false
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (st.actFailed) {
            Text(stringResource(R.string.load_failed), color = Ts.colors.muted)
            OutlinedButton(onClick = { c.explorer.loadActivity(force = true) }, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.retry)) }
        } else {
            CircularProgressIndicator()
            Text(stringResource(R.string.act_loading), color = Ts.colors.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
    return true
}

@Composable
internal fun ActivityScreen(c: AppContainer, snap: Snapshot, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    if (ActLoading(c, snap)) return
    val act = snap.activity ?: return
    PullToRefreshBox(isRefreshing = st.actLoading, onRefresh = { c.explorer.loadActivity(force = true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item { Text(stringResource(R.string.act_intro), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) }
            Activity.GROUPS.forEach { (g, folders) ->
                item(key = "g:$g") { Section(str(ctx, "act_g_$g")) }
                if (g == "acct") item(key = "people") {
                    // «Sigues» y «Te siguen» (solo ver y abrir)
                    LaunchedEffect(st.pubkey) { c.explorer.loadFollowers() }
                    val fol = st.followers[st.pubkey]
                    listOf("follows" to remember(st.snapshot) { peopleOf(c, "follows").size.let { "%,d".format(it) } },
                        "followers" to when { fol == null || fol.loading -> "…"; fol.failed -> "?"; else -> "≈ " + "%,d".format(fol.list.size) }).forEach { (k, n) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Route.People(k)) }.padding(10.dp).testTag("act_$k"),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { io.github.oluengo.tansu.ui.common.Glyph(if (k == "follows") "👥" else "👤", Ts.colors.muted) }
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(if (k == "follows") R.string.pp_follows else R.string.pp_followers), fontWeight = FontWeight.SemiBold)
                                Text(stringResource(if (k == "follows") R.string.pp_s_follows else R.string.pp_s_followers), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                            Text(n, color = Ts.colors.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(folders, key = { "f:" + it.key }) { f ->
                    val l = act.folders[f.key].orEmpty()
                    val sub = when (f.key) {
                        "articles" -> stringResource(R.string.act_s_articles, l.count { it.kind == 30023 }.toString(), l.count { it.kind == 30024 }.toString())
                        "other" -> l.map { it.kind }.distinct().sorted().take(8).joinToString(", ")
                        else -> str(ctx, "act_s_" + f.key)
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Route.ActFolder(f.key)) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ActIcon(f.key)
                        Column(Modifier.weight(1f)) {
                            Text(str(ctx, "act_f_" + f.key), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (sub.isNotEmpty()) Text(sub, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("%,d".format(l.size), color = Ts.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (g == "inter") item(key = "zapsin") {
                    // Zaps recibidos: solo ver (no son eventos de la cuenta)
                    LaunchedEffect(st.pubkey) { c.explorer.loadZapsIn() }
                    val z = st.zapsIn[st.pubkey]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Route.ZapsIn) }.padding(10.dp).testTag("act_zapsin"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ActIcon("zaps")
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.zi_title), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(if (z != null) stringResource(R.string.zi_sub, "%,d".format(z.sumOf { it.sats })) else stringResource(R.string.zi_s), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text(when { z == null -> "…"; st.pubkey in st.zapsInFailed -> "?"; else -> "%,d".format(z.size) }, color = Ts.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (act.cacheOnly.isNotEmpty()) item {
                Text(ctx.resources.getQuantityString(R.plurals.act_cache_note, act.cacheOnly.size, act.cacheOnly.size), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
            item { Text(stringResource(R.string.act_cache_where), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp)) }
        }
    }
}

/** Puntos por relay de la cuenta: verde = lo tiene; gris = no; hueco = no respondió. */
@Composable
private fun Dots(snap: Snapshot, e: Event) {
    val ok = Color(0xFF2E8B57)
    val cps = snap.copies(listOf(e))
    val label = stringResource(R.string.dots_label, cps.count { it.state != RelayCopy.State.MISSING && it.state != RelayCopy.State.UNKNOWN }, cps.count { it.state != RelayCopy.State.UNKNOWN })
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 4.dp).semantics(mergeDescendants = true) { contentDescription = label }) {
        cps.forEach { cp ->
            val m = Modifier.size(7.dp).clip(CircleShape)
            when (cp.state) {
                RelayCopy.State.UNKNOWN -> Box(m.background(Color.Transparent).padding(1.dp).background(Ts.colors.line.copy(alpha = 0.5f), CircleShape))
                RelayCopy.State.MISSING -> Box(m.background(Ts.colors.line))
                else -> Box(m.background(ok))
            }
        }
    }
}

@Composable
internal fun EvRow(c: AppContainer, snap: Snapshot, e: Event, sel: Selection?, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val key = evKey(e.id)
    val on = sel != null && key in sel
    val replies = st.replies[e.id]
    val follows = remember(snap) { c.explorer.follows() }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (on) Ts.colors.accentSoft else Color.Transparent)
            .combinedClickable(
                onClick = { if (sel?.active == true) sel.toggle(listOf(key)) else onClick() },
                onLongClick = sel?.let { s -> { s.start(listOf(key)) } },
            ).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = if (e.kind in RICH) Alignment.Top else Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sel?.active == true) Checkbox(checked = on, onCheckedChange = null)
        if (e.kind in RICH) Column(Modifier.weight(1f)) {
            // TAN-010: quién y a quién, cuándo y con qué app; un trozo de la nota a la que va; hasta 3 líneas
            // Bien estructurado: 1) quién y a quién · 2) la nota a la que va · 3) el mensaje · 4) cuándo, app, recuentos y relés
            Text(whoLine(c, e, withTail = false), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val ref = c.explorer.refEvent(e)
            if (e.kind != 1059) { if (ref != null) Quote(c, ref) else if (Detail.refOf(e) != null) QuotePending(c.explorer.refMissing(e)) }
            val body = bodyOf(c, e)
            if (e.kind == 4 || e.kind == 1059) Text(stringResource(R.string.det_dm_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            else Text(body.ifEmpty { evTitle(ctx, e) }, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val nums = listOfNotNull(st.counts[e.id]?.let { (l, r, _, sats) -> "♥ $l · ⚡ ${"%,d".format(sats)} · ⟲ $r" }, replies?.size?.takeIf { it > 0 }?.let { "↳ $it" }).joinToString(" · ")
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                io.github.oluengo.tansu.ui.common.IconText(listOf(whenApp(e), nums).filter { it.isNotEmpty() }.joinToString(" · "), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Dots(snap, e)
            }
        } else Column(Modifier.weight(1f)) {
            Text(evTitle(ctx, e), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(evMeta(ctx, e, replies?.size), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Dots(snap, e)
        }
        val act = snap.activity
        val spam = replies?.count { c.explorer.maybeSpam(it, follows) } ?: 0
        val holders = snap.holders(e).size
        val reached = snap.relays.count { it in snap.reached }
        when {
            act?.cacheOnly?.contains(e.id) == true -> Badge(stringResource(R.string.act_b_cache), Ts.colors.danger, Ts.colors.danger.copy(alpha = 0.12f))
            spam > 0 -> Badge(stringResource(R.string.act_b_spam, spam.toString()), Ts.colors.lock, Ts.colors.lockSoft)
            holders == 1 && reached > 1 -> Badge(stringResource(R.string.act_b_one), Ts.colors.lock, Ts.colors.lockSoft)
            else -> Unit // TAN-016: solo los puntos (dicen lo mismo que «N/M»)
        }
    }
}

@Composable
internal fun ActFolderScreen(
    c: AppContainer, snap: Snapshot, k: String, f: String, setF: (String) -> Unit, q: String, setQ: (String) -> Unit, searching: Boolean,
    risky: List<Risk.Item>, go: (Route) -> Unit, sel: Selection,
) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    if (ActLoading(c, snap)) return
    val all = snap.activity?.folders?.get(k).orEmpty()
    LaunchedEffect(k, all.size) { if (k == "notes" || k == "articles") c.explorer.loadReplies(all) }
    val list = actList(snap, k, f, q, risky, st.replies)
    LaunchedEffect(list.size, k, f) { val v = list.take(200); c.explorer.loadRefs(v); c.explorer.loadPeople(v.mapNotNull { it.tag("p") }) }
    var lim by rememberSaveable(k, f, q) { mutableStateOf(200) }
    val years = remember(all) { all.map(::year).distinct().sortedDescending() }
    val chips = (if (k == "notes") listOf("all", "posts", "replies", "withreplies") else listOf("all")) + years.map { it.toString() } + "risk"
    PullToRefreshBox(isRefreshing = st.actLoading, onRefresh = { c.explorer.loadActivity(force = true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            if (searching) item {
                OutlinedTextField(
                    value = q, onValueChange = setQ, singleLine = true, enabled = k != "dms",
                    placeholder = { Text(stringResource(if (k == "dms") R.string.act_q_dms else R.string.act_q)) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { ch ->
                        val label = when {
                            ch.length == 4 && ch.all(Char::isDigit) -> ch
                            ch == "risk" -> "⚠ " + stringResource(R.string.act_c_risk)
                            else -> str(ctx, "act_c_$ch")
                        }
                        FilterChip(selected = f == ch, onClick = { setF(ch) }, label = { io.github.oluengo.tansu.ui.common.IconText(label) })
                    }
                }
                if (k == "dms") Text(stringResource(R.string.act_dms_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
                if (k == "other") Text(stringResource(R.string.act_other_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
                if (k == "zaps") ZapTotals(c, sentFirst = true)
            }
            if (list.isEmpty()) item { EmptyNote(stringResource(if (all.isEmpty()) R.string.act_none else R.string.act_none_filter), Modifier.padding(horizontal = 12.dp)) }
            if (k == "other") list.groupBy { it.kind }.toSortedMap().forEach { (kind, l) ->
                item(key = "k:$kind") { Section("kind $kind · ${l.size}") }
                items(l.take(lim), key = { it.id }) { e -> EvRow(c, snap, e, sel) { go(Route.Ev(e.id)) } }
            } else items(list.take(lim), key = { it.id }) { e -> EvRow(c, snap, e, sel) { go(Route.Ev(e.id)) } }
            if (list.size > lim) item { TextButton(onClick = { lim += 200 }) { Text(stringResource(R.string.act_more, list.size - lim)) } }
        }
    }
}

// ---------- Ficha de un evento: Contenido · Relés · Respuestas ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EvScreen(c: AppContainer, account: Account, id: String, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val settings by c.settings.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap = st.snapshot ?: return
    if (snap.activity == null && ActLoading(c, snap)) return
    val e = snap.activity?.events?.get(id) ?: run { EmptyNote(stringResource(R.string.item_gone), Modifier.padding(20.dp)); return }
    val hasReplies = e.kind == 1 || e.kind == 30023
    LaunchedEffect(e.id) { if (hasReplies) { c.explorer.loadReplies(listOf(e)); c.explorer.loadCounts(e) } }
    var tab by rememberSaveable(e.id) { mutableStateOf(0) }
    var copy by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf(false) }
    val replies = st.replies[e.id]
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(pretty(e.toJson().toString()).toByteArray()) } }.isSuccess
            Toast.makeText(ctx, if (ok) R.string.exported else R.string.export_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val labels = listOf(stringResource(R.string.f_content), relaysTabLabel(snap, listOf(e))) +
        if (hasReplies) listOf(stringResource(R.string.f_replies) + (replies?.let { " · ${it.size}" } ?: "")) else emptyList()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 12.dp)) { FichaTabs(tab, labels) { tab = it } }
        when (tab) {
            1 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { RelayCopiesGroup(c, listOf(e), evTitle(ctx, e).take(60)) }
            2 -> RepliesTab(c, account, e)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // TAN-010: autor, a qué va, texto entero, enlace y «Detalles»
                LaunchedEffect(e.id) { c.explorer.loadRefs(listOf(e)); c.explorer.loadPeople(listOf(e.pubkey) + e.tags.filter { it.size > 1 && it[0] == "p" }.map { it[1] }.take(50)) }
                EvHeader(c, snap, e)
                EvDetails(c, e)
                Group {
                    val cacheOnly = snap.activity?.cacheOnly?.contains(e.id) == true
                    Text(fullDate(e.createdAt) + " · " + actFolderLabel(Activity.folderOf(e)) + " · kind ${e.kind}" + if (cacheOnly) " · " + stringResource(R.string.act_b_cache) else "",
                        color = if (cacheOnly) Ts.colors.danger else Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    st.counts[e.id]?.let { (likes, reposts, _, sats) ->
                        io.github.oluengo.tansu.ui.common.IconText("♥ $likes · ⚡ ${"%,d".format(sats)} sats · ⟲ $reposts  (" + stringResource(R.string.act_counts_note) + ")", color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.size(8.dp))
                    SingleChoiceSegmentedButtonRow {
                        listOf(true to R.string.view_visual, false to R.string.view_code).forEachIndexed { i, (v, label) ->
                            SegmentedButton(selected = settings.visual == v, onClick = { scope.launch { c.settings.setVisual(v) } }, shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {}) { Text(stringResource(label), fontSize = 12.sp) }
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    SelectionContainer {
                        if (!settings.visual) Text(pretty(e.toJson().toString()), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.horizontalScroll(rememberScrollState()))
                        else if (e.kind !in setOf(1, 1063, 20, 21, 22)) EvVisual(c, ctx, e)
                    }
                }
                if (snap.activity?.cacheOnly?.contains(e.id) == true) Text(stringResource(R.string.act_cache_body), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (account.canSign) OutlinedButton(onClick = { copy = true }) { Text(stringResource(R.string.act_copy_to)) }
                    OutlinedButton(onClick = { export.launch("nostr-${e.kind}-${e.id.take(12)}.json") }) { Text(stringResource(R.string.export)) }
                    if (account.canSign) OutlinedButton(onClick = { del = true }) { Text(stringResource(R.string.act_delete), color = Ts.colors.danger) }
                }
                if (!account.canSign) Text(stringResource(R.string.act_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    // Copiar a… y Borrar…: la misma hoja que las operaciones en grupo, con este evento
    if (copy || del) OneItemSheet(c, snap, listOf(Explorer.Pick(evKey(e.id), evTitle(ctx, e).take(60), listOf(e))), delete = del, preset = if (del) snap.holders(e).toSet() else null) {
        copy = false; del = false
        if (c.explorer.state.value.snapshot?.activity?.events?.containsKey(e.id) != true) back()
    }
}

@Composable
private fun EvVisual(c: AppContainer, ctx: Context, e: Event) {
    val body = MaterialTheme.typography.bodyLarge
    when (e.kind) {
        4, 1059 -> Text(stringResource(R.string.act_dm_body), color = Ts.colors.muted)
        0 -> { val j = remember(e.id) { runCatching { NostrJson.parseToJsonElement(e.content) }.getOrNull() }; if (j != null) JsonVisual(j) else Text(e.content) }
        3 -> Text(stringResource(R.string.act_t_follows, e.tagValues("p").size.toString()) + "\n" + e.tagValues("p").take(300).joinToString("\n") { Nip19.shortNpub(it) }, style = body)
        10002, 10050 -> Text(e.tags.filter { it.firstOrNull() == "r" || it.firstOrNull() == "relay" }.joinToString("\n") { it.drop(1).joinToString(" ") }, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        5 -> Text(evTitle(ctx, e) + "\n" + e.tags.filter { it.firstOrNull() == "e" || it.firstOrNull() == "a" }.joinToString("\n") { it[1] }, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        30023, 30024 -> Column {
            Text(e.tag("title").orEmpty(), style = MaterialTheme.typography.titleMedium)
            e.tag("summary")?.let { Text(it, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall) }
            Text(e.content, style = body, modifier = Modifier.padding(top = 6.dp))
        }
        // Nombre y npub de a quién va, no solo la npub (Oscar, 29-12-2026)
        9734 -> { val to = e.tag("p")?.let { personLabel(c, it) }
            Text(evTitle(ctx, e) + (to?.let { "\n" + ctx.getString(R.string.act_m_to, it) } ?: "") + if (e.content.isNotEmpty()) "\n\n" + e.content else "", style = body) }
        else -> Text(e.content.ifEmpty { evTitle(ctx, e) }, style = body)
    }
}

// ---------- Respuestas y spam (dentro de la ficha de cada nota) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepliesTab(c: AppContainer, account: Account, e: Event) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val replies = st.replies[e.id]
    var f by rememberSaveable { mutableStateOf("all") }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    if (replies == null) {
        Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(); Text(stringResource(R.string.rep_loading), color = Ts.colors.muted, modifier = Modifier.padding(top = 10.dp)) }
        return
    }
    val follows = remember(st.snapshot) { c.explorer.follows() }
    val muted = remember(st.snapshot, st.listPrivate) { c.explorer.muted() }
    val spam = replies.filter { c.explorer.maybeSpam(it, follows) }
    val mine = replies.filter { it.pubkey in follows }
    val shown = (when (f) { "spam" -> spam; "fol" -> mine; else -> replies }).sortedByDescending { it.createdAt }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to stringResource(R.string.rep_all, replies.size.toString()), "spam" to stringResource(R.string.rep_spam, spam.size.toString()), "fol" to stringResource(R.string.rep_fol, mine.size.toString()))
                    .forEach { (k, l) -> FilterChip(selected = f == k, onClick = { f = k }, label = { Text(l) }) }
            }
            Text(stringResource(R.string.rep_intro), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        }
        if (shown.isEmpty()) item { EmptyNote(stringResource(if (replies.isEmpty()) R.string.rep_none else R.string.act_none_filter), Modifier.padding(12.dp)) }
        items(shown, key = { it.id }) { r ->
            val on = r.pubkey in chosen
            val who = st.repliers[r.pubkey]?.name?.let { "@$it (${Nip19.shortNpub(r.pubkey)})" } ?: Nip19.shortNpub(r.pubkey)
            val canPick = account.canSign && r.pubkey != account.pubkey
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Ts.colors.accentSoft else Color.Transparent)
                    .clickable(enabled = canPick) { chosen = if (on) chosen - r.pubkey else chosen + r.pubkey }.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canPick) Checkbox(checked = on, onCheckedChange = null)
                Column(Modifier.weight(1f)) {
                    Text(r.content.take(280), style = MaterialTheme.typography.bodyMedium)
                    Text("$who · ${ago(ctx, r.createdAt)}", color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                        if (r.pubkey in follows) Badge(stringResource(R.string.rep_b_fol), MaterialTheme.colorScheme.primary, Ts.colors.accentSoft)
                        if (r.pubkey in muted) Badge(stringResource(R.string.rep_b_muted))
                        c.explorer.hints(r).forEach { (h, n) ->
                            val label = when (h) {
                                Spam.Hint.NO_PROFILE -> stringResource(R.string.rep_h_noprof)
                                Spam.Hint.NEW_ACCOUNT -> stringResource(R.string.rep_h_new)
                                Spam.Hint.SAME_TEXT -> stringResource(R.string.rep_h_same, n.toString())
                                Spam.Hint.LINKS -> stringResource(R.string.rep_h_link)
                            }
                            Badge(label, Ts.colors.lock, Ts.colors.lockSoft)
                        }
                    }
                }
            }
        }
        if (account.canSign && chosen.isNotEmpty()) item {
            Button(onClick = { ask = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.rep_is_spam, chosen.size.toString())) }
        }
        if (!account.canSign) item { Text(stringResource(R.string.act_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp)) }
    }
    if (ask) {
        var mute by remember { mutableStateOf(true) }
        var report by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(ctx.resources.getQuantityString(R.plurals.spam_title, chosen.size, chosen.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.clickable { mute = !mute }, verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = mute, onCheckedChange = { mute = it }); Text(stringResource(R.string.spam_mute)) }
                    Row(Modifier.clickable { report = !report }, verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = report, onCheckedChange = { report = it }); Text(stringResource(R.string.spam_report)) }
                    Text(stringResource(R.string.spam_report_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.spam_cant_delete), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.spam_not_kiroku), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = mute || report, onClick = {
                    ask = false; busy = true
                    val pks = chosen.toList(); val rs = replies.filter { it.pubkey in chosen }
                    scope.launch {
                        c.explorer.spam(pks, rs, mute, report)
                            .onSuccess {
                                val msg = if (report) (if (mute) R.string.spam_done_both else R.string.spam_done_report) else R.string.spam_done_mute
                                Toast.makeText(ctx, ctx.getString(msg, pks.size.toString()), Toast.LENGTH_SHORT).show(); chosen = emptySet()
                            }
                            .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                        busy = false
                    }
                }) { Text(stringResource(R.string.spam_done)) }
            },
            dismissButton = { TextButton(onClick = { ask = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (busy) BusyDialog(c)
}

// ---------- Herramientas ----------

@Composable
internal fun ToolsScreen(c: AppContainer, snap: Snapshot, riskCount: Int, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val canSign = acc.current?.canSign == true
    var age by remember { mutableStateOf(false) }
    var resend by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf<Jsonl.Read?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<List<String>?>(null) }
    fun fail(t: Throwable) = Toast.makeText(ctx, errorText(ctx, t), Toast.LENGTH_LONG).show()
    val exportAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
        if (uri != null) {
            val text = c.explorer.exportAll(); val n = text.lines().count { it.isNotBlank() }
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }.isSuccess
            Toast.makeText(ctx, if (ok) ctx.resources.getQuantityString(R.plurals.act_exported, n, n) else ctx.getString(R.string.export_failed), Toast.LENGTH_SHORT).show()
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            val r = text?.let(c.explorer::readImport)
            if (r == null || r.events.isEmpty()) Toast.makeText(ctx, R.string.imp_none, Toast.LENGTH_LONG).show() else imported = r
        }
    }
    @Composable
    fun ToolRow(glyph: String, title: String, sub: String?, warn: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (warn) Ts.colors.lockSoft else Color.Transparent).clickable(onClick = onClick).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(if (warn) Ts.colors.lockSoft else Ts.colors.accentSoft), contentAlignment = Alignment.Center) { io.github.oluengo.tansu.ui.common.Glyph(glyph, if (warn) Ts.colors.lock else MaterialTheme.colorScheme.primary) }
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                sub?.let { Text(it, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Ts.colors.muted)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
        if (st.actLoading) Text(stringResource(R.string.act_loading), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        ToolRow("⚠", stringResource(R.string.tl_risk, riskCount.toString()), stringResource(R.string.tl_risk_sub), warn = riskCount > 0) { go(Route.Risk) }
        SusToolRow(c) { go(Route.Sus) }
        Section(stringResource(R.string.tl_copy))
        ToolRow("⇩", stringResource(R.string.tl_export), stringResource(R.string.tl_export_sub)) {
            exportAll.launch("tansu-${Nip19.shortNpub(snap.pubkey).replace("…", "-")}-${java.time.LocalDate.now()}.jsonl")
        }
        if (canSign) ToolRow("⇧", stringResource(R.string.tl_import), stringResource(R.string.tl_import_sub)) { importFile.launch(arrayOf("*/*")) }
        Section(stringResource(R.string.tl_clean))
        if (canSign) {
            ToolRow("⌛", stringResource(R.string.tl_age), stringResource(R.string.tl_age_sub)) { age = true }
            ToolRow("⌫", stringResource(R.string.tl_resend), stringResource(R.string.tl_resend_sub)) { resend = true }
        }
        ToolRow("🗑", stringResource(R.string.trash), ctx.resources.getQuantityString(R.plurals.trash_count, c.explorer.trash.all().size, c.explorer.trash.all().size)) { go(Route.Trash) }
        if (!canSign) Text(stringResource(R.string.act_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
    }

    if (age) AgeDialog(snap, onDismiss = { age = false }) { k, cut -> age = false; c.explorer.preselect = snap.activity?.folders?.get(k).orEmpty().filter { it.createdAt < cut }.map { evKey(it.id) }.toSet(); go(Route.ActFolder(k)) }

    if (resend) {
        val (dels, miss, partial) = remember(st.snapshot) { c.explorer.resendPlan() }
        val n = miss.values.sum()
        AlertDialog(
            onDismissRequest = { resend = false },
            title = { Text(stringResource(R.string.tl_resend)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ctx.resources.getQuantityString(R.plurals.resend_body, dels.size, dels.size))
                    if (partial > 0) Text(ctx.resources.getQuantityString(R.plurals.resend_partial, partial, partial), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    miss.forEach { (r, k) -> Text((if (k > 0) "⇪ " else "✓ ") + stringResource(R.string.resend_relay, short(r), k.toString()), style = MaterialTheme.typography.bodySmall) }
                    Text(stringResource(R.string.resend_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = n > 0, onClick = {
                    resend = false; busy = true
                    scope.launch {
                        c.explorer.resendDeletions().onSuccess { out -> result = out.map { o -> (if (o.failed > 0) "⚠ " else "✓ ") + ctx.getString(R.string.g_r_copied, short(o.relay), o.done) + if (o.failed > 0) " · " + ctx.getString(R.string.g_r_failed, o.failed) else "" } }.onFailure(::fail)
                        busy = false
                    }
                }) { Text(ctx.resources.getQuantityString(R.plurals.resend_go, n, n)) }
            },
            dismissButton = { TextButton(onClick = { resend = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    imported?.let { r ->
        ImportSheet(c, snap, r, onClose = { imported = null }) { relays ->
            imported = null; busy = true
            scope.launch {
                c.explorer.upload(relays, r.events).onSuccess { per -> result = per.map { (rel, k) -> (if (k < r.events.size) "⚠ " else "✓ ") + ctx.getString(R.string.imp_r, short(rel), k.toString(), r.events.size.toString()) } }.onFailure(::fail)
                busy = false
            }
        }
    }

    result?.let { lines ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(stringResource(R.string.g_result)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { lines.forEach { io.github.oluengo.tansu.ui.common.IconText(it) } } },
            confirmButton = { TextButton(onClick = { result = null }) { Text(stringResource(R.string.g_done)) } },
        )
    }
    if (busy) BusyDialog(c)
}

@Composable
private fun AgeDialog(snap: Snapshot, onDismiss: () -> Unit, onPick: (String, Long) -> Unit) {
    val ctx = LocalContext.current
    var k by remember { mutableStateOf("notes") }
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(java.time.LocalDate.now().minusYears(1).toString()) }
    val date = runCatching { java.time.LocalDate.parse(text.trim()) }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tl_age)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.tl_age_sub), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                Box {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.age_type) + ": " + str(ctx, "act_f_$k") + " (${snap.activity?.folders?.get(k)?.size ?: 0})") }
                    androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        Activity.FOLDERS.forEach { f ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text(str(ctx, "act_f_" + f.key) + " (${snap.activity?.folders?.get(f.key)?.size ?: 0})") }, onClick = { k = f.key; open = false })
                        }
                    }
                }
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, isError = date == null, label = { Text(stringResource(R.string.age_before)) }, placeholder = { Text("2025-12-31") })
                Text(stringResource(R.string.act_sel_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = date != null, onClick = { date?.let { onPick(k, it.atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()) } }) { Text(stringResource(R.string.act_sel_choose)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Volver a subir desde un archivo: qué hay (solo lo de esta cuenta) y a qué relays. */
@Composable
private fun ImportSheet(c: AppContainer, snap: Snapshot, r: Jsonl.Read, onClose: () -> Unit, onGo: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val s by c.settings.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val relays = (snap.relays + (s.appRelays ?: RelayPool.BUILTIN)).distinct()
    var chosen by remember { mutableStateOf(snap.relays.filter { it in snap.reached }.toSet()) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(stringResource(R.string.tl_import), style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(
                    ctx.resources.getQuantityString(R.plurals.imp_found, r.events.size, r.events.size),
                    r.other.takeIf { it > 0 }?.let { ctx.resources.getQuantityString(R.plurals.imp_other, it, it) },
                    r.bad.takeIf { it > 0 }?.let { ctx.resources.getQuantityString(R.plurals.imp_bad, it, it) },
                ).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp),
            )
            Text(r.events.groupingBy { Activity.folderOf(it) }.eachCount().entries.joinToString(" · ") { (k, n) -> str(ctx, "act_f_$k") + " · $n" }, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            Section(stringResource(R.string.imp_where))
            relays.forEach { rel ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { chosen = if (rel in chosen) chosen - rel else chosen + rel }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rel in chosen, onCheckedChange = null, modifier = Modifier.padding(10.dp))
                    Text(short(rel), fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Stars(c.explorer.rating(rel)?.stars)
                }
            }
            Text(stringResource(R.string.imp_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            HorizontalDivider()
            Button(enabled = chosen.isNotEmpty(), onClick = { onGo(relays.filter { it in chosen }) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)) {
                Text(stringResource(R.string.imp_go, r.events.size.toString(), ctx.resources.getQuantityString(R.plurals.g_relays, chosen.size, chosen.size)))
            }
        }
    }
}
