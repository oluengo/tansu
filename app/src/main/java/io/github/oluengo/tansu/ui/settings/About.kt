package io.github.oluengo.tansu.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oluengo.tansu.BuildConfig
import io.github.oluengo.tansu.R
import io.github.oluengo.tansu.data.AppLanguage
import io.github.oluengo.tansu.ui.theme.Ts
import io.github.oluengo.tansu.ui.common.Group
import java.util.Locale

const val REPO_URL = "https://github.com/oluengo/tansu"
const val ZAPSTORE_URL = "https://zapstore.dev/apps/io.github.oluengo.tansu"
const val OBTAINIUM_URL = "https://github.com/ImranR98/Obtainium"
const val NOSTRICH_URL = "https://github.com/SovrynMatt/Nostr-Website-Button-Design"

/** Las mismas direcciones que en Usus (src/js/18-ajustes.js) y Wavestr (About.kt). Se copian al tocar. */
private data class Donation(val name: String, val address: String, val color: Color, val symbol: String, val symbolColor: Color, val zap: Boolean = false)

private val DONATIONS = listOf(
    Donation("Bitcoin", "bc1pnvdct6hfnh67p7dcg2e5mdveyz8jlxuzv4yflkxqccc72qkuc8ls8raspa", Color(0xFFF7931A), "₿", Color.White),
    Donation("Lightning / zaps", "oluengo@rizful.com", Color(0xFF7B3FE4), "⚡", Color(0xFFFFD43B), zap = true),
)

/** Huella SHA-256 del certificado con el que se firman las versiones publicadas (beta y normal). */
const val SIGN_FP = "E3:71:51:7A:B8:5F:4F:82:3C:D5:7D:79:9B:DF:11:72:E3:3D:C9:96:B2:FF:9D:4E:9B:F5:F6:BA:1E:D1:77:99"

/** Texto legal válido: el original en inglés (igual que LICENSE). */

private const val MIT_TEXT = """MIT License

Copyright (c) 2026 Oscar Luengo

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."""


/** Datos técnicos para los avisos de fallo (nunca incluye datos personales ni la npub). */
fun techInfo(): String =
    "Tansu ${BuildConfig.VERSION_NAME}${if (BuildConfig.DEBUG) " (debug)" else ""}\n" +
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
        (AppLanguage.current() ?: "auto:" + Locale.getDefault().language)

internal fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun issueUrl(ctx: Context, bug: Boolean): String {
    val body = if (bug) {
        "**${ctx.getString(R.string.issue_what_happened)}**\n\n\n**${ctx.getString(R.string.issue_steps)}**\n1. \n\n**${ctx.getString(R.string.issue_expected)}**\n\n\n---\n" + techInfo()
    } else {
        "**${ctx.getString(R.string.issue_what_you_want)}**\n\n\n**${ctx.getString(R.string.issue_what_for)}**\n\n\n---\nTansu ${BuildConfig.VERSION_NAME}"
    }
    return "$REPO_URL/issues/new?labels=${if (bug) "bug" else "enhancement"}&body=${Uri.encode(body)}"
}

/** Acerca de › Versión y novedades: versión, canal, «hecha con IA · probada por humanos», novedades y todas las versiones. */
@Composable
fun VersionSection() {
    val ctx = LocalContext.current
    Group {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.version, versionLabel), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(if (BuildConfig.BETA) R.string.upd_channel_beta else R.string.upd_channel_stable), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.about_ai), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
    }
    Group {
        LinkRow(Icons.Outlined.NewReleases, R.string.about_changes, stringResource(R.string.about_changes_sub), "↗") { openUrl(ctx, "$REPO_URL/blob/main/CHANGELOG.md") }
        HorizontalDivider(color = Ts.colors.line)
        LinkRow(Icons.Outlined.Update, R.string.about_releases, stringResource(R.string.about_releases_sub), "↗") { openUrl(ctx, "$REPO_URL/releases") }
    }
}

/** Dónde instalar y actualizar (como en Usus): Zapstore, Obtainium y las versiones de GitHub. Va en Ajustes › Actualizaciones. */
@Composable
fun InstallLinks() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    io.github.oluengo.tansu.ui.common.SectionLabel(stringResource(R.string.about_updates))
    Group {
        LinkRow(Icons.Outlined.Storefront, R.string.about_zapstore, stringResource(R.string.about_zapstore_sub), "↗") { openUrl(ctx, ZAPSTORE_URL) }
        HorizontalDivider(color = Ts.colors.line)
        LinkRow(Icons.Outlined.Update, R.string.about_obtainium, stringResource(R.string.about_obtainium_sub), "↗") {
            clipboard.setText(androidx.compose.ui.text.AnnotatedString(REPO_URL))
            Toast.makeText(ctx, ctx.getString(R.string.about_link_copied), Toast.LENGTH_SHORT).show()
            // Si Obtainium está instalado, abre «Añadir app» con el enlace; si no, su página
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("obtainium://add/$REPO_URL"))) }.onFailure { openUrl(ctx, OBTAINIUM_URL) }
        }
        HorizontalDivider(color = Ts.colors.line)
        LinkRow(Icons.Outlined.NewReleases, R.string.about_releases, stringResource(R.string.about_releases_sub), "↗") { openUrl(ctx, "$REPO_URL/releases") }
    }
}

