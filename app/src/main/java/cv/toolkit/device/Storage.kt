package cv.toolkit.device

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** The phone's own storage as it is sold, split into what an app can tell apart. */
data class InternalStorage(val total: Long, val system: Long, val used: Long, val free: Long) {
    val takenPercent: Int get() = Space(total, free).usedPercent
}

data class Volume(val name: String, val space: Space)

/** What this app takes itself. */
data class OwnStorage(val app: Long, val data: Long, val cache: Long)

data class StorageReading(val internal: InternalStorage?, val volumes: List<Volume>, val own: OwnStorage?, val memory: Space?)

fun readStorage(context: Context): StorageReading {
    val data = readVolume(Environment.getDataDirectory())
    return StorageReading(
        internal = data?.let { splitStorage(it, physicalBytes(context)) },
        // The first folder is on the internal storage, further ones are on memory cards and USB drives.
        volumes = readOrNull { context.getExternalFilesDirs(null) }.orEmpty().drop(1).filterNotNull().mapNotNull { folder ->
            readVolume(folder)?.let { Volume(volumeName(context, folder), it) }
        },
        own = ownStorage(context),
        memory = readMemory(context),
    )
}

/** [data] is the part of the storage that apps and files share. The rest of [physical] holds Android itself. */
internal fun splitStorage(data: Space, physical: Long?): InternalStorage {
    val total = maxOf(physical ?: 0, data.total)
    return InternalStorage(total = total, system = total - data.total, used = data.used, free = data.free)
}

private fun physicalBytes(context: Context): Long? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    return readOrNull { (context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager)?.getTotalBytes(StorageManager.UUID_DEFAULT) }
}

private fun ownStorage(context: Context): OwnStorage? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    return readOrNull {
        val stats = (context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager)
            ?.queryStatsForPackage(StorageManager.UUID_DEFAULT, context.packageName, Process.myUserHandle())
        // Android counts the cache as part of the data.
        stats?.let { OwnStorage(it.appBytes, (it.dataBytes - it.cacheBytes).coerceAtLeast(0), it.cacheBytes) }
    }
}

private fun volumeName(context: Context, folder: File): String =
    readOrNull { (context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager)?.getStorageVolume(folder)?.getDescription(context) } ?: "Memory card"

/** A shared folder and the kind of files people keep there. */
enum class SharedFolder(val label: String, vararg val folders: String) {
    PHOTOS("Photos", Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES),
    VIDEOS("Videos", Environment.DIRECTORY_MOVIES),
    AUDIO("Audio", Environment.DIRECTORY_MUSIC),
    DOWNLOADS("Downloads", Environment.DIRECTORY_DOWNLOADS),
    DOCUMENTS("Documents", Environment.DIRECTORY_DOCUMENTS),
}

/** Size of the files in [folder] that Android lets this app see: since Android 10 mostly the ones it saved. */
suspend fun visibleBytes(folder: SharedFolder): Long = folder.folders.sumOf { name ->
    @Suppress("DEPRECATION")
    val root = readOrNull { Environment.getExternalStoragePublicDirectory(name) }
    if (root == null) 0L else folderBytes(root)
}

internal suspend fun folderBytes(root: File): Long = withContext(Dispatchers.IO) {
    var bytes = 0L
    for (file in root.walkTopDown()) {
        ensureActive()
        if (file.isFile) bytes += file.length()
    }
    bytes
}
