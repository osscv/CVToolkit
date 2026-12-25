package cv.toolkit.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** An image file in memory, with a [preview] small enough to draw. */
class ImageData(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val preview: Bitmap,
)

/** Null when Android can't draw these bytes. Never decodes more pixels than [maxSide] needs. */
fun decodeImage(bytes: ByteArray, maxSide: Int = 1200): ImageData? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return ImageData(bytes, bounds.outMimeType ?: "image/*", bounds.outWidth, bounds.outHeight, preview)
}

/** All bytes of the stream, or null when there are more than [limit]. */
fun InputStream.readAtMost(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray()
        if (out.size() + count > limit) return null
        out.write(buffer, 0, count)
    }
}

fun imageExtension(mimeType: String): String = when (mimeType) {
    "image/jpeg" -> "jpg"
    "image/x-ico", "image/vnd.microsoft.icon" -> "ico"
    else -> mimeType.substringAfter('/').substringBefore('+').filter { it.isLetterOrDigit() }.ifEmpty { "img" }
}
