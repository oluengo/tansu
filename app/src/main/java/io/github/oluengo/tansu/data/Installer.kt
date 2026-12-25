package io.github.oluengo.tansu.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import io.github.oluengo.tansu.container
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Actualizar dentro de la app (Oscar, 25-12-2026), con el mismo método que Mimamori: descarga el APK de la release
 * (de GitHub, el de su canal) en la caché de la app, comprueba que lo firma el mismo certificado que la app instalada
 * (y su SHA-256, si la release lo publica) y se lo pasa a Android, que pide confirmación. Nunca se instala sola.
 * El archivo se borra al terminar o al fallar. El permiso «Instalar apps desconocidas» solo se pide al pulsar «Actualizar».
 */
class Installer(private val context: Context, http: OkHttpClient, private val scope: CoroutineScope) {
    enum class Phase { INFO, NO_PERMISSION, DOWNLOADING, VERIFYING, CONFIRM, FAILED }
    enum class Error { SIGNATURE, OFFLINE, OTHER }

    data class State(
        val release: Updates.Release? = null,
        val phase: Phase = Phase.INFO,
        val progress: Int? = null,
        val error: Error? = null,
        /** La firma (y el SHA-256) ya se comprobaron. */
        val verified: Boolean = false,
        /** La confirmación de Android, esperando a que la abra la pantalla. */
        val confirm: Intent? = null,
    )

    private val http = http.newBuilder().readTimeout(60, TimeUnit.SECONDS).callTimeout(15, TimeUnit.MINUTES).build()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val folder get() = File(context.cacheDir, "updates")

    /** Solo para las pruebas: deja pasar un APK de la misma versión (la propia app). */
    @VisibleForTesting var allowSameVersion = false
    /** Solo para las pruebas: no se lo pasa a Android (no reinstala la app mientras se prueba). */
    @VisibleForTesting var dryRun = false

    /** Abre «Actualizar a X» (sin descargar nada todavía). */
    fun open(release: Updates.Release) {
        if (_state.value.release != null && _state.value.phase in setOf(Phase.DOWNLOADING, Phase.VERIFYING)) return
        _state.value = State(release = release)
    }

