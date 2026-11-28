package io.github.oluengo.tansu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.ui.common.Avatar
import io.github.oluengo.tansu.ui.common.EmptyNote
import io.github.oluengo.tansu.ui.common.accountName
import io.github.oluengo.tansu.ui.common.appName
import io.github.oluengo.tansu.ui.theme.Ts

/**
 * Buscar en todas las cuentas y carpetas (TAN-004): por nombre y, si se pide, dentro del contenido.
 * Lo descifrado para buscar vive solo en memoria y se olvida al salir de esta pantalla.
 */
@Composable
fun SearchScreen(c: AppContainer, initial: String, openIn: (String, Route) -> Unit) {
    val ctx = LocalContext.current
    val acc by c.accounts.state.collectAsStateWithLifecycle()
    val profiles by c.profiles.state.collectAsStateWithLifecycle()
    val s by c.explorer.search.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf(initial) }
    var content by rememberSaveable { mutableStateOf(false) }
    // Etiquetas de apps fuera de Compose (para buscar también por el nombre de la app)
    val apps = acc.list.flatMap { a -> c.explorer.cached(a.pubkey)?.entries?.map { it.app }.orEmpty() }.distinct()
    val appLabels = apps.associateWith { appName(it) }
    DisposableEffect(Unit) { onDispose { c.explorer.clearSearch() } }
    fun run() = c.explorer.searchAll(q, content, { listTitle(it, ctx) }, { appLabels[it] ?: it })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.sa_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { run() }),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { content = !content }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = content, onCheckedChange = null, modifier = Modifier.padding(10.dp))
                    Text(stringResource(R.string.sa_content))
                }
                if (content) Text(stringResource(R.string.sa_content_note), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                Button(enabled = q.isNotBlank() && !s.running, onClick = { run() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sa_go)) }
                if (s.running) {
                    val who = s.current?.let { pk -> acc.list.firstOrNull { it.pubkey == pk } }
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (who != null) Text(stringResource(R.string.sa_progress, accountName(who, profiles[who.pubkey]), s.done + 1, s.total), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (s.query.isNotEmpty()) {
            item { Section(ctx.resources.getQuantityString(R.plurals.results, s.hits.size, s.hits.size)) }
            if (!s.running && s.hits.isEmpty()) item { EmptyNote(stringResource(R.string.search_none), Modifier.padding(horizontal = 12.dp)) }
        }
        val byAccount = s.hits.groupBy { it.pubkey }
        acc.list.filter { it.pubkey in byAccount || it.pubkey in s.notes }.forEach { a ->
            item(key = "a:" + a.pubkey) {
                Row(Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Avatar(a, profiles[a.pubkey], 24.dp)
                    Text(accountName(a, profiles[a.pubkey]), fontWeight = FontWeight.SemiBold)
                    s.notes[a.pubkey]?.let { n ->
                        Text(stringResource(when (n) {
                            Explorer.SearchNote.OFFLINE -> R.string.sa_note_offline
                            Explorer.SearchNote.READ_ONLY -> R.string.sa_note_readonly
                            Explorer.SearchNote.SIGNER -> R.string.sa_note_signer
                        }), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(byAccount[a.pubkey].orEmpty(), key = { a.pubkey + "|" + it.key }) { h ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        openIn(a.pubkey, if (h.key.startsWith("e:")) Route.Item(h.key.removePrefix("e:")) else Route.ListItem(h.key.removePrefix("l:")))
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(h.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(h.app.takeIf { it.isNotEmpty() }?.let { appLabels[it] ?: it }, if (h.snippet == null) stringResource(R.string.sa_in_name) else null).joinToString(" · "),
                        color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall,
                    )
                    h.snippet?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (s.query.isNotEmpty() && s.content) item {
            Text(stringResource(R.string.sa_kiroku), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
        }
    }
}
