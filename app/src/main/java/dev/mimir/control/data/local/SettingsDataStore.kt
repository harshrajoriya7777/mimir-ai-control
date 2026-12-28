package dev.mimir.control.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.AccentPalette
import dev.mimir.control.data.model.ConnectionPathPreference
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mimir_settings")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentPalette: AccentPalette = AccentPalette.AMBER,
    val preferredPath: ConnectionPathPreference = ConnectionPathPreference.AUTO,
    val remindTailscale: Boolean = true,
    val showVaultwarden: Boolean = false,
    val wizardCompleted: Boolean = false,
    val appLockEnabled: Boolean = false,
    val serverLockEnabled: Boolean = false,
    val autoLockTimeoutSeconds: Int = 60,
    val flagSecureSensitive: Boolean = true,
    val ntfyTopic: String = "",
    val ntfyNotificationsEnabled: Boolean = false,
    val updateManifestUrl: String = "",
    val servers: List<ServerProfile> = Defaults.defaultServers,
    val lastDeepTutorWidgetStatus: String = "DeepTutor: Connect to check",
    val lastHermesWidgetStatus: String = "Hermes: Connect to check"
)

class SettingsDataStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val PREFERRED_PATH = stringPreferencesKey("preferred_path")
        val REMIND_TAILSCALE = booleanPreferencesKey("remind_tailscale")
        val SHOW_VAULTWARDEN = booleanPreferencesKey("show_vaultwarden")
        val WIZARD_COMPLETED = booleanPreferencesKey("wizard_completed")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val SERVER_LOCK_ENABLED = booleanPreferencesKey("server_lock_enabled")
        val AUTO_LOCK_TIMEOUT = intPreferencesKey("auto_lock_timeout_seconds")
        val FLAG_SECURE_SENSITIVE = booleanPreferencesKey("flag_secure_sensitive")
        val NTFY_TOPIC = stringPreferencesKey("ntfy_topic")
        val NTFY_ENABLED = booleanPreferencesKey("ntfy_notifications_enabled")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val SERVERS_JSON = stringPreferencesKey("servers_json")
        val WIDGET_DEEPTUTOR = stringPreferencesKey("widget_deeptutor")
        val WIDGET_HERMES = stringPreferencesKey("widget_hermes")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val servers = prefs[Keys.SERVERS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<ServerProfile>>(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: Defaults.defaultServers

        AppSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name)
            }.getOrDefault(ThemeMode.LIGHT),
            accentPalette = runCatching {
                AccentPalette.valueOf(prefs[Keys.ACCENT_PALETTE] ?: AccentPalette.AMBER.name)
            }.getOrDefault(AccentPalette.AMBER),
            preferredPath = runCatching {
                ConnectionPathPreference.valueOf(prefs[Keys.PREFERRED_PATH] ?: ConnectionPathPreference.AUTO.name)
            }.getOrDefault(ConnectionPathPreference.AUTO),
            remindTailscale = prefs[Keys.REMIND_TAILSCALE] ?: true,
            showVaultwarden = prefs[Keys.SHOW_VAULTWARDEN] ?: false,
            wizardCompleted = prefs[Keys.WIZARD_COMPLETED] ?: false,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            serverLockEnabled = prefs[Keys.SERVER_LOCK_ENABLED] ?: false,
            autoLockTimeoutSeconds = prefs[Keys.AUTO_LOCK_TIMEOUT] ?: 60,
            flagSecureSensitive = prefs[Keys.FLAG_SECURE_SENSITIVE] ?: true,
            ntfyTopic = prefs[Keys.NTFY_TOPIC] ?: "",
            ntfyNotificationsEnabled = prefs[Keys.NTFY_ENABLED] ?: false,
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL] ?: "",
            servers = servers,
            lastDeepTutorWidgetStatus = prefs[Keys.WIDGET_DEEPTUTOR] ?: "DeepTutor: Connect to check",
            lastHermesWidgetStatus = prefs[Keys.WIDGET_HERMES] ?: "Hermes: Connect to check"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setPreferredPath(path: ConnectionPathPreference) {
        context.dataStore.edit { it[Keys.PREFERRED_PATH] = path.name }
    }

    suspend fun setRemindTailscale(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMIND_TAILSCALE] = enabled }
    }

    suspend fun setShowVaultwarden(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_VAULTWARDEN] = show }
    }

    suspend fun setWizardCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.WIZARD_COMPLETED] = completed }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setServerLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SERVER_LOCK_ENABLED] = enabled }
    }

    suspend fun setAutoLockTimeoutSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_LOCK_TIMEOUT] = seconds }
    }

    suspend fun setFlagSecureSensitive(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FLAG_SECURE_SENSITIVE] = enabled }
    }

    suspend fun setNtfyConfig(topic: String, enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.NTFY_TOPIC] = topic.trim()
            it[Keys.NTFY_ENABLED] = enabled
        }
    }

    suspend fun setUpdateManifestUrl(url: String) {
        context.dataStore.edit { it[Keys.UPDATE_MANIFEST_URL] = url.trim() }
    }

    suspend fun saveServers(servers: List<ServerProfile>) {
        context.dataStore.edit {
            it[Keys.SERVERS_JSON] = json.encodeToString(servers)
        }
    }

    suspend fun saveWidgetSnapshot(deepTutorText: String, hermesText: String) {
        context.dataStore.edit {
            it[Keys.WIDGET_DEEPTUTOR] = deepTutorText
            it[Keys.WIDGET_HERMES] = hermesText
        }
    }
}
