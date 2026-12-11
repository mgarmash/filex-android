package io.github.mgarmash.filex.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

enum class AppLanguage(val languageTag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    RUSSIAN("ru"),
    TURKISH("tr");

    fun apply() {
        val locales = languageTag?.let(LocaleListCompat::forLanguageTags)
            ?: LocaleListCompat.getEmptyLocaleList()
        AppCompatDelegate.setApplicationLocales(locales)
    }

    companion object {
        fun current(): AppLanguage = fromLanguageTags(AppCompatDelegate.getApplicationLocales().toLanguageTags())

        fun fromLanguageTags(tags: String): AppLanguage {
            val primary = tags.substringBefore(',')
                .substringBefore('-')
                .substringBefore('_')
                .lowercase()
            return when (primary) {
                "en" -> ENGLISH
                "ru" -> RUSSIAN
                "tr" -> TURKISH
                else -> SYSTEM
            }
        }
    }
}
