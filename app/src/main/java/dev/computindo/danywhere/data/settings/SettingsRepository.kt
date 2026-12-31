package dev.computindo.danywhere.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.computindo.danywhere.download.SaveDestination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "danywhere_settings")

data class AppSettings(
    val serverUrl: String = "",
    val apiKeyCiphertext: String = "",
    val apiKeyIv: String = "",
    val downloadFolder: String = "Download/Danywhere",
    val downloadTreeUri: String = "",
    val autostartConfirmed: Boolean = false,
    val recentsLockedConfirmed: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val browserIncognito: Boolean = false,
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            serverUrl = prefs[KEY_SERVER_URL].orEmpty(),
            apiKeyCiphertext = prefs[KEY_API_KEY_CT].orEmpty(),
            apiKeyIv = prefs[KEY_API_KEY_IV].orEmpty(),
            downloadFolder = prefs[KEY_DOWNLOAD_FOLDER] ?: DEFAULT_DOWNLOAD_FOLDER,
            downloadTreeUri = prefs[KEY_DOWNLOAD_TREE_URI].orEmpty(),
            autostartConfirmed = prefs[KEY_AUTOSTART_CONFIRMED] ?: false,
            recentsLockedConfirmed = prefs[KEY_RECENTS_LOCKED_CONFIRMED] ?: false,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            browserIncognito = prefs[KEY_BROWSER_INCOGNITO] ?: false,
        )
    }

    suspend fun setServerUrl(url: String) {
        dataStore.edit { it[KEY_SERVER_URL] = url.trim().trimEnd('/') }
    }

    suspend fun setEncryptedApiKey(ciphertextB64: String, ivB64: String) {
        dataStore.edit {
            it[KEY_API_KEY_CT] = ciphertextB64
            it[KEY_API_KEY_IV] = ivB64
        }
    }

    suspend fun clearApiKey() {
        dataStore.edit {
            it.remove(KEY_API_KEY_CT)
            it.remove(KEY_API_KEY_IV)
        }
    }

    suspend fun setDownloadFolder(folder: String) {
        dataStore.edit {
            it[KEY_DOWNLOAD_FOLDER] = SaveDestination.normalizeSubfolder(folder)
            it.remove(KEY_DOWNLOAD_TREE_URI)
        }
    }

    suspend fun setDownloadTreeUri(treeUri: String?) {
        dataStore.edit {
            if (treeUri.isNullOrBlank()) {
                it.remove(KEY_DOWNLOAD_TREE_URI)
            } else {
                it[KEY_DOWNLOAD_TREE_URI] = treeUri.trim()
            }
        }
    }

    suspend fun setAutostartConfirmed(confirmed: Boolean) {
        dataStore.edit { it[KEY_AUTOSTART_CONFIRMED] = confirmed }
    }

    suspend fun setRecentsLockedConfirmed(confirmed: Boolean) {
        dataStore.edit { it[KEY_RECENTS_LOCKED_CONFIRMED] = confirmed }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setBrowserIncognito(enabled: Boolean) {
        dataStore.edit { it[KEY_BROWSER_INCOGNITO] = enabled }
    }

    companion object {
        const val DEFAULT_DOWNLOAD_FOLDER = "Download/Danywhere"
        private val KEY_SERVER_URL = stringPreferencesKey("server_url")
        private val KEY_API_KEY_CT = stringPreferencesKey("api_key_ciphertext")
        private val KEY_API_KEY_IV = stringPreferencesKey("api_key_iv")
        private val KEY_DOWNLOAD_FOLDER = stringPreferencesKey("download_folder")
        private val KEY_DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        private val KEY_AUTOSTART_CONFIRMED = booleanPreferencesKey("autostart_confirmed")
        private val KEY_RECENTS_LOCKED_CONFIRMED = booleanPreferencesKey("recents_locked_confirmed")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_BROWSER_INCOGNITO = booleanPreferencesKey("browser_incognito")

        fun create(context: Context): SettingsRepository = SettingsRepository(context.dataStore)
    }
}
