package io.github.oluengo.tansu.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Account
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.data.Leak
import io.github.oluengo.tansu.data.Suspicious
import io.github.oluengo.tansu.ui.common.Group
import io.github.oluengo.tansu.ui.common.accountName
import io.github.oluengo.tansu.ui.common.ago
import io.github.oluengo.tansu.ui.common.errorText
import io.github.oluengo.tansu.ui.common.fullDate
import io.github.oluengo.tansu.ui.theme.Ts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------- ¿Clave filtrada? (TAN-007) ----------

private fun dateMs(ms: Long) = fullDate(ms / 1000)

@Composable
private fun BigMark(ok: Boolean) {
    val c = if (ok) Color(0xFF2E8A5A) else Ts.colors.danger
    Box(Modifier.padding(top = 18.dp, bottom = 6.dp).size(72.dp).clip(CircleShape).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        if (ok) Text("✓", color = c, fontSize = 36.sp) else io.github.oluengo.tansu.ui.common.Glyph("⚠", c, 40.dp)
    }
}

@Composable
private fun Bullets(lines: List<String>, numbered: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
        lines.forEachIndexed { i, l ->
            Row { Text(if (numbered) "${i + 1}." else "•", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium); Text(l, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun WhatToDo() {
    Group {
        Text(stringResource(R.string.todo_title), fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.todo_key), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        Bullets(listOf(R.string.todo_new, R.string.todo_warn, R.string.todo_move, R.string.todo_stop).map { stringResource(it) }, numbered = true)
    }
}

@Composable
private fun categoryLabel(c: String): String = when (Leak.categoryKey(c)) {
    "profile" -> stringResource(R.string.leak_c_profile)
    "note" -> stringResource(R.string.leak_c_note)
    "bot" -> stringResource(R.string.leak_c_bot)
    "dm" -> stringResource(R.string.leak_c_dm)
    "tag" -> stringResource(R.string.leak_c_tag)
    else -> c
}

@Composable
internal fun LeakScreen(c: AppContainer, account: Account, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(account.pubkey) { c.explorer.leakOpen() }
    val l = st.leak?.takeIf { it.pubkey == account.pubkey } ?: Explorer.LeakState(account.pubkey, Explorer.LeakPhase.INTRO)
    val name = accountName(account, c.profiles.state.collectAsStateWithLifecycle().value[account.pubkey])
    var showEvents by remember { mutableStateOf(false) }
    if (!account.canSign) { Text(stringResource(R.string.act_readonly), color = Ts.colors.muted, modifier = Modifier.padding(20.dp)); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (l.phase) {
            Explorer.LeakPhase.INTRO -> {
                LaunchedEffect(l.error) { l.error?.let { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() } }
                Group(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.leak_before), fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.leak_intro, name), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    Bullets(listOf(stringResource(R.string.leak_n_public, name), stringResource(R.string.leak_n_known), stringResource(R.string.leak_n_third), stringResource(R.string.leak_n_nsec), stringResource(R.string.leak_n_relays)))
                }
                c.explorer.lastLeak(account.pubkey)?.let { (at, leaked) ->
                    Text(stringResource(R.string.leak_last, dateMs(at), stringResource(if (leaked) R.string.leak_last_leaked else R.string.leak_last_safe)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = back) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = { c.explorer.leakCheck() }) { Text(stringResource(R.string.leak_go)) }
                }
            }
            Explorer.LeakPhase.SIGN -> Waiting(stringResource(R.string.leak_signing), null)
            Explorer.LeakPhase.WAIT -> {
                var secs by remember { mutableIntStateOf(0) }
                LaunchedEffect(l.t0) { while (true) { secs = ((System.currentTimeMillis() - l.t0) / 1000).toInt().coerceAtMost(Leak.TIMEOUT_S.toInt()); delay(1000) } }
                Waiting(stringResource(R.string.leak_wait), stringResource(R.string.leak_wait_s, secs.toString(), Leak.TIMEOUT_S.toString()))
                Text(stringResource(R.string.leak_wait_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Explorer.LeakPhase.TIMEOUT -> {
                Group(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.leak_noresp), fontWeight = FontWeight.SemiBold, color = Ts.colors.danger)
                    Text(stringResource(R.string.leak_noresp_body, Leak.TIMEOUT_S.toString()), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    l.error?.let { Text(errorText(ctx, it), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = back) { Text(stringResource(R.string.close)) }
                    Button(onClick = { c.explorer.leakCheck() }) { Text(stringResource(R.string.retry)) }
                }
            }
            Explorer.LeakPhase.SAFE -> {
                BigMark(true)
                Text(stringResource(R.string.leak_safe), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.leak_safe_body, name), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Text(stringResource(R.string.leak_safe_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                Text(stringResource(R.string.leak_when, dateMs(l.at)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Explorer.LeakPhase.LEAKED -> {
                val r = l.result!!
                BigMark(false)
                Text(stringResource(R.string.leak_leaked), style = MaterialTheme.typography.titleMedium)
                Group(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.leak_found), style = MaterialTheme.typography.bodyMedium)
                    Bullets(r.categories.ifEmpty { listOf("?") }.map { categoryLabel(it) })
                    if (r.events.isNotEmpty()) Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).clickable { showEvents = true }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(pluralStringResource(R.plurals.leak_see, r.events.size, r.events.size), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Ts.colors.muted)
                    }
                }
                WhatToDo()
                Text(stringResource(R.string.leak_when, dateMs(l.at)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (showEvents) {
        val evs = l.result?.events.orEmpty()
        AlertDialog(
            onDismissRequest = { showEvents = false },
            title = { Text(pluralStringResource(R.plurals.leak_see, evs.size, evs.size)) },
            text = {
                SelectionContainer {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        evs.forEach { e -> Text(pretty(e.toJson().toString()), fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showEvents = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun Waiting(title: String, sub: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator()
        Text(title)
        sub?.let { Text(it, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall) }
    }
}

// ---------- Actividad que quizá no es tuya (TAN-007) ----------

private fun susIcon(k: Suspicious.Kind) = when (k) {
    Suspicious.Kind.APP -> "?"; Suspicious.Kind.PROFILE -> "◉"; Suspicious.Kind.FOLLOWS -> "☰"
    Suspicious.Kind.RELAYS -> "◎"; Suspicious.Kind.DELETIONS -> "⌫"; Suspicious.Kind.ZAPS -> "⚡"
}

@Composable
internal fun susTitle(n: Suspicious.Notice): String = when (n.kind) {
    Suspicious.Kind.APP -> stringResource(R.string.sus_app, n.app.orEmpty())
    Suspicious.Kind.PROFILE -> stringResource(R.string.sus_profile)
    Suspicious.Kind.FOLLOWS -> {
        val b = n.before; val a = n.after ?: 0
        if (b != null && b != a) stringResource(R.string.sus_follows_d, (if (a > b) "+" else "−") + kotlin.math.abs(a - b)) else stringResource(R.string.sus_follows)
    }
    Suspicious.Kind.RELAYS -> stringResource(R.string.sus_relays)
    Suspicious.Kind.DELETIONS -> pluralStringResource(R.plurals.sus_deletions, n.events.size, n.events.size)
    Suspicious.Kind.ZAPS -> pluralStringResource(R.plurals.sus_zaps, n.events.size, n.events.size)
}

@Composable
private fun profileField(f: String): String = when (f) {
    "name" -> stringResource(R.string.pf_name); "display_name" -> stringResource(R.string.pf_display_name)
    "picture" -> stringResource(R.string.pf_picture); "banner" -> stringResource(R.string.pf_banner)
    "about" -> stringResource(R.string.pf_about); "nip05" -> stringResource(R.string.pf_nip05)
    "lud16" -> stringResource(R.string.pf_lud16); "website" -> stringResource(R.string.pf_website)
    else -> f
}

@Composable
private fun susMeta(n: Suspicious.Notice): String {
    val ctx = LocalContext.current
    val whenS = ago(ctx, n.events.first().createdAt)
    return when (n.kind) {
        Suspicious.Kind.APP -> pluralStringResource(R.plurals.sus_events, n.events.size, n.events.size) + " · " + whenS
        Suspicious.Kind.PROFILE -> whenS + if (n.fields.isNotEmpty()) " · " + n.fields.map { profileField(it) }.joinToString(", ") else ""
        Suspicious.Kind.FOLLOWS, Suspicious.Kind.RELAYS -> whenS + if (n.before != null && n.before != n.after) " · ${n.before} → ${n.after}" else " · ${n.after}"
        Suspicious.Kind.ZAPS -> stringResource(R.string.sus_recent) + " · " + "%,d".format(n.sats) + " sats"
        Suspicious.Kind.DELETIONS -> stringResource(R.string.sus_recent) + " · " + whenS
    }
}

/** Fila de Herramientas: «Actividad que quizá no es tuya · N». */
@Composable
internal fun SusToolRow(c: AppContainer, onClick: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    LaunchedEffect(st.snapshot?.activity != null, st.pubkey) { if (st.snapshot?.activity != null) c.explorer.loadMyApps() }
    val ns = remember(st.snapshot, st.myApps, st.susTick) { c.explorer.notices() }
    val my = st.pubkey?.let { st.myApps[it] }
    val ask = my != null && !my.loading && my.apps == null && c.accounts.current?.canSign == true && remember(st.snapshot) { c.explorer.appsUsed() }.isNotEmpty()
    val na = ns.count { it.kind == Suspicious.Kind.APP }
    val sub = when {
        ns.isNotEmpty() -> listOfNotNull(
            na.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.sus_sub_apps, it, it) },
            (ns.size - na).takeIf { it > 0 }?.let { pluralStringResource(R.plurals.sus_sub_changes, it, it) },
        ).joinToString(" · ")
        ask -> stringResource(R.string.myapps_ask)
        else -> stringResource(R.string.sus_sub_none)
    }
    ToolLine("?", stringResource(R.string.tl_sus, ns.size.toString()), sub, warn = ns.isNotEmpty() || ask, onClick = onClick)
}

@Composable
internal fun ToolLine(glyph: String, title: String, sub: String?, warn: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (warn) Ts.colors.lockSoft else Color.Transparent).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(if (warn) Ts.colors.lockSoft else Ts.colors.accentSoft), contentAlignment = Alignment.Center) { Text(glyph, color = if (warn) Ts.colors.lock else MaterialTheme.colorScheme.primary, fontSize = 18.sp) }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            sub?.let { Text(it, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Ts.colors.muted)
    }
}

@Composable
internal fun SusScreen(c: AppContainer, account: Account, go: (Route) -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(st.snapshot?.activity != null) { if (st.snapshot?.activity != null) c.explorer.loadMyApps() else c.explorer.loadActivity() }
    val my = st.myApps[account.pubkey]
    if (st.snapshot?.activity == null || my == null || my.loading) { Waiting(stringResource(R.string.act_loading), null); return }
    val ns = remember(st.snapshot, st.myApps, st.susTick) { c.explorer.notices() }
    val apps = remember(st.snapshot) { c.explorer.appsUsed() }
    var picked by remember { mutableStateOf<Suspicious.Notice?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.sus_intro), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp)) }
        if (my.apps == null && apps.isNotEmpty()) item {
            if (account.canSign) ToolLine("?", stringResource(R.string.myapps_ask), pluralStringResource(R.plurals.myapps_ask_sub, apps.size, apps.size), warn = true) { go(Route.MyApps) }
            else Text(stringResource(R.string.myapps_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp))
        }
        if (ns.isEmpty()) item { Text(stringResource(R.string.sus_none), color = Ts.colors.muted, modifier = Modifier.padding(8.dp)) }
        items(ns, key = { it.key }) { n ->
            Group(padding = 6.dp) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { if (n.events.size == 1) go(Route.Ev(n.events.first().id)) else picked = n }.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(Ts.colors.lockSoft), contentAlignment = Alignment.Center) { io.github.oluengo.tansu.ui.common.Glyph(susIcon(n.kind), Ts.colors.lock) }
                    Column(Modifier.weight(1f)) {
                        Text(susTitle(n), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(susMeta(n), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Ts.colors.muted)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { scope.launch { c.explorer.dismiss(n).onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() } } }) { Text(stringResource(R.string.sus_mine)) }
                    TextButton(onClick = { go(Route.NotMine(n.key)) }) { Text(stringResource(R.string.sus_notmine), color = Ts.colors.danger) }
                }
            }
        }
        if (my.apps != null && account.canSign) item { TextButton(onClick = { go(Route.MyApps) }) { Text(stringResource(R.string.myapps_edit)) } }
    }
    picked?.let { n ->
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(susTitle(n)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    n.events.take(100).forEach { e ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { picked = null; go(Route.Ev(e.id)) }.padding(vertical = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(evTitle(ctx, e), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(ago(ctx, e.createdAt), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picked = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
internal fun MyAppsScreen(c: AppContainer, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val apps = remember(st.snapshot) { c.explorer.appsUsed() }
    var picked by remember { mutableStateOf(st.pubkey?.let { st.myApps[it]?.apps }.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.myapps_intro), style = MaterialTheme.typography.bodyMedium)
        Group(padding = 4.dp) {
            if (apps.isEmpty()) Text(stringResource(R.string.myapps_empty), color = Ts.colors.muted, modifier = Modifier.padding(10.dp))
            apps.forEach { a ->
                val on = a.name in picked
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { picked = if (on) picked - a.name else picked + a.name }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontWeight = FontWeight.Medium)
                        Text(pluralStringResource(R.plurals.sus_events, a.n, a.n) + " · " + ago(ctx, a.last), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Text(stringResource(R.string.myapps_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true
            scope.launch {
                c.explorer.saveMyApps(picked)
                    .onSuccess { Toast.makeText(ctx, R.string.myapps_saved, Toast.LENGTH_SHORT).show(); back() }
                    .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                busy = false
            }
        }) { Text(stringResource(R.string.myapps_save)) }
    }
    if (busy) BusyDialog(c)
}

@Composable
internal fun NotMineScreen(c: AppContainer, account: Account, key: String, go: (Route) -> Unit, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val n = remember(st.snapshot, st.myApps, st.susTick) { c.explorer.notices().firstOrNull { it.key == key } }
    val name = accountName(account, c.profiles.state.collectAsStateWithLifecycle().value[account.pubkey])
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BigMark(false)
        Text(stringResource(R.string.notmine_title), style = MaterialTheme.typography.titleMedium)
        n?.app?.let { Text(stringResource(R.string.notmine_app, name, it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        Group(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.todo_title), fontWeight = FontWeight.SemiBold)
            Bullets(listOf(R.string.notmine_check, R.string.notmine_revoke, R.string.notmine_else).map { stringResource(it) }, numbered = true)
        }
        Spacer(Modifier.size(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            OutlinedButton(onClick = back) { Text(stringResource(R.string.close)) }
            if (account.canSign) Button(onClick = { go(Route.Leak) }) { Text(stringResource(R.string.notmine_go)) }
        }
    }
}
