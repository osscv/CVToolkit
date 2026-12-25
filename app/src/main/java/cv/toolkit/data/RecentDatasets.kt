package cv.toolkit.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.edit

data class RecentDataset(val id: String, val title: String)

/** Datasets opened last in each catalogue, newest first. Observable, and saved across launches. */
class RecentDatasets private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("recent_datasets", Context.MODE_PRIVATE)
    private val lists = mutableStateMapOf<String, List<RecentDataset>>()

    init {
        prefs.all.forEach { (catalogue, saved) -> lists[catalogue] = decode(saved as? String ?: "") }
    }

    operator fun get(catalogue: String): List<RecentDataset> = lists[catalogue].orEmpty()

    fun add(catalogue: String, id: String, title: String) {
        val list = (listOf(RecentDataset(id, title.replace(Regex("[\\t\\n]"), " "))) + this[catalogue].filterNot { it.id == id }).take(MAX)
        lists[catalogue] = list
        prefs.edit { putString(catalogue, list.joinToString("\n") { "${it.id}\t${it.title}" }) }
    }

    fun clear(catalogue: String) {
        lists.remove(catalogue)
        prefs.edit { remove(catalogue) }
    }

    private fun decode(text: String) = text.lines().mapNotNull { line ->
        val cells = line.split('\t')
        if (cells.size == 2) RecentDataset(cells[0], cells[1]) else null
    }

    companion object {
        private const val MAX = 6

        @Volatile private var instance: RecentDatasets? = null

        fun get(context: Context): RecentDatasets = instance ?: synchronized(this) {
            instance ?: RecentDatasets(context.applicationContext).also { instance = it }
        }
    }
}
