package io.github.oluengo.tansu

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.SemanticsMatcher
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.oluengo.tansu.data.Account
import io.github.oluengo.tansu.data.Method
import io.github.oluengo.tansu.nostr.RelayPool
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Prueba de pantallas (workflow «Pantallas»): una cuenta de prueba de solo lectura contra dos relés de prueba
 * en el ordenador del emulador (scripts/ui/relay.py, datos de scripts/ui/seed.mjs). Recorre las pantallas de las
 * demos y guarda una captura de cada una en Android/data/<app>/files/shots.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    /** Textos en castellano, como la app (idioma de la app puesto a «es» antes de abrirla). */
    private val ctx = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply { setLocale(java.util.Locale("es")) })
    private val shots = File(app.getExternalFilesDir(null), "shots").apply { deleteRecursively(); mkdirs() }
    private fun s(id: Int, vararg a: Any) = ctx.getString(id, *a)

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(600)
        // Toda la pantalla (también menús y diálogos, que van en otra ventana)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: compose.onRoot().captureToImage().asAndroidBitmap()
        File(shots, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(m: SemanticsMatcher, ms: Long = 30_000) =
        compose.waitUntil(ms) { compose.onAllNodes(m, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun text(t: String, sub: Boolean = true) = hasText(t, substring = sub)

    private fun tap(m: SemanticsMatcher) {
        waitFor(m)
        val n = compose.onAllNodes(m, useUnmergedTree = true)[0]
        runCatching { n.performScrollTo() }
        n.performClick()
        compose.waitForIdle()
    }

    private fun back() = tap(hasContentDescription(s(R.string.back)))

    @Test fun pantallas() {
        try { recorrido() } catch (t: Throwable) {
            runCatching { android.util.Log.e("TansuTest", compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 40)) }
            runCatching { shot("zz-fallo") }
            throw t
        }
    }

    private fun recorrido() {
        val relays = listOf(RELAY_A, RELAY_B)
        val c = app.container
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("es"))
        }
        runBlocking { c.settings.setAppRelays(relays); c.settings.setUpdatesAsked() }
        RelayPool.DEFAULT = relays
        c.accounts.add(Account(PK, Method.READ_ONLY, label = "oscar"))
        ActivityScenario.launch(MainActivity::class.java)

        waitFor(text("Wavestr")); shot("01-datos")
        // TAN-012: la copia nueva de Usus es un solo dato, con sus partes y el resto aparte
        tap(text("Usus")); waitFor(text("p/oscar/rut")); compose.onAllNodes(text("0000beef", false)).assertCountEquals(0); shot("01b-usus")
        tap(text("p/oscar/rut")); waitFor(hasTestTag("leftovers")); shot("01c-restos")
        back(); back(); waitFor(text("Wavestr"))

        tap(text(s(R.string.tab_activity), false)); waitFor(text(s(R.string.act_f_notes), false)); shot("02-actividad")
        tap(text(s(R.string.act_f_notes), false)); waitFor(text("Primera nota")); waitFor(text("@ana (npub1")); shot("03-notas")
        tap(text("Primera nota")); waitFor(text(s(R.string.det_details), false)); shot("04-ficha-contenido")
        tap(text(s(R.string.f_relays))); shot("05-ficha-reles")
        tap(text(s(R.string.f_replies))); waitFor(text("Me gusta mucho")); shot("06-ficha-respuestas")
        back(); back()
        // «Sigues» y «Te siguen»
        fun toAct(tag: String) { waitFor(text(s(R.string.act_f_notes), false)); compose.onAllNodes(hasScrollAction(), useUnmergedTree = true)[0].performScrollToNode(hasTestTag(tag)); tap(hasTestTag(tag)) }
        // Zaps recibidos
        toAct("act_zapsin"); waitFor(text("21 sats")); waitFor(text("¡Buen post!")); waitFor(text("@ana (npub1")); shot("06a-zaps-recibidos")
        back()
        // 1.500 personas: tiene que cargar los nombres sin cerrarse ni bloquearse
        toAct("act_follows"); waitFor(text("@ana (npub1")); waitFor(text("@persona 0000"), 60_000); shot("06b-sigues")
        compose.onAllNodes(hasScrollAction(), useUnmergedTree = true)[0].performScrollToNode(hasText("@persona 0400", substring = true)); shot("06b2-sigues-abajo")
        compose.onAllNodes(hasScrollAction(), useUnmergedTree = true)[0].performScrollToNode(hasText("@ana (npub1", substring = true))
        tap(text("@ana (npub1")); waitFor(hasContentDescription(s(R.string.pp_open_app))); waitFor(text(s(R.string.pp_mutual_long))); waitFor(text(s(R.string.pp_rw), false)); waitFor(text("ana@getalby.com")); shot("06c-persona")
        back()
        // ⋮ de «Sigues»: copia, restaurar, versiones, guardar en el dispositivo y .csv
        tap(hasTestTag("pp_more")); waitFor(hasTestTag("fv_versions")); shot("06e-menu-sigues")
        tap(hasTestTag("fv_device")); compose.waitForIdle()
        tap(hasTestTag("pp_more")); tap(hasTestTag("fv_versions")); waitFor(text(s(R.string.fv_on_device))); waitFor(text("+1")); shot("06f-versiones")
        tap(text("+1")); waitFor(text(s(R.string.fv_readonly), false)); shot("06g-version")
        back(); back(); back()
        toAct("act_followers"); waitFor(text("≈ 902"), 60_000)
        tap(text(s(R.string.pp_c_notfollowed))); waitFor(text(s(R.string.pp_notfollowed_one))); waitFor(hasTestTag("fol_saved")); shot("06d-te-siguen")
        back()

        tap(text(s(R.string.tab_relays), false)); waitFor(text("10.0.2.2")); shot("07-reles")
        tap(text(s(R.string.tab_tools), false)); waitFor(text(s(R.string.tl_export), false)); shot("08-herramientas")
        // TAN-007: actividad que quizá no es tuya (cuenta de solo lectura: sin «Mis apps»)
        tap(text(s(R.string.tl_sus, "").trimEnd(' ', '·'))); waitFor(text(s(R.string.sus_intro), false)); shot("09-quiza-no-es-tuya")
        back()
        tap(text(s(R.string.tab_data), false)); waitFor(text("Wavestr"))
        tap(hasContentDescription(s(R.string.settings))); waitFor(text(s(R.string.acc_switch), false)); shot("10-menu")
        tap(text(s(R.string.settings), false)); waitFor(text(s(R.string.set_updates), false)); shot("11-ajustes")
        tap(text("▸ " + s(R.string.set_tansu))); waitFor(text(s(R.string.accounts), false)); shot("11b-ajustes-abierto")
        tap(text(s(R.string.set_updates), false)); waitFor(text(s(R.string.upd_toggle), false)); shot("12-actualizaciones")
        back()
        tap(text(s(R.string.set_privacy), false)); waitFor(text(s(R.string.priv_never), false)); shot("13-privacidad")
        back()
        tap(text(s(R.string.set_support), false)); waitFor(text(s(R.string.support_zap), true)); shot("14-apoyar")
        // Actualizar dentro de la app: «Actualizar a X» y, sin permiso, la explicación
        android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("appops set ${app.packageName} REQUEST_INSTALL_PACKAGES deny")).use { it.readBytes() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            c.installer.open(io.github.oluengo.tansu.data.Updates.Release("0.6.0", "https://github.com/oluengo/tansu/releases/tag/v0.6.0", "https://github.com/oluengo/tansu/releases/download/v0.6.0/tansu-0.6.0.apk", 2_516_763, null))
        }
        waitFor(text(s(R.string.ui_step1), false)); shot("15-actualizar")
        tap(text(s(R.string.ui_update), false)); waitFor(text(s(R.string.ui_perm_open), false)); shot("15b-actualizar-permiso")
        tap(text(s(R.string.ui_later), false))
    }

    companion object {
        const val RELAY_A = "ws://10.0.2.2:7777"
        const val RELAY_B = "ws://10.0.2.2:7778"
        /** Cuenta de prueba de scripts/ui/seed.mjs (clave 0x7f…). */
        const val PK = "142715675faf8da1ecc4d51e0b9e539fa0d52fdd96ed60dbe99adb15d6b05ad9"
    }
}
