package dev.computindo.danywhere.data.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

object AppLocaleApplier {
    const val PREFS_NAME = "app_locale"
    const val KEY_LANGUAGE = "language_tag"
    const val LANG_SYSTEM = "system"
    const val LANG_ID = "id"
    const val LANG_EN = "en"

    fun normalizeLanguageTag(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-').orEmpty()
        if (cleaned.isEmpty()) return LANG_SYSTEM
        val primary = cleaned.substringBefore('-')
        return when (primary) {
            LANG_EN -> LANG_EN
            LANG_ID, "in" -> LANG_ID
            else -> LANG_SYSTEM
        }
    }

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val prefs = base.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tag = normalizeLanguageTag(prefs.getString(KEY_LANGUAGE, LANG_SYSTEM))
        if (tag != LANG_ID && tag != LANG_EN) return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    fun apply(activity: Activity, languageTag: String?) {
        val normalized = normalizeLanguageTag(languageTag)
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = normalizeLanguageTag(prefs.getString(KEY_LANGUAGE, LANG_SYSTEM))
        prefs.edit().putString(KEY_LANGUAGE, normalized).apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = activity.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                val locales = if (normalized == LANG_SYSTEM) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(normalized)
                }
                if (localeManager.applicationLocales.toLanguageTags() != locales.toLanguageTags()) {
                    localeManager.applicationLocales = locales
                }
            }
        } else if (previous != normalized) {
            activity.recreate()
        }
    }
}
