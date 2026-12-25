package io.github.oluengo.tansu.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.oluengo.tansu.BuildConfig
import io.github.oluengo.tansu.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Aviso de versiones nuevas (TAN-008). Solo con el aviso activado, como mucho una vez al día y al abrir la app;
 * nunca en segundo plano. Tiempo de espera corto y sin reintentos: nunca bloquea la app. Solo se conecta a
 * api.github.com y no envía ningún dato del usuario. No descarga ni instala nada.
 */
class UpdateChecker(private val context: Context, http: OkHttpClient, private val settings: SettingsRepository) {
    sealed interface Result {
        data class New(val release: Updates.Release) : Result
        data class UpToDate(val version: String) : Result
        data object Offline : Result
    }

    private val http = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    val installed: String get() = BuildConfig.VERSION_NAME
    val beta: Boolean get() = BuildConfig.BETA

    /** Aviso dentro de la app cuando no hay permiso de notificaciones. */
    private val _inApp = MutableStateFlow<Updates.Release?>(null)
    val inApp: StateFlow<Updates.Release?> = _inApp.asStateFlow()
    fun dismissInApp() { _inApp.value = null }

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(if (beta) Updates.BETA_URL else Updates.STABLE_URL).header("Accept", "application/vnd.github+json").build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext Result.Offline
                val rel = Updates.parse(r.body?.string().orEmpty(), beta) ?: return@withContext Result.Offline
                if (Updates.newer(rel.version, installed)) Result.New(rel) else Result.UpToDate(installed.substringBefore("-debug"))
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { Result.Offline }
    }

    /** Al abrir la app: mira si toca y, si hay versión nueva de la que aún no se avisó, avisa una vez. */
    fun onOpen(scope: CoroutineScope) {
        scope.launch {
            val s = settings.current()
            val now = System.currentTimeMillis()
            if (!Updates.due(s.updates, s.updatesLast, now)) return@launch
            settings.setUpdatesLast(now)
            val r = check() as? Result.New ?: return@launch
            if (s.updatesNotified == r.release.version) return@launch
            settings.setUpdatesNotified(r.release.version)
            if (!notify(r.release)) _inApp.value = r.release
        }
    }

    fun canNotify(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Notificación «Tansu X disponible»: al tocarla, la página de esa release en el navegador. */
    private fun notify(rel: Updates.Release): Boolean {
        if (!canNotify() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.upd_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(Intent.ACTION_VIEW, Uri.parse(rel.url)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle(context.getString(R.string.upd_notif_title, rel.version))
            .setContentText(context.getString(R.string.upd_notif_body, installed.substringBefore("-debug")))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.upd_notif_body, installed.substringBefore("-debug"))))
            .setContentIntent(open).setAutoCancel(true).build()
        return runCatching { nm.notify(ID, n); true }.getOrDefault(false)
    }

    private companion object { const val CHANNEL = "updates"; const val ID = 5 }
}
