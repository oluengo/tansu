package io.github.oluengo.tansu.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Colores de acento. Índigo, el del icono, por defecto. */
enum class Accent { INDIGO, VIOLET, GREEN, CORAL, RASPBERRY }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.INDIGO,
    /** Relays de Tansu; null = los de serie. */
    val appRelays: List<String>? = null,
    /** Contenido de un archivo: vista visual (true) o código (false). Se recuerda la última elegida. */
    val visual: Boolean = true,
    /** Aviso de versiones nuevas (TAN-008, solo el APK). De serie: no. */
    val updates: Boolean = false,
    /** Ya se preguntó «¿Te aviso de versiones nuevas?» (una sola vez). */
    val updatesAsked: Boolean = false,
    /** Última vez que se miró (ms) y última versión de la que se avisó. */
    val updatesLast: Long = 0,
    val updatesNotified: String? = null,
    /** El bloque propio de Tansu en Ajustes, abierto (de serie, plegado). */
    val settingsTopOpen: Boolean = false,
    /** Fotos de las personas («Sigues», «Te siguen» y cada perfil). De serie, sí. */
    val photos: Boolean = true,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val accent = stringPreferencesKey("accent")
        val relays = stringPreferencesKey("app_relays")
        val view = stringPreferencesKey("content_view")
        val updates = booleanPreferencesKey("updates")
        val updatesAsked = booleanPreferencesKey("updates_asked")
        val updatesLast = longPreferencesKey("updates_last")
        val updatesNotified = stringPreferencesKey("updates_notified")
        val settingsTop = booleanPreferencesKey("settings_top_open")
        val photos = booleanPreferencesKey("people_photos")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            accent = p[K.accent]?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: Accent.INDIGO,
            appRelays = p[K.relays]?.split('\n')?.filter { it.isNotBlank() },
            visual = p[K.view] != "code",
            updates = p[K.updates] ?: false,
            updatesAsked = p[K.updatesAsked] ?: false,
            updatesLast = p[K.updatesLast] ?: 0,
            updatesNotified = p[K.updatesNotified],
            settingsTopOpen = p[K.settingsTop] ?: false,
            photos = p[K.photos] ?: true,
        )
    }

    suspend fun current(): AppSettings = flow.first()

    suspend fun setTheme(mode: ThemeMode) {
        context.dataStore.edit { it[K.theme] = mode.name }
        applyNightMode(mode)
    }

    suspend fun setVisual(v: Boolean) = context.dataStore.edit { it[K.view] = if (v) "visual" else "code" }

    suspend fun setAccent(a: Accent) = context.dataStore.edit { it[K.accent] = a.name }

    suspend fun setUpdates(on: Boolean) = context.dataStore.edit { it[K.updates] = on; it[K.updatesAsked] = true }
    suspend fun setSettingsTopOpen(on: Boolean) = context.dataStore.edit { it[K.settingsTop] = on }
    suspend fun setPhotos(on: Boolean) = context.dataStore.edit { it[K.photos] = on }
    suspend fun setUpdatesAsked() = context.dataStore.edit { it[K.updatesAsked] = true }
    suspend fun setUpdatesLast(ms: Long) = context.dataStore.edit { it[K.updatesLast] = ms }
    suspend fun setUpdatesNotified(v: String) = context.dataStore.edit { it[K.updatesNotified] = v }

    /** null = volver a los de serie. */
    suspend fun setAppRelays(list: List<String>?) = context.dataStore.edit {
        if (list == null) it.remove(K.relays) else it[K.relays] = list.joinToString("\n")
    }

    companion object {
        fun applyNightMode(mode: ThemeMode) {
            AppCompatDelegate.setDefaultNightMode(
                when (mode) {
                    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                }
            )
        }
    }
}

/**
 * Idioma de la app (ca/es/en). Sin elección explícita sigue al dispositivo;
 * si el dispositivo usa otro idioma, Android cae en values/ = inglés.
 */
object AppLanguage {
    /** null = idioma del dispositivo. */
    fun current(): String? {
        val l = AppCompatDelegate.getApplicationLocales()
        return if (l.isEmpty) null else l[0]?.language
    }

    fun set(tag: String?) {
        AppCompatDelegate.setApplicationLocales(
            if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        )
    }
}
