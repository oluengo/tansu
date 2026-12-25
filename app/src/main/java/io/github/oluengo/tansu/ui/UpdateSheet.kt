package io.github.oluengo.tansu.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oluengo.tansu.AppContainer
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.Installer
import io.github.oluengo.tansu.ui.theme.Ts

/**
 * «Actualizar a X» (Oscar, 25-12-2026; como Mimamori): antes de empezar, novedades, tamaño, los 4 pasos y que vale
 * aunque se instalara desde Zapstore u Obtainium. «Ahora no» y «Actualizar», con barra de progreso. Nunca se instala sola.
 */
@Composable
internal fun UpdateSheet(c: AppContainer) {
    val st by c.installer.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val rel = st.release ?: return
    // Al volver de los ajustes de Android con el permiso dado, sigue sola
    LifecycleResumeEffect(st.phase) { c.installer.resumed(); onPauseOrDispose { } }
    // La confirmación de Android
    LaunchedEffect(st.confirm) { st.confirm?.let { c.installer.asked(); runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    val busy = st.phase == Installer.Phase.DOWNLOADING || st.phase == Installer.Phase.VERIFYING
    AlertDialog(
        onDismissRequest = { if (!busy) c.installer.close() },
        properties = DialogProperties(dismissOnClickOutside = !busy, dismissOnBackPress = !busy),
        modifier = Modifier.testTag("update_sheet"),
        title = { Text(stringResource(if (st.phase == Installer.Phase.NO_PERMISSION) R.string.ui_perm_title else R.string.ui_title, rel.version)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (st.phase) {
                    Installer.Phase.INFO -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("↗ " + stringResource(R.string.ui_whatsnew), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.url))) } }.padding(vertical = 2.dp))
                            rel.size?.let { Text(stringResource(R.string.ui_size, sizeMb(it)), color = Ts.colors.muted) }
                        }
                        Text(stringResource(R.string.ui_steps), fontWeight = FontWeight.SemiBold)
                        listOf(R.string.ui_step1, R.string.ui_step2, R.string.ui_step3, R.string.ui_step4).forEachIndexed { i, s ->
                            Row { Text("${i + 1}.", Modifier.padding(end = 8.dp), fontWeight = FontWeight.SemiBold); Text(stringResource(s), style = MaterialTheme.typography.bodyMedium) }
                        }
                        Text(stringResource(R.string.ui_stores), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Installer.Phase.NO_PERMISSION -> Text(stringResource(R.string.ui_perm_body))
                    Installer.Phase.DOWNLOADING -> {
                        Text(stringResource(R.string.ui_downloading, (st.progress ?: 0).toString()))
                        LinearProgressIndicator(progress = { (st.progress ?: 0) / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    Installer.Phase.VERIFYING -> { Text(stringResource(R.string.ui_verifying)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    Installer.Phase.CONFIRM -> Text(stringResource(R.string.ui_confirm))
                    Installer.Phase.FAILED -> Text(
                        stringResource(when (st.error) { Installer.Error.SIGNATURE -> R.string.ui_bad_sig; Installer.Error.OFFLINE -> R.string.upd_offline; else -> R.string.ui_failed }),
                        color = Ts.colors.danger, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        confirmButton = {
            when (st.phase) {
                Installer.Phase.INFO -> TextButton(onClick = { c.installer.start() }) { Text(stringResource(R.string.ui_update)) }
                Installer.Phase.NO_PERMISSION -> TextButton(onClick = { runCatching { ctx.startActivity(c.installer.permissionIntent()) } }) { Text(stringResource(R.string.ui_perm_open)) }
                Installer.Phase.FAILED -> if (st.error != Installer.Error.SIGNATURE) TextButton(onClick = { c.installer.start() }) { Text(stringResource(R.string.ui_retry)) }
                else -> Unit
            }
        },
        dismissButton = {
            if (!busy) TextButton(onClick = { c.installer.close() }) {
                Text(stringResource(if (st.phase == Installer.Phase.FAILED || st.phase == Installer.Phase.CONFIRM) R.string.ui_close else R.string.ui_later))
            }
        },
    )
}


private fun sizeMb(b: Long): String = if (b >= 1_000_000) "%.1f MB".format(b / 1_000_000.0) else "%d kB".format(b / 1000)