    /** «Ahora no» o cerrar. */
    fun close() {
        if (_state.value.phase in setOf(Phase.DOWNLOADING, Phase.VERIFYING)) return
        clean(); _state.value = State()
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** La pantalla de Android para dar el permiso a Tansu (solo la primera vez). */
    fun permissionIntent(): Intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))

    /** «Actualizar»: sin permiso, explica y espera; con permiso, descarga, comprueba y pasa a Android. */
    fun start() {
        val rel = _state.value.release ?: return
        if (_state.value.phase in setOf(Phase.DOWNLOADING, Phase.VERIFYING, Phase.CONFIRM)) return
        if (!canInstall()) { _state.update { it.copy(phase = Phase.NO_PERMISSION, error = null) }; return }
        val url = rel.apk ?: run { fail(Error.OTHER); return }
        _state.update { it.copy(phase = Phase.DOWNLOADING, progress = 0, error = null, verified = false) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = download(url)
                    _state.update { it.copy(phase = Phase.VERIFYING, progress = null) }
                    verify(file, rel.sha256)
                    _state.update { it.copy(verified = true) }
                    if (dryRun) { clean(); _state.update { it.copy(phase = Phase.CONFIRM) } } else commit(file)
                }
            } catch (e: CancellationException) { clean(); throw e }
            catch (e: SecurityException) { Log.w(TAG, "Firma distinta", e); fail(Error.SIGNATURE) }
            catch (e: IOException) { Log.w(TAG, "Sin conexión", e); fail(if (e is NotInstallable) Error.OTHER else Error.OFFLINE) }
            catch (e: Exception) { Log.w(TAG, "No se puede actualizar", e); fail(Error.OTHER) }
        }
    }

    /** Al volver de los ajustes de Android: si ya hay permiso, sigue. */
    fun resumed() { if (_state.value.phase == Phase.NO_PERMISSION && canInstall()) start() }

    internal fun ask(intent: Intent) = _state.update { it.copy(phase = Phase.CONFIRM, confirm = intent) }
    fun asked() = _state.update { it.copy(confirm = null) }
    internal fun aborted() { clean(); _state.update { it.copy(phase = Phase.INFO, progress = null, confirm = null, error = null, verified = false) } }
    internal fun refused() = fail(Error.SIGNATURE)
    internal fun finished(ok: Boolean) { clean(); if (ok) _state.value = State() else fail(Error.OTHER) }

    private fun fail(e: Error) { clean(); _state.update { it.copy(phase = Phase.FAILED, error = e, progress = null, confirm = null) } }
    private fun clean() { runCatching { folder.deleteRecursively() } }

    private class NotInstallable(msg: String) : IOException(msg)

    private fun download(url: String): File {
        val dir = folder.apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "tansu.apk")
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("download answered ${r.code}")
            val body = r.body ?: throw IOException("empty")
            val size = body.contentLength()
            file.outputStream().use { out ->
                val input = body.byteStream()
                val buf = ByteArray(64 * 1024)
                var got = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); got += n
                    if (size > 0) _state.update { it.copy(progress = (got * 100 / size).toInt()) }
                }
                if (size > 0 && got != size) throw IOException("incomplete download")
            }
        }
        return file
    }

    /** Android vuelve a comprobar la firma al instalar; esto para antes y lo dice claro. */
    private fun verify(file: File, sha256: String?) {
        val pm = context.packageManager
        // Las dos marcas: en algunos Android, el APK sin instalar solo trae la firma por la antigua
        @Suppress("DEPRECATION") val flags = PackageManager.GET_SIGNATURES or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: throw NotInstallable("not an app")
        val own = pm.getPackageInfo(context.packageName, flags)
        if (apk.packageName != context.packageName) throw SecurityException("another app: ${apk.packageName}")
        if (!Updates.signatureOk(signers(own), signers(apk))) throw SecurityException("signed with another key: ${signers(own)} / ${signers(apk)}")
        if (!Updates.digestOk(sha256, sha256Of(file))) throw SecurityException("SHA-256 does not match the release")
        val newer = PackageInfoCompat.getLongVersionCode(apk) > PackageInfoCompat.getLongVersionCode(own)
        if (!newer && !(allowSameVersion && PackageInfoCompat.getLongVersionCode(apk) == PackageInfoCompat.getLongVersionCode(own))) throw NotInstallable("not newer")
    }

    private fun signers(info: PackageInfo): Set<String> {
        @Suppress("DEPRECATION") val sigs = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else null)?.takeIf { it.isNotEmpty() } ?: info.signatures
        return sigs.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buf = ByteArray(64 * 1024); while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return hex(md.digest())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun commit(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        // Nunca sola: Android siempre pide confirmación
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("tansu", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            // Android ya tiene su copia: el archivo de la caché se borra ya
            clean()
            val answer = Intent(context, UpdateReceiver::class.java).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            session.commit(PendingIntent.getBroadcast(context, id, answer, flags).intentSender)
        }
    }

    companion object { private const val TAG = "TansuUpdate" }
}

/** Las respuestas de Android mientras instala la actualización. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val inst = context.container.installer
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let(inst::ask) ?: inst.finished(false)
            PackageInstaller.STATUS_SUCCESS -> inst.finished(true)
            // Cancelado en la confirmación de Android: vuelve a «Actualizar a X», sin error
            PackageInstaller.STATUS_FAILURE_ABORTED -> inst.aborted()
            // Android tampoco la acepta por la firma
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> inst.refused()
            else -> { Log.w("TansuUpdate", "Rechazada: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"); inst.finished(false) }
        }
    }
}
