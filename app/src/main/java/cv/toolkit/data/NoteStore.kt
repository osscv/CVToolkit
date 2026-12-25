package cv.toolkit.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Note(val id: Long, val title: String, val body: String, val updated: Long, val pinned: Boolean = false) {
    val isBlank get() = title.isBlank() && body.isBlank()
}

/**
 * Notes in a database on the phone. All work runs one after the other on one background thread that
 * outlives the screen, so the last words typed before leaving are still written.
 */
class NoteStore private constructor(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 1) {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY, title TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL, pinned INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    suspend fun all(): List<Note> = withContext(dispatcher) {
        readableDatabase.rawQuery("SELECT id, title, body, updated, pinned FROM notes", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Note(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3), cursor.getInt(4) != 0))
                }
            }
        }
    }

    fun save(note: Note) = write {
        val values = ContentValues().apply {
            put("id", note.id)
            put("title", note.title)
            put("body", note.body)
            put("updated", note.updated)
            put("pinned", if (note.pinned) 1 else 0)
        }
        it.insertWithOnConflict("notes", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun delete(id: Long) = write { it.delete("notes", "id = ?", arrayOf(id.toString())) }

    private fun write(work: (SQLiteDatabase) -> Unit) {
        scope.launch {
            try {
                work(writableDatabase)
            } catch (e: Exception) {
                Log.e("NoteStore", "Writing a note failed", e)
            }
        }
    }

    companion object {
        /** Longest note. A row above 2 MB could be written but never read again. */
        const val MAX_LENGTH = 300_000

        @Volatile
        private var instance: NoteStore? = null

        fun get(context: Context): NoteStore = instance ?: synchronized(this) {
            instance ?: NoteStore(context.applicationContext).also { instance = it }
        }
    }
}
