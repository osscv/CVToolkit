package cv.toolkit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.InputStream
import java.util.Locale

/** A dataset file on the phone. [remark] is set when only part of it was fetched. */
class Download(val file: File, val remark: String?)

private const val MAX_BYTES = 15L shl 20
private const val TAIL_BYTES = 3L shl 20
private const val FRESH_MILLIS = 60 * 60_000L

/**
 * Fetches a dataset file into [folder], or reuses a copy less than an hour old. Of a CSV too large
 * for a phone it takes the header and the last rows, which in these datasets are the latest.
 */
suspend fun downloadDataset(url: String, format: String, folder: File, refresh: Boolean): Download {
    val name = String.format(Locale.US, "%08x%08x", url.substringBefore('?').hashCode(), url.length)
    val whole = File(folder, name)
    val part = File(folder, "$name.part")
    if (!refresh) {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            listOf(whole, part).firstOrNull { it.exists() && now - it.lastModified() < FRESH_MILLIS }
        }?.let { return Download(it, if (it == part) PartRemark else null) }
    }
    withContext(Dispatchers.IO) {
        folder.mkdirs()
        val now = System.currentTimeMillis()
        folder.listFiles()?.forEach { if (now - it.lastModified() > FRESH_MILLIS) it.delete() }
        whole.delete()
        part.delete()
    }

    val temporary = File(folder, "$name.tmp")
    val size = OpenData.fetch(Request.Builder().url(url).build()) { response ->
        val length = response.body.contentLength()
        if (length > MAX_BYTES) length else save(response, temporary)
    }
    if (size <= MAX_BYTES) {
        withContext(Dispatchers.IO) { temporary.renameTo(whole) }
        return Download(whole, null)
    }
    if (format != "CSV") throw tooLarge(size)
    val header = range(url, "bytes=0-16383") { readText(it).substringBefore('\n') }
    val tail = range(url, "bytes=-$TAIL_BYTES") { readText(it).substringAfter('\n') }
    if (header == null || tail == null) throw tooLarge(size)
    withContext(Dispatchers.IO) { part.writeText(header.trimEnd('\r') + "\n" + tail) }
    return Download(part, PartRemark)
}

private const val PartRemark = "This file is too large for a phone, so only its last rows are shown."

private fun tooLarge(bytes: Long): DatasetException {
    val size = if (bytes == Long.MAX_VALUE) "" else " (${bytes shr 20} MB)"
    return DatasetException("This file is too large to open here$size. Open it on the website instead.")
}

/** Writes the body to [target] and returns its size, or gives up past the limit. */
private fun save(response: Response, target: File): Long {
    var size = 0L
    target.outputStream().use { out ->
        response.body.byteStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                size += read
                if (size > MAX_BYTES) return Long.MAX_VALUE
                out.write(buffer, 0, read)
            }
        }
    }
    return size
}

private suspend fun range(url: String, bytes: String, read: (InputStream) -> String): String? =
    OpenData.fetch(Request.Builder().url(url).header("Range", bytes).build()) { response ->
        // A server that ignores the range would send the whole file.
        if (response.code == 206) response.body.byteStream().use(read) else null
    }

private fun readText(stream: InputStream): String = openText(stream).use { it.readText() }
