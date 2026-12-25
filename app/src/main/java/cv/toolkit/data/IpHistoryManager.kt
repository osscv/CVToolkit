package cv.toolkit.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class IpHistoryEntry(val ipInfo: IpInfo, val timestamp: Long)

/** Past IP lookups, one row per address, newest first. Call from a background thread. */
class IpHistoryManager(context: Context) : SQLiteOpenHelper(context, "ip_history.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE history (ip TEXT PRIMARY KEY, data TEXT, timestamp INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS history")
        onCreate(db)
    }

    fun getHistory(): List<IpHistoryEntry> =
        readableDatabase.rawQuery("SELECT data, timestamp FROM history ORDER BY timestamp DESC LIMIT $MAX_ENTRIES", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val info = runCatching { OpenData.gson.fromJson(cursor.getString(0), IpInfo::class.java) }.getOrNull()
                    if (info?.ip != null) add(IpHistoryEntry(info, cursor.getLong(1)))
                }
            }
        }

    fun addEntry(ipInfo: IpInfo) {
        val ip = ipInfo.ip ?: return
        val values = ContentValues().apply {
            put("ip", ip)
            put("data", OpenData.gson.toJson(ipInfo))
            put("timestamp", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clear() {
        writableDatabase.delete("history", null, null)
    }

    private companion object {
        const val MAX_ENTRIES = 100
    }
}
