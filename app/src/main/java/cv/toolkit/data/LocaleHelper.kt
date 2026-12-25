package cv.toolkit.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import cv.toolkit.ui.theme.findActivity
import java.util.Locale

object LocaleHelper {
    private const val PREF_NAME = "locale_prefs"
    private const val KEY_LANGUAGE = "selected_language"

    fun getSavedLanguage(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, "system") ?: "system"

    fun wrapContext(context: Context): Context {
        val language = getSavedLanguage(context)
        if (language == "system") return context
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        // Override the locale only. Copying the whole configuration would also freeze the
        // screen size, orientation and font scale at their launch values.
        val override = Configuration()
        override.setLocale(locale)
        override.setLayoutDirection(locale)
        return context.createConfigurationContext(override)
    }

    fun changeLanguage(context: Context, languageTag: String) {
        // Written synchronously: the activity restarts right away and reads it back.
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { putString(KEY_LANGUAGE, languageTag) }
        context.findActivity()?.recreate()
    }
}
