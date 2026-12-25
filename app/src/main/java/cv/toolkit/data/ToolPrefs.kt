package cv.toolkit.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** Pinned and recently opened tools, by route. Observable, and saved across launches. */
class ToolPrefs private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("tool_prefs", Context.MODE_PRIVATE)

    var pinned by mutableStateOf(read(KEY_PINNED))
        private set

    var recent by mutableStateOf(read(KEY_RECENT))
        private set

    fun isPinned(route: String) = route in pinned

    fun togglePin(route: String) {
        pinned = if (route in pinned) pinned - route else pinned + route
        write(KEY_PINNED, pinned)
    }

    fun recordOpened(route: String) {
        if (recent.firstOrNull() == route) return
        recent = (listOf(route) + (recent - route)).take(MAX_RECENT)
        write(KEY_RECENT, recent)
    }

    private fun read(key: String) = prefs.getString(key, null)?.split(',')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun write(key: String, routes: List<String>) = prefs.edit { putString(key, routes.joinToString(",")) }

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_RECENT = "recent"
        const val MAX_RECENT = 6

        @Volatile private var instance: ToolPrefs? = null

        fun get(context: Context): ToolPrefs = instance ?: synchronized(this) {
            instance ?: ToolPrefs(context.applicationContext).also { instance = it }
        }
    }
}