/** Acerca de › Código y licencia: código, fallos e ideas, licencia, huella de la firma y créditos. */
@Composable
fun CodeSection() {
    val ctx = LocalContext.current
    var licenseOpen by remember { mutableStateOf(false) }
    Group {
        LinkRow(Icons.Outlined.Code, R.string.about_source, "github.com/oluengo/tansu", "↗") { openUrl(ctx, REPO_URL) }
        HorizontalDivider(color = Ts.colors.line)
        LinkRow(Icons.Outlined.BugReport, R.string.about_bug, stringResource(R.string.about_bug_sub), "↗") { openUrl(ctx, issueUrl(ctx, bug = true)) }
        HorizontalDivider(color = Ts.colors.line)
        LinkRow(Icons.Outlined.Lightbulb, R.string.about_idea, stringResource(R.string.about_idea_sub), "↗") { openUrl(ctx, issueUrl(ctx, bug = false)) }
    }
    Group {
        Text(
            (if (licenseOpen) "▾ " else "▸ ") + stringResource(R.string.about_license_title),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { licenseOpen = !licenseOpen }.padding(vertical = 4.dp),
        )
        Text(stringResource(R.string.about_license_body), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        if (licenseOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                Text(stringResource(R.string.about_warranty), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                Text(
                    MIT_TEXT, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp,
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState()).padding(10.dp),
                )
                if (ctx.resources.configuration.locales[0].language != "en") {
                    Text(stringResource(R.string.about_legal_english), color = Ts.colors.muted, fontSize = 11.sp)
                }
            }
        }
        Text(stringResource(R.string.about_fingerprint), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        Text(SIGN_FP, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, color = Ts.colors.muted)
    }
    io.github.oluengo.tansu.ui.common.SectionLabel(stringResource(R.string.credits_title))
    Group {
        Row(Modifier.fillMaxWidth().clickable { openUrl(ctx, NOSTRICH_URL) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            io.github.oluengo.tansu.ui.common.AppLogo(36.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.credits_nostrich), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.credits_nostrich_sub), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("↗", color = Ts.colors.muted)
        }
    }
}

/** Acerca de › Apoyar al creador ⚡: las mismas direcciones que Usus y Wavestr; copiar y enviar zap. */
@Composable
fun SupportSection() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Group {
        Text(stringResource(R.string.support_body), color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
        val copied = stringResource(R.string.copied)
        DONATIONS.forEachIndexed { i, d ->
            if (i > 0) HorizontalDivider(color = Ts.colors.line)
            val label = stringResource(R.string.copy_address, d.name)
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = label) {
                    clipboard.setText(AnnotatedString(d.address))
                    Toast.makeText(ctx, copied, Toast.LENGTH_SHORT).show()
                }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Iconos monocromos: sin los colores de marca
                Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                    if (d.zap) io.github.oluengo.tansu.ui.common.Glyph("⚡", Ts.colors.muted, 18.dp) else Text(d.symbol, color = Ts.colors.muted, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold)
                    Text(shortAddr(d.address), fontFamily = FontFamily.Monospace, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Outlined.ContentCopy, contentDescription = label, tint = Ts.colors.muted, modifier = Modifier.size(20.dp))
            }
            if (d.zap) androidx.compose.material3.OutlinedButton(
                onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("lightning:" + d.address))) }
                        .onFailure { Toast.makeText(ctx, R.string.support_no_wallet, Toast.LENGTH_LONG).show() }
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            ) { io.github.oluengo.tansu.ui.common.IconText("⚡ " + stringResource(R.string.support_zap)) }
        }
    }
}

private fun shortAddr(a: String) = if (a.length > 24) "${a.take(12)}…${a.takeLast(8)}" else a

@Composable
private fun LinkRow(icon: ImageVector, @StringRes title: Int, sub: String, end: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), fontWeight = FontWeight.SemiBold)
            Text(sub, color = Ts.colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(end, color = Ts.colors.muted)
    }
}
