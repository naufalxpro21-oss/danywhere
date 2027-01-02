package dev.computindo.danywhere

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.computindo.danywhere.data.settings.AppLocaleApplier
import dev.computindo.danywhere.data.settings.AppSettings
import dev.computindo.danywhere.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private class FakePreferencesDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

class SettingsLocaleTest {

    @Test
    fun normalizeLanguageTagMapsKnownTagsAndFallsBackToSystem() {
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag(null))
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag(""))
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag("   "))
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag("system"))
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag("fr"))
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppLocaleApplier.normalizeLanguageTag("unknown"))
        assertEquals(AppLocaleApplier.LANG_EN, AppLocaleApplier.normalizeLanguageTag("en"))
        assertEquals(AppLocaleApplier.LANG_EN, AppLocaleApplier.normalizeLanguageTag("EN-us"))
        assertEquals(AppLocaleApplier.LANG_EN, AppLocaleApplier.normalizeLanguageTag("  en_GB  "))
        assertEquals(AppLocaleApplier.LANG_ID, AppLocaleApplier.normalizeLanguageTag("id"))
        assertEquals(AppLocaleApplier.LANG_ID, AppLocaleApplier.normalizeLanguageTag("ID-id"))
        assertEquals(AppLocaleApplier.LANG_ID, AppLocaleApplier.normalizeLanguageTag("in"))
        assertEquals(AppLocaleApplier.LANG_ID, AppLocaleApplier.normalizeLanguageTag("IN"))
        assertEquals(AppLocaleApplier.LANG_ID, AppLocaleApplier.normalizeLanguageTag("in-ID"))
    }

    @Test
    fun settingsRepositoryDefaultsToSystemAndPersistsNormalizedLanguage() = runTest {
        assertEquals(AppLocaleApplier.LANG_SYSTEM, AppSettings().appLanguage)

        val repo = SettingsRepository(FakePreferencesDataStore())
        assertEquals(AppLocaleApplier.LANG_SYSTEM, repo.settings.first().appLanguage)

        repo.setAppLanguage("in")
        assertEquals(AppLocaleApplier.LANG_ID, repo.settings.first().appLanguage)

        repo.setAppLanguage("EN-US")
        assertEquals(AppLocaleApplier.LANG_EN, repo.settings.first().appLanguage)

        repo.setAppLanguage("unsupported")
        assertEquals(AppLocaleApplier.LANG_SYSTEM, repo.settings.first().appLanguage)
    }
}
