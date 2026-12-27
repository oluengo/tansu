@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.oluengo.tansu.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Build
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Account
import io.github.oluengo.tansu.data.Encoding
import io.github.oluengo.tansu.data.Entry
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.data.Lists
import io.github.oluengo.tansu.data.RelayCopy
import io.github.oluengo.tansu.data.Risk
import io.github.oluengo.tansu.data.Snapshot
import io.github.oluengo.tansu.data.Vault
import io.github.oluengo.tansu.data.detectEncoding
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.nostr.NostrJson
import io.github.oluengo.tansu.ui.common.AppLogo
import io.github.oluengo.tansu.ui.common.Avatar
import io.github.oluengo.tansu.ui.common.Badge
import io.github.oluengo.tansu.ui.common.EmptyNote
import io.github.oluengo.tansu.ui.common.Group
import io.github.oluengo.tansu.ui.common.InfoRow
import io.github.oluengo.tansu.ui.common.accountName
import io.github.oluengo.tansu.ui.common.ago
import io.github.oluengo.tansu.ui.common.appName
import io.github.oluengo.tansu.ui.common.errorText
import io.github.oluengo.tansu.ui.common.fullDate
import io.github.oluengo.tansu.ui.common.size
import io.github.oluengo.tansu.ui.theme.Ts
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val Pretty = Json { prettyPrint = true }

internal fun pretty(text: String): String =
    runCatching { Pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), NostrJson.parseToJsonElement(text)) }.getOrDefault(text)

@Composable
fun ExplorerScreen(
    c: AppContainer, route: Route, go: (Route) -> Unit, back: () -> Unit,
    onAccounts: () -> Unit, onSettings: () -> Unit,
    openIn: (String, Route) -> Unit = { _, r -> go(r) },
    tab: Route = Route.Home, root: Boolean = route == Route.Home, onTab: (Route) -> Unit = {},
) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val account = acc.current ?: return
    val ctx = LocalContext.current
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selKeys by rememberSaveable { mutableStateOf(listOf<String>()) }
    LaunchedEffect(account.pubkey) { selecting = false; selKeys = emptyList() }
    val sel = Selection(selecting, selKeys.toSet()) { on, k -> selecting = on; selKeys = k.toList() }
    val selRoute = route == Route.Home || route is Route.Folder || route == Route.Lists || route == Route.Risk || route is Route.ActFolder
    androidx.activity.compose.BackHandler(enabled = selecting && root) { sel.exit() }
    // Carpeta de actividad: filtro, búsqueda en el texto (TAN-006)
    var actF by rememberSaveable(route) { mutableStateOf("all") }
    var actQ by rememberSaveable(route) { mutableStateOf("") }
    var actSearch by rememberSaveable(route) { mutableStateOf(false) }
    var peopleMenu by remember(route) { mutableStateOf(false) }
    // La actividad se lee al entrar en Actividad, Relés o Herramientas (no al abrir Tansu)
    LaunchedEffect(tab, st.snapshot != null, account.pubkey) { if (tab != Route.Home && st.snapshot != null) c.explorer.loadActivity() }
    LaunchedEffect(route) { if (route is Route.ActFolder) c.explorer.preselect?.let { sel.replace(it); c.explorer.preselect = null } }
    val risky = remember(st.snapshot, st.statsTick) { if (st.snapshot == null) emptyList() else c.explorer.risk { listTitle(it, ctx) } }

    Column(Modifier.fillMaxSize()) {
        val snap = st.snapshot
        if (selecting && selRoute && snap != null) SelectionTopBar(sel, when (route) {
            is Route.Folder -> snap.entries.filter { it.app == route.app }.map { entryKey(it.d) }
            Route.Lists -> snap.lists.map { listKey(it.address) }
            Route.Risk -> risky.map { it.key }
            is Route.ActFolder -> actList(snap, route.k, actF, actQ, risky).map { evKey(it.id) }
            else -> null
        }, onBack = if (root) null else back)
        else TopBar(
            route, account, profiles[account.pubkey], st.snapshot, back, onAccounts, onSettings, root = root,
            onLeak = { go(Route.Leak) }, onRemove = { c.removeAccount(account.pubkey) }, onPeople = { go(Route.People("follows")) },
            titleOverride = when (route) {
                is Route.Person -> personName(c, route.pk)
                is Route.People -> stringResource(if (route.k == "follows") R.string.pp_follows else R.string.pp_followers) + " · " + (if (route.k == "followers") "≈ " else "") + "%,d".format(peopleOf(c, route.k).size)
                else -> null
            },
            onSelect = if (selRoute && snap != null && (!root || route == Route.Home)) ({ sel.start(emptyList()) }) else null,
            onMore = if (route is Route.People) ({ peopleMenu = true }) else null,
            onSearch = if (route is Route.ActFolder || route is Route.People) ({ actSearch = !actSearch; if (!actSearch) actQ = "" }) else if (root && route != Route.Tools && route != Route.Relays) ({ go(Route.Search("")) }) else null,
        )
        Box(Modifier.weight(1f)) {
        when {
            snap == null && st.load is Explorer.Load.Failed -> Failed { c.explorer.refresh() }
            snap == null -> Loading()
            else -> when (route) {
                Route.Home -> Home(c, snap, st.refreshing, go, sel)
                is Route.Folder -> Folder(c, snap, route.app, st.refreshing, go, sel)
                Route.Lists -> ListsFolder(c, snap, st.refreshing, go, sel)
                is Route.Item -> snap.entries.firstOrNull { it.d == route.d }?.let { ItemScreen(c, account, it, go, back) } ?: Gone()
                is Route.Edit -> snap.entries.firstOrNull { it.d == route.d }?.let { EditScreen(c, it, back) } ?: Gone()
                is Route.ListItem -> snap.lists.firstOrNull { it.address == route.address }?.let { ListScreen(c, account, it) } ?: Gone()
                Route.Relays -> RelaysScreen(c, snap, st.refreshing)
                Route.Risk -> RiskScreen(c, snap, st.refreshing, go, sel)
                is Route.Search -> SearchScreen(c, route.q, openIn)
                Route.Activity -> ActivityScreen(c, snap, go)
                is Route.ActFolder -> ActFolderScreen(c, snap, route.k, actF, { actF = it }, actQ, { actQ = it }, actSearch, risky, go, sel)
                is Route.Ev -> EvScreen(c, account, route.id, back)
                is Route.People -> PeopleScreen(c, snap, route.k, actF, { actF = it }, actQ, { actQ = it }, actSearch, go, peopleMenu, { peopleMenu = it })
                Route.FVersions -> FVersionsScreen(c, snap, go)
                Route.ZapsIn -> ZapsInScreen(c, snap, go)
                is Route.FVersion -> FVersionScreen(c, snap, route.id, back)
                is Route.Person -> PersonScreen(c, snap, route.pk, go)
                is Route.PAct -> PActScreen(c, snap, route.pk, go)
                Route.Tools -> ToolsScreen(c, snap, risky.size, go)
                Route.Leak -> LeakScreen(c, account, back)
                Route.Sus -> SusScreen(c, account, go)
                Route.MyApps -> MyAppsScreen(c, back)
                is Route.NotMine -> NotMineScreen(c, account, route.key, go, back)
                Route.Trash -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    io.github.oluengo.tansu.ui.settings.TrashSection(c)
                }
                Route.Settings -> Unit
            }
        }
        }
        if (selecting && selRoute && snap != null) GroupActionBar(c, account, snap, sel, folder = (route as? Route.ActFolder)?.let { actList(snap, it.k, actF, actQ, risky) })
        else {
            val sus = remember(st.snapshot, st.myApps, st.susTick) { c.explorer.notices().isNotEmpty() }
            TabBar(tab, risky.isNotEmpty() || sus, onTab)
        }
    }
}

