package cv.toolkit.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** Appearance settings. Observable, so a change applies at once without restarting the activity. */
object ThemeHelper {
    private const val PREF_NAME = "theme_prefs"
    private const val KEY_THEME = "selected_theme"
    private const val KEY_DYNAMIC = "dynamic_color"

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    var theme by mutableStateOf(THEME_SYSTEM)
        private set

    var dynamicColor by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        theme = prefs.getString(KEY_THEME, THEME_SYSTEM) ?: THEME_SYSTEM
        dynamicColor = prefs.getBoolean(KEY_DYNAMIC, false)
    }

    fun saveTheme(context: Context, value: String) {
        theme = value
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit { putString(KEY_THEME, value) }
    }

    fun saveDynamicColor(context: Context, value: Boolean) {
        dynamicColor = value
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit { putBoolean(KEY_DYNAMIC, value) }
    }
}
