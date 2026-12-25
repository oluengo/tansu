package io.github.oluengo.tansu

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.oluengo.tansu.data.Installer
import io.github.oluengo.tansu.data.Updates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Actualizar dentro de la app (Oscar, 25-12-2026): firma igual (sigue), firma distinta (se para), sin permiso
 * (explica y abre los ajustes) y sin conexión. El «APK nuevo» es la propia app (misma firma), servido desde el emulador.
 */
@RunWith(AndroidJUnit4::class)
class UpdateTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val c = (ctx.applicationContext as TansuApp).container
    private val apk = File(ctx.applicationInfo.sourceDir)
    private val server = ServerSocket(0)

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    s.use { sock ->
                        sock.getInputStream().bufferedReader().let { r -> while (r.readLine()?.isNotEmpty() == true) Unit }
                        val out = sock.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.android.package-archive\r\nContent-Length: ${apk.length()}\r\nConnection: close\r\n\r\n".toByteArray())
                        apk.inputStream().use { it.copyTo(out) }; out.flush()
                    }
                }
            }
        }
    }

    init { c.installer.dryRun = true }

    @After fun end() { waitFor(20_000) { it.phase != Installer.Phase.DOWNLOADING && it.phase != Installer.Phase.VERIFYING }
        ins.runOnMainSync { c.installer.close() }
        endRest() }
    private fun endRest() { runCatching { server.close() }; c.installer.allowSameVersion = false; c.installer.dryRun = false; c.installer.close(); appop("default") }

    /** Da o quita «Instalar apps desconocidas» y espera a que Android lo aplique (leer la salida hace esperar al comando). */
    private fun appop(mode: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("appops set ${ctx.packageName} REQUEST_INSTALL_PACKAGES $mode")).use { it.readBytes() }
        if (mode == "default") return
        val want = mode == "allow"; val t0 = System.currentTimeMillis()
        while (c.installer.canInstall() != want && System.currentTimeMillis() - t0 < 10_000) Thread.sleep(200)
        assertEquals("permiso «Instalar apps desconocidas» = $mode", want, c.installer.canInstall())
    }

    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    private fun rel(sha256: String? = null, url: String = "http://127.0.0.1:${server.localPort}/tansu.apk") =
        Updates.Release("9.9.9", "https://github.com/oluengo/tansu/releases/tag/v9.9.9", url, apk.length(), sha256)

    private fun waitFor(ms: Long = 30_000, ok: (Installer.State) -> Boolean): Installer.State {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < ms) { val s = c.installer.state.value; if (ok(s)) return s; Thread.sleep(200) }
        return c.installer.state.value
    }

    private fun cacheEmpty() = File(ctx.cacheDir, "updates").listFiles().isNullOrEmpty()

    private fun start(r: Updates.Release) = ins.runOnMainSync { c.installer.open(r); c.installer.start() }

    @Test fun firmaIgualSigue() {
        appop("allow"); c.installer.allowSameVersion = true
        start(rel(sha256 = sha(apk)))
        val s = waitFor { it.verified || it.phase == Installer.Phase.FAILED }
        assertTrue("la firma y el SHA-256 coinciden: sigue (${s.phase} ${s.error})", s.verified)
        assertEquals(Installer.Phase.CONFIRM, waitFor { it.phase == Installer.Phase.CONFIRM }.phase)
        assertTrue("el APK se borra de la caché", cacheEmpty())
    }

    @Test fun firmaDistintaSePara() {
        appop("allow"); c.installer.allowSameVersion = true
        start(rel(sha256 = "00".repeat(32)))
        val s = waitFor { it.phase == Installer.Phase.FAILED }
        assertEquals(Installer.Error.SIGNATURE, s.error); assertFalse(s.verified)
        assertTrue("el APK se borra", cacheEmpty())
        assertEquals("La firma no coincide. No se instala.", ctx.createConfigurationContext(android.content.res.Configuration(ctx.resources.configuration).apply { setLocale(java.util.Locale("es")) }).getString(R.string.ui_bad_sig))
    }

    @Test fun sinPermisoExplicaYAbreLosAjustes() {
        appop("deny")
        start(rel())
        assertEquals(Installer.Phase.NO_PERMISSION, c.installer.state.value.phase)
        val i = c.installer.permissionIntent()
        assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, i.action)
        assertEquals("package:${ctx.packageName}", i.dataString)
        assertTrue("Android tiene la pantalla de ajustes", ctx.packageManager.queryIntentActivities(i, 0).isNotEmpty())
        assertTrue("no se ha descargado nada", cacheEmpty())
    }

    @Test fun sinConexion() {
        appop("allow")
        val closed = ServerSocket(0).let { val p = it.localPort; it.close(); p }
        start(rel(url = "http://127.0.0.1:$closed/tansu.apk"))
        val s = waitFor { it.phase == Installer.Phase.FAILED }
        assertEquals(Installer.Error.OFFLINE, s.error)
        assertTrue(cacheEmpty())
    }
}
