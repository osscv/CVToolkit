package cv.toolkit.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import cv.toolkit.network.SpeedDirection
import cv.toolkit.network.TestTarget
import cv.toolkit.network.builtInTargets

/** How the speed test was set up last time, which is also what "Auto start" uses. */
data class SpeedTestSetup(
    val target: String = builtInTargets.first().name,
    val direction: SpeedDirection = SpeedDirection.DOWNLOAD,
    val threads: Int = 6,
    val background: Boolean = false,
    val autoStart: Boolean = false,
)

/**
 * Keeps the user's own Speed Test targets and the last setup across app launches.
 * The built-in targets are not stored; they are in [builtInTargets].
 */
object SpeedTestTargetsManager {
    private const val PREF_NAME = "speed_test_prefs"
    private const val KEY_TARGETS = "custom_targets"
    private const val KEY_TARGET = "target"
    private const val KEY_UPLOAD = "upload"
    private const val KEY_THREADS = "threads"
    private const val KEY_BACKGROUND = "background"
    private const val KEY_AUTO_START = "auto_start"

    private val gson = Gson()
    private val listType = object : TypeToken<List<TestTarget>>() {}.type

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): List<TestTarget> {
        val raw = prefs(context).getString(KEY_TARGETS, null) ?: return emptyList()
        return try {
            gson.fromJson<List<TestTarget>>(raw, listType) ?: emptyList()
        } catch (_: JsonParseException) {
            emptyList()
        }
    }

    fun save(context: Context, targets: List<TestTarget>) {
        prefs(context).edit { putString(KEY_TARGETS, gson.toJson(targets, listType)) }
    }

    fun loadSetup(context: Context): SpeedTestSetup {
        val prefs = prefs(context)
        val default = SpeedTestSetup()
        return SpeedTestSetup(
            target = prefs.getString(KEY_TARGET, null) ?: default.target,
            direction = if (prefs.getBoolean(KEY_UPLOAD, false)) SpeedDirection.UPLOAD else SpeedDirection.DOWNLOAD,
            threads = prefs.getInt(KEY_THREADS, default.threads),
            background = prefs.getBoolean(KEY_BACKGROUND, default.background),
            autoStart = prefs.getBoolean(KEY_AUTO_START, default.autoStart),
        )
    }

    fun saveSetup(context: Context, setup: SpeedTestSetup) {
        prefs(context).edit {
            putString(KEY_TARGET, setup.target)
            putBoolean(KEY_UPLOAD, setup.direction == SpeedDirection.UPLOAD)
            putInt(KEY_THREADS, setup.threads)
            putBoolean(KEY_BACKGROUND, setup.background)
            putBoolean(KEY_AUTO_START, setup.autoStart)
        }
    }
}
