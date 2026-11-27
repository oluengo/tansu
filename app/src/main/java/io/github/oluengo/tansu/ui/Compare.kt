package io.github.oluengo.tansu.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.AppSettings
import io.github.oluengo.tansu.data.Diff
import io.github.oluengo.tansu.data.Explorer
import io.github.oluengo.tansu.nostr.Event
import io.github.oluengo.tansu.ui.common.errorText
import io.github.oluengo.tansu.ui.common.fullDate
import io.github.oluengo.tansu.ui.theme.Ts
import kotlinx.coroutines.launch

private val Plus = Color(0xFF2E8A5A)

/**
 * Qué cambia entre la versión antigua de [relay] y la actual (TAN-005), en Visual (por campos) y en
 * Código (por líneas), antes de sobrescribirla. Todo se descifra solo en memoria.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareSheet(c: AppContainer, relay: String, events: List<Event>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by c.settings.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    var cmp by remember { mutableStateOf<Explorer.Comparison?>(null) }
    var visual by remember { mutableStateOf(s.visual) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(relay, events) {
        c.explorer.compareAt(relay, events).onSuccess { cmp = it }.onFailure {
            Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show(); onClose()
        }
    }
    val fields = remember(cmp) { cmp?.let { Diff.fields(it.older, it.current) } }
    val lines = remember(cmp) { cmp?.let { Diff.lines(pretty(it.older), pretty(it.current)) } }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.cmp_action), style = MaterialTheme.typography.titleLarge)
                val k = cmp
                if (k == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 16.dp)) {
                        CircularProgressIndicator(); Text(stringResource(R.string.cmp_loading), color = Ts.colors.muted)
                    }
                    return@Column
                }
                Text(stringResource(R.string.cmp_older, short(relay), fullDate(k.olderAt)), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(true to R.string.view_visual, false to R.string.view_code).forEachIndexed { i, (v, label) ->
                        SegmentedButton(selected = visual == v, onClick = { visual = v }, shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {}) { Text(stringResource(label), fontSize = 12.sp) }
                    }
                }
                val changes = fields?.size ?: lines?.count { it.op == '-' || it.op == '+' } ?: 0
                if (changes == 0) Text(stringResource(R.string.cmp_none), color = Ts.colors.muted)
                else Text(ctx.resources.getQuantityString(R.plurals.cmp_count, changes, changes), fontWeight = FontWeight.SemiBold)
                if (visual) {
                    if (fields == null) Text(stringResource(R.string.cmp_not_json), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    else SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            fields.forEach { f ->
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(10.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(f.path, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        val (label, col) = when (f.kind) {
                                            Diff.Kind.ADDED -> R.string.cmp_added to Plus
                                            Diff.Kind.REMOVED -> R.string.cmp_removed to Ts.colors.danger
                                            Diff.Kind.CHANGED -> R.string.cmp_changed to Ts.colors.lock
                                        }
                                        Text(stringResource(label), color = col, style = MaterialTheme.typography.labelSmall)
                                    }
                                    f.before?.let { Text("− " + it.take(300), color = Ts.colors.danger, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                                    f.after?.let { Text("+ " + it.take(300), color = Plus, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                                }
                            }
                        }
                    }
                } else if (lines != null) {
                    Text(stringResource(R.string.cmp_legend), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                            lines.take(1500).forEach { l ->
                                when (l.op) {
                                    '…' -> { val n = l.text.toIntOrNull() ?: 0; Text("⋯ " + ctx.resources.getQuantityString(R.plurals.cmp_same_lines, n, n), color = Ts.colors.muted, fontSize = 11.sp) }
                                    else -> Text(
                                        "${l.op} ${l.text}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp,
                                        color = when (l.op) { '-' -> Ts.colors.danger; '+' -> Plus; else -> MaterialTheme.colorScheme.onSurface },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (cmp != null) Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                onClick = {
                    busy = true
                    scope.launch {
                        c.explorer.copyToRelay(events, relay)
                            .onSuccess { Toast.makeText(ctx, ctx.getString(R.string.relay_copied_to, short(relay)), Toast.LENGTH_SHORT).show(); onClose() }
                            .onFailure { Toast.makeText(ctx, errorText(ctx, it), Toast.LENGTH_LONG).show() }
                        busy = false
                    }
                },
            ) { Text(stringResource(R.string.cmp_overwrite)) }
        }
    }
}