/** Abajo, siempre: Datos · Actividad · Relés · Herramientas (punto si hay algo en riesgo). */
@Composable
private fun TabBar(tab: Route, dot: Boolean, onTab: (Route) -> Unit) {
    androidx.compose.material3.NavigationBar {
        listOf(
            Triple(Route.Home, Icons.Outlined.Folder, R.string.tab_data),
            Triple(Route.Activity, Icons.Outlined.Description, R.string.tab_activity),
            Triple(Route.Relays, Icons.Outlined.Hub, R.string.tab_relays),
            Triple(Route.Tools, Icons.Outlined.Build, R.string.tab_tools),
        ).forEach { (r, icon, label) ->
            NavigationBarItem(
                selected = tab == r, onClick = { onTab(r) }, label = { Text(stringResource(label)) },
                icon = {
                    androidx.compose.material3.BadgedBox(badge = { if (r == Route.Tools && dot) androidx.compose.material3.Badge(containerColor = Ts.colors.lock) }) { Icon(icon, null) }
                },
            )
        }
    }
}

// ---------- Cabecera ----------

@Composable
private fun TopBar(
    route: Route, account: Account, profile: io.github.oluengo.tansu.data.Profile?, snap: Snapshot?,
    back: () -> Unit, onAccounts: () -> Unit, onSettings: () -> Unit, root: Boolean = route == Route.Home,
    onSelect: (() -> Unit)? = null, onSearch: (() -> Unit)? = null, onMore: (() -> Unit)? = null,
    onLeak: () -> Unit = {}, onRemove: () -> Unit = {}, onPeople: () -> Unit = {}, titleOverride: String? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (root) 12.dp else 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (root) {
            // Arriba, siempre: la cuenta (tocar para cambiar), buscar en todo y ⋮ (ajustes)
            // El nombre ocupa lo que sobra (sin dejar hueco al final): los iconos quedan pegados a la derecha
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onAccounts).padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Avatar(account, profile, 30.dp)
                    Text(accountName(account, profile) + " ▾", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
            Text(titleOverride ?: title(route, snap), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (onSearch != null) IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, stringResource(if (route is Route.ActFolder) R.string.act_q else R.string.sa_title)) }
        if (onSelect != null) IconButton(onClick = onSelect) { Icon(Icons.Outlined.Checklist, stringResource(R.string.sel_start)) }
        if (onMore != null) IconButton(onClick = onMore, modifier = Modifier.testTag("pp_more")) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.pp_menu_more)) }
        // ⋮: la cuenta (cambiar, ¿clave filtrada?, quitar) y Ajustes (TAN-007, como en la demo)
        if (root) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.settings)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Avatar(account, profile, 32.dp)
                    Column {
                        Text(accountName(account, profile), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(io.github.oluengo.tansu.nostr.Nip19.shortNpub(account.pubkey), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.acc_switch)) }, onClick = { menu = false; onAccounts() })
                DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.Person, null, tint = Ts.colors.muted) }, text = { Text(stringResource(R.string.pp_menu)) }, onClick = { menu = false; onPeople() })
                if (account.canSign) DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.Key, null, tint = Ts.colors.muted) }, text = { Text(stringResource(R.string.leak_menu)) }, onClick = { menu = false; onLeak() })
                DropdownMenuItem(text = { Text(stringResource(R.string.acc_remove), color = Ts.colors.danger) }, onClick = { menu = false; removing = true })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.settings)) }, onClick = { menu = false; onSettings() })
            }
        }
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text(stringResource(R.string.remove_account_title, accountName(account, profile))) },
        text = { Text(stringResource(R.string.remove_account_body)) },
        confirmButton = { TextButton(onClick = { removing = false; onRemove() }) { Text(stringResource(R.string.remove), color = Ts.colors.danger) } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun title(route: Route, snap: Snapshot?): String = when (route) {
    is Route.Folder -> appName(route.app)
    Route.Lists -> stringResource(R.string.folder_lists)
    is Route.Item -> snap?.entries?.firstOrNull { it.d == route.d }?.name ?: route.d
    is Route.Edit -> stringResource(R.string.edit)
    Route.Relays -> stringResource(R.string.tab_relays)
    Route.Activity -> stringResource(R.string.tab_activity)
    Route.Tools -> stringResource(R.string.tab_tools)
    Route.Trash -> stringResource(R.string.trash)
    Route.Leak -> stringResource(R.string.leak_title)
    Route.Sus -> stringResource(R.string.sus_title)
    Route.MyApps -> stringResource(R.string.myapps_title)
    is Route.NotMine -> stringResource(R.string.sus_notmine)
    is Route.ActFolder -> actFolderLabel(route.k)
    is Route.People -> stringResource(if (route.k == "follows") R.string.pp_follows else R.string.pp_followers)
    is Route.PAct -> stringResource(R.string.pp_with_you)
    Route.FVersions -> stringResource(R.string.fv_title)
    Route.ZapsIn -> stringResource(R.string.zi_title)
    is Route.FVersion -> stringResource(if (route.id == "file") R.string.fv_file else R.string.fv_title)
    is Route.Ev -> snap?.activity?.events?.get(route.id)?.let { actFolderLabel(io.github.oluengo.tansu.data.Activity.folderOf(it)) } ?: ""
    Route.Risk -> stringResource(R.string.risk_title)
    is Route.Search -> stringResource(R.string.sa_title)
    is Route.ListItem -> snap?.lists?.firstOrNull { it.address == route.address }?.let { listTitle(it) } ?: ""
    else -> stringResource(R.string.app_name)
}

// ---------- Estados ----------

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.loading), color = Ts.colors.muted)
        }
    }
}

