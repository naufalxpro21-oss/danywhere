package dev.computindo.danywhere.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.computindo.danywhere.download.SaveDestination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "danywhere_settings")

enum class ShareActionMode(val key: String) {
    INSTANT_BACKGROUND("instant_background"),
    QUICK_OVERLAY_SHEET("quick_overlay_sheet"),
    OPEN_APP_AUTO_DOWNLOAD("open_app_auto_download"),
    ;

    companion object {
        fun fromKey(raw: String?): ShareActionMode =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) }
                ?: INSTANT_BACKGROUND
    }
}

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
    val adBlockEnabled: Boolean = true,
    val adBlockDefaultMode: String = "optimal",
    val adBlockCosmeticFiltering: Boolean = true,
    val adBlockBlockPopups: Boolean = true,
    val adBlockStrictRedirectGuard: Boolean = true,
    val adBlockBlockThirdPartyCookies: Boolean = true,
    val adBlockFilterListIds: String = "",
    val adBlockCustomFilterUrls: String = "",
    val adBlockConfigJson: String = "",
    val adBlockCustomBlocked: String = "",
    val adBlockCustomAllowed: String = "",
    val appLanguage: String = AppLocaleApplier.LANG_SYSTEM,
    val shareActionMode: ShareActionMode = ShareActionMode.INSTANT_BACKGROUND,
    val autoCheckUpdatesEnabled: Boolean = true,
    val lastUpdateCheckAt: Long = 0L,
    val lastNotifiedVersion: String = "",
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
            adBlockEnabled = prefs[KEY_ADBLOCK_ENABLED] ?: true,
            adBlockDefaultMode = prefs[KEY_ADBLOCK_DEFAULT_MODE] ?: "optimal",
            adBlockCosmeticFiltering = prefs[KEY_ADBLOCK_COSMETIC] ?: true,
            adBlockBlockPopups = prefs[KEY_ADBLOCK_POPUPS] ?: true,
            adBlockStrictRedirectGuard = prefs[KEY_ADBLOCK_STRICT_REDIRECT] ?: true,
            adBlockBlockThirdPartyCookies = prefs[KEY_ADBLOCK_BLOCK_3P_COOKIES] ?: true,
            adBlockFilterListIds = prefs[KEY_ADBLOCK_FILTER_LIST_IDS].orEmpty(),
            adBlockCustomFilterUrls = prefs[KEY_ADBLOCK_CUSTOM_FILTER_URLS].orEmpty(),
            adBlockConfigJson = prefs[KEY_ADBLOCK_CONFIG_JSON].orEmpty(),
            adBlockCustomBlocked = prefs[KEY_ADBLOCK_CUSTOM_BLOCKED].orEmpty(),
            adBlockCustomAllowed = prefs[KEY_ADBLOCK_CUSTOM_ALLOWED].orEmpty(),
            appLanguage = AppLocaleApplier.normalizeLanguageTag(prefs[KEY_APP_LANGUAGE]),
            shareActionMode = ShareActionMode.fromKey(prefs[KEY_SHARE_ACTION_MODE]),
            autoCheckUpdatesEnabled = prefs[KEY_AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckAt = prefs[KEY_LAST_UPDATE_CHECK_AT] ?: 0L,
            lastNotifiedVersion = prefs[KEY_LAST_NOTIFIED_VERSION].orEmpty(),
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

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ADBLOCK_ENABLED] = enabled }
    }

    suspend fun setAdBlockDefaultMode(modeKey: String) {
        dataStore.edit { it[KEY_ADBLOCK_DEFAULT_MODE] = modeKey.trim().lowercase() }
    }

    suspend fun setAdBlockCosmeticFiltering(enabled: Boolean) {
        dataStore.edit { it[KEY_ADBLOCK_COSMETIC] = enabled }
    }

    suspend fun setAdBlockBlockPopups(enabled: Boolean) {
        dataStore.edit { it[KEY_ADBLOCK_POPUPS] = enabled }
    }

    suspend fun setAdBlockStrictRedirectGuard(enabled: Boolean) {
        dataStore.edit { it[KEY_ADBLOCK_STRICT_REDIRECT] = enabled }
    }

    suspend fun setAdBlockBlockThirdPartyCookies(enabled: Boolean) {
        dataStore.edit { it[KEY_ADBLOCK_BLOCK_3P_COOKIES] = enabled }
    }

    suspend fun setAdBlockFilterListIds(idsCsv: String) {
        dataStore.edit { it[KEY_ADBLOCK_FILTER_LIST_IDS] = idsCsv.trim() }
    }

    suspend fun setAdBlockCustomFilterUrls(raw: String) {
        dataStore.edit { it[KEY_ADBLOCK_CUSTOM_FILTER_URLS] = raw.trim() }
    }

    suspend fun setAdBlockConfigJson(json: String) {
        dataStore.edit { it[KEY_ADBLOCK_CONFIG_JSON] = json.trim() }
    }

    suspend fun setAdBlockCustomBlocked(raw: String) {
        dataStore.edit { it[KEY_ADBLOCK_CUSTOM_BLOCKED] = raw.trim() }
    }

    suspend fun setAdBlockCustomAllowed(raw: String) {
        dataStore.edit { it[KEY_ADBLOCK_CUSTOM_ALLOWED] = raw.trim() }
    }

    suspend fun setAppLanguage(tag: String) {
        dataStore.edit { it[KEY_APP_LANGUAGE] = AppLocaleApplier.normalizeLanguageTag(tag) }
    }

    suspend fun setShareActionMode(mode: ShareActionMode) {
        dataStore.edit { it[KEY_SHARE_ACTION_MODE] = mode.key }
    }

    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setLastUpdateCheckAt(timestampMs: Long) {
        dataStore.edit { it[KEY_LAST_UPDATE_CHECK_AT] = timestampMs }
    }

    suspend fun setLastNotifiedVersion(versionTag: String) {
        dataStore.edit { it[KEY_LAST_NOTIFIED_VERSION] = versionTag.trim() }
    }

    suspend fun resetAdBlockDefaults() {
        dataStore.edit {
            it[KEY_ADBLOCK_ENABLED] = true
            it[KEY_ADBLOCK_DEFAULT_MODE] = "optimal"
            it[KEY_ADBLOCK_COSMETIC] = true
            it[KEY_ADBLOCK_POPUPS] = true
            it[KEY_ADBLOCK_STRICT_REDIRECT] = true
            it[KEY_ADBLOCK_BLOCK_3P_COOKIES] = true
            it.remove(KEY_ADBLOCK_FILTER_LIST_IDS)
            it.remove(KEY_ADBLOCK_CUSTOM_FILTER_URLS)
            it.remove(KEY_ADBLOCK_CONFIG_JSON)
            it.remove(KEY_ADBLOCK_CUSTOM_BLOCKED)
            it.remove(KEY_ADBLOCK_CUSTOM_ALLOWED)
        }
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
        private val KEY_ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
        private val KEY_ADBLOCK_DEFAULT_MODE = stringPreferencesKey("adblock_default_mode")
        private val KEY_ADBLOCK_COSMETIC = booleanPreferencesKey("adblock_cosmetic")
        private val KEY_ADBLOCK_POPUPS = booleanPreferencesKey("adblock_popups")
        private val KEY_ADBLOCK_STRICT_REDIRECT = booleanPreferencesKey("adblock_strict_redirect")
        private val KEY_ADBLOCK_BLOCK_3P_COOKIES = booleanPreferencesKey("adblock_block_3p_cookies")
        private val KEY_ADBLOCK_FILTER_LIST_IDS = stringPreferencesKey("adblock_filter_list_ids")
        private val KEY_ADBLOCK_CUSTOM_FILTER_URLS = stringPreferencesKey("adblock_custom_filter_urls")
        private val KEY_ADBLOCK_CONFIG_JSON = stringPreferencesKey("adblock_config_json")
        private val KEY_ADBLOCK_CUSTOM_BLOCKED = stringPreferencesKey("adblock_custom_blocked")
        private val KEY_ADBLOCK_CUSTOM_ALLOWED = stringPreferencesKey("adblock_custom_allowed")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_SHARE_ACTION_MODE = stringPreferencesKey("share_action_mode")
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        private val KEY_LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        private val KEY_LAST_NOTIFIED_VERSION = stringPreferencesKey("last_notified_version")

        fun create(context: Context): SettingsRepository = SettingsRepository(context.dataStore)
    }
}