@Composable
private fun Failed(retry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.load_failed), color = Ts.colors.muted)
        Spacer(Modifier.size(12.dp))
        OutlinedButton(onClick = retry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
private fun Gone() { EmptyNote(stringResource(R.string.item_gone), Modifier.padding(horizontal = 20.dp)) }

// ---------- Inicio: cajones ----------

@Composable
private fun Home(c: AppContainer, snap: Snapshot, refreshing: Boolean, go: (Route) -> Unit, sel: Selection) {
    val ctx = LocalContext.current
    val groups = snap.entries.groupBy { it.app }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { c.explorer.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item { Section(stringResource(R.string.drawer_apps)) }
            if (groups.isEmpty()) item { EmptyNote(stringResource(R.string.apps_empty), Modifier.padding(horizontal = 12.dp)) }
            items(groups.keys.toList(), key = { "f:$it" }) { app ->
                val list = groups.getValue(app)
                FolderRow(appName(app), ctx.resources.getQuantityString(R.plurals.items, list.size, list.size) + " · " + ago(ctx, list.maxOf { it.updatedAt }), Icons.Outlined.Folder,
                    sel = sel, keys = list.map { entryKey(it.d) }) {
                    go(Route.Folder(app))
                }
            }
            item { Section(stringResource(R.string.drawer_lists)) }
            item {
                FolderRow(
                    stringResource(R.string.folder_lists),
                    ctx.resources.getQuantityString(R.plurals.items, snap.lists.size, snap.lists.size),
                    Icons.AutoMirrored.Outlined.List,
                    sel = sel, keys = snap.lists.map { listKey(it.address) },
                ) { go(Route.Lists) }
            }
            if (sel.active) item { Text(stringResource(R.string.sel_hint_home), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
            item {
                Text(stringResource(R.string.privacy_short), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
internal fun Section(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Ts.colors.muted, modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun RowIcon(icon: ImageVector, folder: Boolean) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(if (folder) Ts.colors.folderSoft else Ts.colors.accentSoft),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (folder) Ts.colors.folder else MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun FolderRow(name: String, meta: String, icon: ImageVector, sel: Selection? = null, keys: List<String> = emptyList(), onClick: () -> Unit) {
    val on = if (sel == null) 0 else keys.count { it in sel }
    val state = when { on == 0 -> ToggleableState.Off; on == keys.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
    val selecting = sel?.active == true
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (on > 0) Ts.colors.accentSoft else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting && keys.isNotEmpty()) sel!!.toggle(keys) else onClick() },
                onLongClick = if (sel != null && keys.isNotEmpty()) ({ sel.start(keys) }) else null,
            ).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selecting) TriStateCheckbox(state = state, onClick = null, enabled = keys.isNotEmpty())
        RowIcon(icon, folder = true)
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                meta + if (on > 0) " · " + stringResource(R.string.pk_chosen, on) else "",
                color = if (on > 0) MaterialTheme.colorScheme.primary else Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        // En modo selección, entrar en la carpeta para elegir algunos
        if (selecting) IconButton(onClick = onClick) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, name, tint = Ts.colors.muted) }
        else Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Ts.colors.muted)
    }
}

@Composable
private fun EncodingBadge(enc: Encoding) {
    when (enc) {
        Encoding.NIP44 -> Badge("NIP-44", Ts.colors.lock, Ts.colors.lockSoft)
        Encoding.NIP04 -> Badge("NIP-04", Ts.colors.lock, Ts.colors.lockSoft)
        Encoding.PLAIN -> Badge(stringResource(R.string.badge_plain), Ts.colors.danger, Ts.colors.danger.copy(alpha = 0.12f))
        Encoding.EMPTY -> Badge(stringResource(R.string.badge_empty))
    }
}

@Composable
private fun EntryRow(e: Entry, showApp: Boolean = false, copies: Pair<Int, Int>? = null, sel: Selection? = null, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val enc = e.encoding
    val key = entryKey(e.d)
    val on = sel != null && key in sel
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (on) Ts.colors.accentSoft else Color.Transparent)
            .combinedClickable(
                onClick = { if (sel?.active == true) sel.toggle(listOf(key)) else onClick() },
                onLongClick = sel?.let { s -> { s.start(listOf(key)) } },
            ).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sel?.active == true) Checkbox(checked = on, onCheckedChange = null)
        RowIcon(if (enc == Encoding.NIP44 || enc == Encoding.NIP04) Icons.Outlined.Lock else Icons.Outlined.Description, folder = false)
        Column(Modifier.weight(1f)) {
            Text(if (showApp) e.d else e.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val parts = if (e.chunked) " · " + ctx.resources.getQuantityString(R.plurals.parts, e.parts.size, e.parts.size) else ""
            Text(ago(ctx, e.updatedAt) + " · " + size(ctx, e.bytes) + parts, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        // Aviso si no está al día en todos los relays que respondieron
        copies?.let { (cur, total) -> if (cur < total) Badge(stringResource(R.string.relays_badge, cur, total), Ts.colors.lock, Ts.colors.lockSoft) }
        EncodingBadge(enc)
    }
}

/** (al día, relays que respondieron) para el aviso de la lista. */
private fun copiesSummary(snap: Snapshot, events: List<Event>): Pair<Int, Int> {
    val c = snap.copies(events)
    return c.count { it.state == RelayCopy.State.CURRENT } to c.count { it.state != RelayCopy.State.UNKNOWN }
}

/**
 * En qué relays está una entrada o lista. Por relay: copiar aquí o borrar de este relay (NIP-09 solo a ese relay).
 * Copiar a los que faltan o a otro relay reenvía el mismo evento, ya firmado y cifrado (no se firma nada nuevo).
 */
@Composable
internal fun RelayCopiesGroup(c: AppContainer, events: List<Event>, label: String) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val snap = st.snapshot ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf<String?>(null) }
    var askOther by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var compare by remember { mutableStateOf<String?>(null) }
    val copies = snap.copies(events)
    val canSign = acc.current?.canSign == true

    fun go(block: suspend () -> Unit) { busy = true; scope.launch { block(); busy = false } }
    fun fail(t: Throwable) = Toast.makeText(ctx, errorText(ctx, t), Toast.LENGTH_LONG).show()
    fun copyTo(relay: String) = go {
        c.explorer.copyToRelay(events, relay)
            .onSuccess { Toast.makeText(ctx, ctx.getString(R.string.relay_copied_to, relay.removePrefix("wss://")), Toast.LENGTH_SHORT).show() }
            .onFailure(::fail)
    }

    Group {
        Text(stringResource(R.string.relays_where), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.size(4.dp))
        copies.forEach { cp ->
            val hasIt = cp.state == RelayCopy.State.CURRENT || cp.state == RelayCopy.State.OLDER || cp.state == RelayCopy.State.PARTIAL
            val actions = cp.state != RelayCopy.State.UNKNOWN && (cp.needsSync || (hasIt && canSign))
            Box {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { sheet = cp.relay }.padding(start = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(cp.relay.removePrefix("wss://"), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    when (cp.state) {
                        RelayCopy.State.CURRENT -> Badge("✓ " + stringResource(R.string.relay_current), Color(0xFF2E8A5A), Color(0x262E8A5A))
                        RelayCopy.State.OLDER -> Badge(stringResource(R.string.relay_older, cp.olderAt?.let { ago(ctx, it) } ?: "?"), Ts.colors.lock, Ts.colors.lockSoft)
                        RelayCopy.State.PARTIAL -> Badge(stringResource(R.string.relay_partial), Ts.colors.lock, Ts.colors.lockSoft)
                        RelayCopy.State.MISSING -> Badge("✕ " + stringResource(R.string.relay_missing), Ts.colors.danger, Ts.colors.danger.copy(alpha = 0.12f))
                        RelayCopy.State.UNKNOWN -> Badge(stringResource(R.string.relay_unknown))
                    }
                    if (actions) IconButton(onClick = { menuFor = cp.relay }, modifier = Modifier.size(36.dp)) { Text("⋮", color = Ts.colors.muted) }
                    else Spacer(Modifier.size(36.dp))
                }
                DropdownMenu(expanded = menuFor == cp.relay, onDismissRequest = { menuFor = null }) {
                    if (cp.state == RelayCopy.State.OLDER && canSign) DropdownMenuItem(text = { Text(stringResource(R.string.cmp_action)) }, onClick = { menuFor = null; compare = cp.relay })
                    if (cp.needsSync) DropdownMenuItem(text = { Text(stringResource(R.string.relay_copy_here)) }, onClick = { menuFor = null; copyTo(cp.relay) })
                    if (hasIt && canSign) DropdownMenuItem(text = { Text(stringResource(R.string.relay_delete_here), color = Ts.colors.danger) }, onClick = { menuFor = null; askDelete = cp.relay })
                }
            }
            WarningLines(relayWarnings(st.info[cp.relay], st.rejections[cp.relay], events))
        }
        val missing = copies.count { it.needsSync }
        // Uno debajo del otro, mismo estilo y a todo el ancho
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
            if (missing > 0) OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                go {
                    c.explorer.syncCopies(events)
                        .onSuccess { Toast.makeText(ctx, ctx.getString(R.string.relays_synced, it), Toast.LENGTH_SHORT).show() }
                        .onFailure(::fail)
                }
            }) { Text(stringResource(R.string.relays_sync, missing)) }
            OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { askOther = true }) { Text(stringResource(R.string.relay_copy_other)) }
        }
        Text(stringResource(R.string.relays_sync_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.relays_where_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }

    askDelete?.let { relay ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text(stringResource(R.string.relay_delete_title, relay.removePrefix("wss://"))) },
            text = { Text(stringResource(R.string.relay_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = null
                    go {
                        c.explorer.deleteFromRelay(events, label, relay)
                            .onSuccess { Toast.makeText(ctx, ctx.getString(R.string.relay_deleted, relay.removePrefix("wss://")), Toast.LENGTH_SHORT).show() }
                            .onFailure(::fail)
                    }
                }) { Text(stringResource(R.string.delete), color = Ts.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { askDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (askOther) {
        var input by remember { mutableStateOf("") }
        var invalid by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { askOther = false },
            title = { Text(stringResource(R.string.relay_copy_other)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = input, onValueChange = { input = it; invalid = false }, singleLine = true,
                        placeholder = { Text("wss://relay.example.com") }, isError = invalid,
                        supportingText = { Text(if (invalid) stringResource(R.string.relay_invalid) else stringResource(R.string.relay_copied_hint)) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val r = io.github.oluengo.tansu.nostr.RelayPool.normalize(input)
                    if (r == null) invalid = true else { askOther = false; copyTo(r) }
                }) { Text(stringResource(R.string.copy)) }
            },
            dismissButton = { TextButton(onClick = { askOther = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    sheet?.let { RelayInfoSheet(c, it, current = events) { sheet = null } }
    compare?.let { CompareSheet(c, it, events) { compare = null } }
    if (busy) BusyDialog(c)
}

// ---------- Carpeta de una app ----------

@Composable
private fun Folder(c: AppContainer, snap: Snapshot, app: String, refreshing: Boolean, go: (Route) -> Unit, sel: Selection) {
    val list = snap.entries.filter { it.app == app }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { c.explorer.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            if (list.isEmpty()) item { EmptyNote(stringResource(R.string.folder_empty), Modifier.padding(horizontal = 12.dp)) }
            items(list, key = { it.d }) { e -> EntryRow(e, copies = copiesSummary(snap, e.events), sel = sel) { go(Route.Item(e.d)) } }
        }
    }
}

// ---------- Listas NIP-51 ----------

private fun listKey(e: Event): String = Lists.KINDS[e.kind] ?: "other"

internal fun listTitle(e: Event, ctx: android.content.Context): String {
    val res = ctx.resources.getIdentifier("list_" + listKey(e), "string", ctx.packageName)
    val kind = if (res != 0) ctx.getString(res) else "kind ${e.kind}"
    return Lists.title(e)?.let { "$it · $kind" } ?: kind
}

@Composable
private fun listTitle(e: Event): String = listTitle(e, LocalContext.current)

@Composable
private fun ListRow(e: Event, sel: Selection? = null, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val key = listKey(e.address)
    val on = sel != null && key in sel
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (on) Ts.colors.accentSoft else Color.Transparent)
            .combinedClickable(
                onClick = { if (sel?.active == true) sel.toggle(listOf(key)) else onClick() },
                onLongClick = sel?.let { s -> { s.start(listOf(key)) } },
            ).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sel?.active == true) Checkbox(checked = on, onCheckedChange = null)
        RowIcon(Icons.AutoMirrored.Outlined.List, folder = false)
        Column(Modifier.weight(1f)) {
            Text(listTitle(e), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "kind ${e.kind} · " + ctx.resources.getQuantityString(R.plurals.public_items, Lists.publicItems(e).size, Lists.publicItems(e).size) + " · " + ago(ctx, e.createdAt),
                color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1,
            )
        }
        if (Lists.hasPrivate(e)) EncodingBadge(detectEncoding(e.content))
    }
}

/** Datos en riesgo (TAN-003): cada uno con el motivo; se eligen y se copian con la barra de selección. */
@Composable
private fun RiskScreen(c: AppContainer, snap: Snapshot, refreshing: Boolean, go: (Route) -> Unit, sel: Selection) {
    val ctx = LocalContext.current
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val items = remember(st) { c.explorer.risk { listTitle(it, ctx) } }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { c.explorer.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item {
                Text(stringResource(R.string.risk_intro), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
                if (!sel.active && items.isNotEmpty()) OutlinedButton(onClick = { sel.start(emptyList()) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(stringResource(R.string.risk_choose)) }
            }
            if (items.isEmpty()) item { EmptyNote(stringResource(R.string.risk_none), Modifier.padding(horizontal = 12.dp)) }
            items(items, key = { it.key }) { it ->
                val reasons = buildList {
                    if (Risk.Why.ONLY_ONE in it.why) add(stringResource(R.string.risk_only_one, short(it.holders.first())))
                    if (Risk.Why.LOW_RATED in it.why) add(stringResource(R.string.risk_low))
                    if (Risk.Why.LOST in it.why) add(stringResource(R.string.risk_lost, it.lostBy.joinToString(", ") { r -> short(r) }))
                    if (Risk.Why.CACHE_ONLY in it.why) add(stringResource(R.string.risk_cache))
                }.joinToString(" · ")
                Column {
                    val e = snap.entries.firstOrNull { x -> entryKey(x.d) == it.key }
                    val v = if (it.key.startsWith("v:")) snap.activity?.events?.get(it.key.removePrefix("v:")) else null
                    if (v != null) EvRow(c, snap, v, sel) { go(Route.Ev(v.id)) }
                    else if (e != null) EntryRow(e, showApp = true, copies = copiesSummary(snap, e.events), sel = sel) { go(Route.Item(e.d)) }
                    else snap.lists.firstOrNull { x -> listKey(x.address) == it.key }?.let { l -> ListRow(l, sel) { go(Route.ListItem(l.address)) } }
                    io.github.oluengo.tansu.ui.common.IconText("⚠ $reasons", color = Ts.colors.lock, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp, end = 12.dp, bottom = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun ListsFolder(c: AppContainer, snap: Snapshot, refreshing: Boolean, go: (Route) -> Unit, sel: Selection) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { c.explorer.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            item { Text(stringResource(R.string.lists_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) }
            if (snap.lists.isEmpty()) item { EmptyNote(stringResource(R.string.lists_empty), Modifier.padding(horizontal = 12.dp)) }
            items(snap.lists, key = { it.address }) { e -> ListRow(e, sel) { go(Route.ListItem(e.address)) } }
        }
    }
}

@Composable
private fun TagRow(t: List<String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            t[0], fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Ts.colors.accentSoft).padding(horizontal = 6.dp, vertical = 3.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(t[1], style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (t.size > 2) Text(t.drop(2).joinToString(" · "), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Elemento de lista en edición: etiqueta y si es privado. */
private data class EditItem(val tag: List<String>, val private: Boolean)

@Composable
private fun ListScreen(c: AppContainer, account: Account, e: Event) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val priv = st.listPrivate[e.address]
    val needsDecrypt = Lists.hasPrivate(e) && priv == null
    // Edición: lista de trabajo; null = solo ver.
    var draft by remember(e.id) { mutableStateOf<List<EditItem>?>(null) }
    var adding by remember { mutableStateOf<Int?>(null) } // -1 = nuevo; índice = editar
    var confirm by remember { mutableStateOf(false) }

    fun decrypt(then: () -> Unit = {}) {
        busy = true
        scope.launch {
            c.explorer.openList(e).onSuccess { then() }.onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
            busy = false
        }
    }
    fun startEdit(privItems: List<List<String>>) {
        draft = Lists.publicItems(e).map { EditItem(it, false) } + privItems.map { EditItem(it, true) }
    }

    var tab by rememberSaveable(e.address) { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (draft == null) FichaTabs(tab, listOf(stringResource(R.string.f_content), relaysTabLabel(st.snapshot, listOf(e)))) { tab = it }
        if (draft == null && tab == 1) RelayCopiesGroup(c, listOf(e), Lists.title(e) ?: "kind ${e.kind}") else {
        Group {
            InfoRow("kind", "${e.kind}")
            e.tag("d")?.takeIf { it.isNotEmpty() }?.let { InfoRow("d", it) }
            InfoRow(stringResource(R.string.info_updated), fullDate(e.createdAt))
        }
        val d = draft
        if (d == null) {
            Group {
                Text(stringResource(R.string.list_public, Lists.publicItems(e).size), fontWeight = FontWeight.SemiBold)
                val pub = Lists.publicItems(e)
                if (pub.isEmpty()) Text(stringResource(R.string.none), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                pub.forEach { TagRow(it) }
            }
            if (Lists.hasPrivate(e)) Group {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, tint = Ts.colors.lock, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.list_private), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (priv != null) Badge(priv.size.toString())
                }
                when {
                    priv != null -> if (priv.isEmpty()) Text(stringResource(R.string.none), color = Ts.colors.muted) else priv.forEach { TagRow(it) }
                    !account.canSign -> Text(stringResource(R.string.readonly_cannot_decrypt), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    else -> Button(enabled = !busy, onClick = { decrypt() }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.decrypt)) }
                }
            }
            if (account.canSign) OutlinedButton(enabled = !busy, onClick = {
                if (needsDecrypt) decrypt { startEdit(c.explorer.state.value.listPrivate[e.address].orEmpty()) } else startEdit(priv.orEmpty())
            }) { Text(stringResource(R.string.edit)) }
            Text(stringResource(R.string.lists_edit_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        } else {
            Text(stringResource(R.string.lists_edit_rules), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            listOf(false, true).forEach { isPriv ->
                Group {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isPriv) { Icon(Icons.Outlined.Lock, null, tint = Ts.colors.lock, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)) }
                        Text(
                            if (isPriv) stringResource(R.string.list_private) else stringResource(R.string.list_public, d.count { !it.private }),
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        if (isPriv) TextButton(onClick = { adding = -1 }) { Text("+ " + stringResource(R.string.add)) }
                    }
                    val rows = d.withIndex().filter { it.value.private == isPriv }
                    if (rows.isEmpty()) Text(stringResource(R.string.none), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    rows.forEach { (i, item) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { TagRow(item.tag) }
                            if (isPriv) TextButton(onClick = { adding = i }) { Text(stringResource(R.string.edit)) }
                            else TextButton(onClick = { draft = d.toMutableList().also { l -> l[i] = item.copy(private = true) } }) { Text(stringResource(R.string.make_private)) }
                            IconButton(onClick = { draft = d.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = { draft = null }) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { confirm = true }) { Text(stringResource(R.string.save)) }
            }
        }
        }
    }

    adding?.let { idx ->
        val d = draft ?: return@let
        TagDialog(
            kind = e.kind,
            initial = if (idx >= 0) d[idx].tag else null,
            onDismiss = { adding = null },
            onSave = { t -> draft = if (idx >= 0) d.toMutableList().also { it[idx] = EditItem(t, true) } else d + EditItem(t, true); adding = null },
        )
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.save_title)) },
        text = { Text(stringResource(R.string.save_list_body)) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                val d = draft ?: return@TextButton
                busy = true
                scope.launch {
                    c.explorer.saveList(e, d.filter { !it.private }.map { it.tag }, d.filter { it.private }.map { it.tag })
                        .onSuccess { Toast.makeText(ctx, R.string.saved, Toast.LENGTH_SHORT).show(); draft = null }
                        .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                    busy = false
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (busy) BusyDialog(c)
}

/** Añadir o editar un elemento privado: tipo de etiqueta, valor y datos extra opcionales. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDialog(kind: Int, initial: List<String>?, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val suggested = Lists.suggestedTags(kind)
    var name by remember { mutableStateOf(initial?.get(0) ?: suggested.first()) }
    var value by remember { mutableStateOf(initial?.getOrNull(1) ?: "") }
    var extra by remember { mutableStateOf(initial?.drop(2)?.joinToString(" · ") ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val badNpub = stringResource(R.string.npub_invalid)
    val badRelay = stringResource(R.string.relay_invalid)
    val empty = stringResource(R.string.value_empty)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.item_add else R.string.item_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (suggested + listOf(name)).distinct().forEach { t ->
                        androidx.compose.material3.FilterChip(selected = name == t, onClick = { name = t }, label = { Text(t, fontFamily = FontFamily.Monospace) })
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.item_tag)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = value, onValueChange = { value = it; error = null }, label = { Text(stringResource(R.string.item_value)) },
                    placeholder = { Text(hintFor(name)) }, isError = error != null, supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(value = extra, onValueChange = { extra = it }, singleLine = true, label = { Text(stringResource(R.string.item_extra)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = value.trim()
                val norm = when {
                    v.isEmpty() -> { error = empty; null }
                    name == "p" -> io.github.oluengo.tansu.nostr.Nip19.normalizePubkey(v) ?: run { error = badNpub; null }
                    name == "relay" -> io.github.oluengo.tansu.nostr.RelayPool.normalize(v) ?: run { error = badRelay; null }
                    else -> v
                } ?: return@TextButton
                if (name.isBlank()) return@TextButton
                onSave(listOf(name, norm) + extra.split("·").map { it.trim() }.filter { it.isNotEmpty() })
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun hintFor(tag: String): String = when (tag) {
    "p" -> "npub1… / hex"
    "e" -> "id (hex)"
    "a" -> "kind:pubkey:d"
    "t" -> "nostr"
    "relay", "r" -> "wss://…"
    "server" -> "https://…"
    "word" -> "spam"
    "emoji" -> "shortcode"
    else -> ""
}

// ---------- Archivo (dato de app) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemScreen(c: AppContainer, account: Account, e: Entry, go: (Route) -> Unit, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val opened = st.opened[e.d]
    val enc = e.encoding
    val settings by c.settings.flow.collectAsStateWithLifecycle(initialValue = io.github.oluengo.tansu.data.AppSettings())
    var busy by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var copyPick by remember { mutableStateOf(false) }
    var copyTarget by remember { mutableStateOf<Account?>(null) }
    val plainText = if (enc == Encoding.PLAIN || enc == Encoding.EMPTY) e.main.content.takeIf { !e.chunked } else null
    // Copias de Kiroku v3: el texto descifrado (NIP-44) lleva otra capa con contraseña (TAN-001)
    val sealed = remember(opened) { opened?.text?.let(io.github.oluengo.tansu.data.KirokuSeal::isSealed) == true }
    val unsealed = st.unsealed[e.d]
    val text = if (sealed) unsealed else opened?.text ?: plainText
    var password by remember { mutableStateOf("") }
    LaunchedEffect(sealed) { if (sealed && unsealed == null && c.explorer.kirokuUnlocked()) c.explorer.unlockKiroku(e, null) }

    fun fail(t: Throwable) = Toast.makeText(ctx, errorText(ctx, t), Toast.LENGTH_LONG).show()

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        // Una copia protegida se exporta tal cual (sin quitarle la contraseña)
        val t = (if (sealed) opened?.text else text) ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(t.toByteArray()) } }.isSuccess
            Toast.makeText(ctx, if (ok) R.string.exported else R.string.export_failed, Toast.LENGTH_SHORT).show()
        }
    }

    var tab by rememberSaveable(e.d) { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // La misma ficha para todo (TAN-006): Contenido · Relés
        FichaTabs(tab, listOf(stringResource(R.string.f_content), relaysTabLabel(st.snapshot, e.events))) { tab = it }
        if (tab == 1) RelayCopiesGroup(c, e.events, e.d) else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            EncodingBadge(enc)
            if (sealed) Badge("🔒 " + stringResource(R.string.kr_protected), Ts.colors.lock, Ts.colors.lockSoft)
            Badge(appName(e.app))
            if (e.chunked) Badge(ctx.resources.getQuantityString(R.plurals.parts, e.parts.size, e.parts.size))
            Badge(size(ctx, e.bytes))
        }
        Group {
            InfoRow("d", e.d)
            InfoRow("kind", "30078 · NIP-78")
            InfoRow(stringResource(R.string.info_updated), fullDate(e.updatedAt))
            opened?.manifest?.let { m ->
                Vault.manifestInfo(m).filterKeys { it in setOf("app", "profile", "v") }.forEach { (k, v) -> InfoRow(k, v) }
            }
        }
        // TAN-012: partes que no son de esta copia (de una anterior o cortada a medias): se pueden borrar
        if (e.leftovers.isNotEmpty()) Group {
            Column(Modifier.fillMaxWidth().testTag("leftovers"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.lo_title), fontWeight = FontWeight.SemiBold)
                Text(ctx.resources.getQuantityString(R.plurals.lo_body, e.leftovers.size, e.leftovers.size), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                if (account.canSign) TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        c.explorer.deleteLeftovers(e)
                            .onSuccess { Toast.makeText(ctx, ctx.resources.getQuantityString(R.plurals.lo_done, it, it), Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                        busy = false
                    }
                }) { Text(stringResource(R.string.lo_delete), color = Ts.colors.danger) }
            }
        }
        if (enc == Encoding.PLAIN) Text(stringResource(R.string.plain_warning), color = Ts.colors.danger, style = MaterialTheme.typography.bodySmall)

        Group(padding = 0.dp) {
            val json = remember(text) { text?.let { t -> runCatching { NostrJson.parseToJsonElement(t) }.getOrNull() } }
            val visual = settings.visual && json != null
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.content), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (json != null) {
                    SingleChoiceSegmentedButtonRow {
                        listOf(true to R.string.view_visual, false to R.string.view_code).forEachIndexed { i, (v, label) ->
                            SegmentedButton(
                                selected = settings.visual == v, onClick = { scope.launch { c.settings.setVisual(v) } },
                                shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {},
                            ) { Text(stringResource(label), fontSize = 12.sp) }
                        }
                    }
                } else if (text != null) Text(size(ctx, text.toByteArray().size), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(color = Ts.colors.line)
            when {
                visual -> SelectionContainer { JsonVisual(json!!) }
                text != null -> {
                    val shown = remember(text) { pretty(text) }
                    val cut = !showAll && shown.length > PREVIEW
                    SelectionContainer {
                        Text(
                            if (cut) shown.take(PREVIEW) + "\n…" else shown,
                            fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp,
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
                        )
                    }
                    if (cut) TextButton(onClick = { showAll = true }, modifier = Modifier.padding(start = 4.dp)) { Text(stringResource(R.string.show_all)) }
                }
                sealed -> Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.kr_protected_body), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        label = { Text(stringResource(R.string.kr_password)) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(enabled = !busy && password.isNotEmpty(), onClick = {
                        busy = true
                        scope.launch { c.explorer.unlockKiroku(e, password).onSuccess { password = "" }.onFailure(::fail); busy = false }
                    }) { Text(stringResource(R.string.kr_open)) }
                    Text(stringResource(R.string.kr_memory), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                !account.canSign -> Text(stringResource(R.string.readonly_cannot_decrypt), color = Ts.colors.muted, modifier = Modifier.padding(16.dp))
                else -> Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.encrypted_for_you), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.size(10.dp))
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch { c.explorer.open(e).onFailure(::fail); busy = false }
                    }) { Text(stringResource(R.string.decrypt)) }
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (opened != null && enc == Encoding.NIP44 && account.canSign && !sealed) OutlinedButton(onClick = { go(Route.Edit(e.d)) }) { Text(stringResource(R.string.edit)) }
            if (unsealed != null) OutlinedButton(onClick = { c.explorer.lockKiroku() }) { Text(stringResource(R.string.kr_lock)) }
            if ((if (sealed) opened?.text else text) != null) OutlinedButton(onClick = { export.launch(e.d.replace('/', '-') + if (opened?.isJson != false) ".json" else ".txt") }) { Text(stringResource(R.string.export)) }
            if (opened != null && acc.list.any { it.pubkey != account.pubkey && it.canSign }) OutlinedButton(onClick = { copyPick = true }) { Text(stringResource(R.string.copy_to)) }
            if (account.canSign) OutlinedButton(onClick = { askDelete = true }) { Text(stringResource(R.string.delete), color = Ts.colors.danger) }
        }
        if (unsealed != null) Text(stringResource(R.string.kr_readonly), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        if (enc != Encoding.NIP44 && enc != Encoding.EMPTY) Text(stringResource(R.string.edit_only_nip44), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text(stringResource(R.string.delete_title, e.d)) },
        text = { Text(stringResource(R.string.delete_body)) },
        confirmButton = {
            TextButton(onClick = {
                askDelete = false; busy = true
                scope.launch {
                    c.explorer.delete(e).onSuccess { Toast.makeText(ctx, R.string.deleted, Toast.LENGTH_SHORT).show(); back() }.onFailure(::fail)
                    busy = false
                }
            }) { Text(stringResource(R.string.delete), color = Ts.colors.danger) }
        },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )

    if (copyPick) ModalBottomSheet(onDismissRequest = { copyPick = false }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(stringResource(R.string.copy_to_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            acc.list.filter { it.pubkey != account.pubkey && it.canSign }.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { copyPick = false; copyTarget = a }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(a, profiles[a.pubkey], 36.dp)
                    Text(accountName(a, profiles[a.pubkey]), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    copyTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { copyTarget = null },
            title = { Text(stringResource(R.string.copy_confirm_title, accountName(t, profiles[t.pubkey]))) },
            text = { Text(stringResource(R.string.copy_confirm_body, e.d)) },
            confirmButton = {
                TextButton(onClick = {
                    copyTarget = null; busy = true
                    scope.launch {
                        c.explorer.copyTo(e, t).onSuccess { Toast.makeText(ctx, R.string.copied_to_account, Toast.LENGTH_SHORT).show() }.onFailure(::fail)
                        busy = false
                    }
                }) { Text(stringResource(R.string.copy)) }
            },
            dismissButton = { TextButton(onClick = { copyTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (busy) BusyDialog(c)
}

private const val PREVIEW = 20_000

/** Mientras se espera al firmante o a los relays. */
@Composable
fun BusyDialog(c: AppContainer) {
    val p by c.explorer.progress.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp))
                Text(p?.let { stringResource(R.string.busy_step, it.step, it.total) } ?: stringResource(R.string.busy_signer))
            }
        },
    )
}

// ---------- Editar ----------

@Composable
private fun EditScreen(c: AppContainer, e: Entry, back: () -> Unit) {
    val st by c.explorer.state.collectAsStateWithLifecycle()
    val opened = st.opened[e.d]
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    if (opened == null) { Gone(); return }
    // Sin rememberSaveable: una copia grande no cabe en el estado guardado de Android.
    var text by remember(e.d) { mutableStateOf(pretty(opened.text)) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val badJson = stringResource(R.string.json_invalid)

    fun prepared(): String? {
        if (!opened.isJson) return text
        return runCatching { NostrJson.parseToJsonElement(text).toString() }.getOrElse { error = badJson + " " + (it.message ?: ""); null }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(e.d, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        OutlinedTextField(
            value = text, onValueChange = { text = it; error = null },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            isError = error != null, supportingText = { error?.let { Text(it, maxLines = 3) } },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = back) { Text(stringResource(R.string.cancel)) }
            Button(onClick = { if (prepared() != null) confirm = true }) { Text(stringResource(R.string.save)) }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.save_title)) },
        text = {
            Text(
                stringResource(R.string.save_body) + if (e.chunked) "\n\n" + stringResource(R.string.save_body_parts) else ""
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                val t = prepared() ?: return@TextButton
                busy = true
                scope.launch {
                    c.explorer.save(e, t)
                        .onSuccess { Toast.makeText(ctx, R.string.saved, Toast.LENGTH_SHORT).show(); back() }
                        .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                    busy = false
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (busy) BusyDialog(c)
}
