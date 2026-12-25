package cv.toolkit.imaging

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A failure whose message can be shown as it is. */
class ImageProblem(message: String) : Exception(message)

fun describeImageProblem(error: Throwable): String = when (error) {
    is ImageProblem -> error.message.orEmpty()
    is OutOfMemoryError -> "This picture is too large for the memory of this phone. Try a smaller one."
    is SecurityException -> "The app may no longer read this file. Choose it again."
    is FileNotFoundException -> "The file is no longer there. Choose another one."
    is IOException -> "The file couldn't be read or written. Check the free space and try again."
    else -> "This picture couldn't be processed. Try another one."
}

/** Runs [work] off the main thread and turns every failure, running out of memory included, into a Result. */
suspend fun <T> imageWork(work: suspend CoroutineScope.() -> T): Result<T> = try {
    Result.success(withContext(Dispatchers.Default, work))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
} catch (e: OutOfMemoryError) {
    Result.failure(e)
}

/** Previews are drawn from a copy this size; Android refuses to draw bitmaps over 100 MB. */
const val PREVIEW_SIDE = 1440

/**
 * How large a picture may be while it is edited. Bitmaps live outside the Java heap since
 * Android 8, but the heap limit still tells how much memory the phone has to spare.
 */
fun workingPixelLimit(): Long {
    val heap = Runtime.getRuntime().maxMemory()
    val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) heap / 3 else heap / 6
    return (bytes / 4).coerceIn(4_000_000L, 32_000_000L)
}

/**
 * A picture opened for editing, already turned upright.
 *
 * @property bitmap the working copy; smaller than [original] when the file is over the limit
 * @property preview at most [PREVIEW_SIDE] pixels on the longest side
 */
class LoadedImage(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val fileSize: Long,
    val original: PixelSize,
    val bitmap: Bitmap,
    val preview: Bitmap,
    val hasTransparency: Boolean,
) {
    val size = PixelSize(bitmap.width, bitmap.height)
    val formatName: String get() = pictureTypeName(mimeType, name)

    /** "4032 × 3024 · 3.2 MB" */
    val details: String get() = "${original.label} · ${formatBytes(fileSize)}"

    /** Says so when the file had to be opened at a smaller size. */
    val note: String?
        get() = if (size.pixels < original.pixels) "Too large for this phone, so it is edited at ${size.label}." else null
}

fun pictureTypeName(mimeType: String, fileName: String = ""): String = when (mimeType.lowercase()) {
    "image/jpeg", "image/jpg" -> "JPEG"
    "image/png" -> "PNG"
    "image/webp" -> "WebP"
    "image/gif" -> "GIF"
    "image/bmp", "image/x-ms-bmp" -> "BMP"
    "image/heif", "image/heic" -> "HEIC"
    "image/avif" -> "AVIF"
    else -> fileName.substringAfterLast('.', "").uppercase().ifEmpty { "Picture" }
}

suspend fun loadImage(context: Context, uri: Uri, maxPixels: Long = workingPixelLimit()): LoadedImage =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val decoded = decodeUpright(resolver, uri, maxPixels)
        val bitmap = decoded.bitmap
        val previewSize = PixelSize(bitmap.width, bitmap.height).fitLongest(PREVIEW_SIDE)
        val preview = bitmap.resizedTo(previewSize)
        val file = queryFile(resolver, uri)
        LoadedImage(
            uri = uri,
            name = file.name,
            mimeType = decoded.mimeType,
            fileSize = file.size,
            original = decoded.original,
            bitmap = bitmap,
            preview = preview,
            hasTransparency = preview.hasSeeThroughPixels(),
        )
    }

class DecodedImage(val bitmap: Bitmap, val original: PixelSize, val mimeType: String)

/** Decodes at no more than [maxPixels] and applies the rotation stored in the file. Blocking. */
fun decodeUpright(resolver: ContentResolver, uri: Uri, maxPixels: Long): DecodedImage {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.open(uri).use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) {
        throw ImageProblem("The phone can't open this file as a picture. Try a JPEG, PNG or WebP.")
    }
    val stored = PixelSize(options.outWidth, options.outHeight)
    val mimeType = options.outMimeType ?: resolver.getType(uri).orEmpty()
    options.inJustDecodeBounds = false
    options.inSampleSize = sampleSizeFor(stored, maxPixels)
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    val bitmap = resolver.open(uri).use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw ImageProblem("This picture is damaged or incomplete. Try another one.")

    // Files without EXIF, or that the reader does not know, are taken as upright.
    val exif = runCatching { resolver.open(uri).use { ExifInterface(it) } }.getOrNull()
    val degrees = exif?.rotationDegrees ?: 0
    val mirrored = exif?.isFlipped ?: false
    val upright = if (degrees == 0 && !mirrored) bitmap else {
        val matrix = Matrix()
        if (mirrored) matrix.postScale(-1f, 1f)
        matrix.postRotate(degrees.toFloat())
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            .also { if (it !== bitmap) bitmap.recycle() }
    }
    return DecodedImage(upright, if (degrees % 180 == 0) stored else PixelSize(stored.height, stored.width), mimeType)
}

fun ContentResolver.open(uri: Uri): InputStream = openInputStream(uri) ?: throw FileNotFoundException()

class FileInfo(val name: String, val size: Long)

/** Name and size of a picked file. Blocking. */
fun queryFile(resolver: ContentResolver, uri: Uri): FileInfo {
    var name: String? = null
    var size: Long? = null
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    runCatching { resolver.query(uri, columns, null, null, null) }.getOrNull()?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameColumn >= 0) name = cursor.getString(nameColumn)
            if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
        }
    }
    val length = size?.takeIf { it > 0 }
        ?: runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.takeIf { it > 0 }
        ?: resolver.open(uri).use { it.countBytes() }
    return FileInfo(name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "image", length)
}

private fun InputStream.countBytes(): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) return total
        total += read
    }
}

fun Bitmap.hasSeeThroughPixels(): Boolean {
    if (!hasAlpha()) return false
    val row = IntArray(width)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        if (row.any { it ushr 24 != 0xFF }) return true
    }
    return false
}

// ─── Bitmap changes. The receiver is never recycled; the result may be the receiver itself. ───

/** Halves first, so strong reductions stay smooth instead of dropping pixels. */
fun Bitmap.resizedTo(size: PixelSize): Bitmap {
    var current = this
    fun replaceWith(next: Bitmap) {
        if (current !== this && current !== next) current.recycle()
        current = next
    }
    while (current.width / 2 >= size.width && current.height / 2 >= size.height && current.width > 1 && current.height > 1) {
        replaceWith(Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true))
    }
    if (current.width != size.width || current.height != size.height) {
        replaceWith(Bitmap.createScaledBitmap(current, size.width, size.height, true))
    }
    return current
}

/** Makes the picture exactly [target] large; [background] shows beside it when it is padded. */
fun Bitmap.placedIn(target: PixelSize, mode: FitMode, background: Int = Color.TRANSPARENT): Bitmap {
    val source = PixelSize(width, height)
    return when (mode) {
        FitMode.STRETCH -> resizedTo(target)
        FitMode.CROP -> {
            val part = centerCrop(source, target)
            val cropped = Bitmap.createBitmap(this, part.left, part.top, part.width, part.height)
            cropped.resizedTo(target).also { if (cropped !== this && cropped !== it) cropped.recycle() }
        }
        FitMode.PAD -> {
            val inner = source.fitInside(target)
            val scaled = resizedTo(inner)
            val framed = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
            framed.eraseColor(background)
            Canvas(framed).drawBitmap(
                scaled,
                (target.width - inner.width) / 2f,
                (target.height - inner.height) / 2f,
                null,
            )
            if (scaled !== this) scaled.recycle()
            framed
        }
    }
}

fun Bitmap.flattenedOn(color: Int): Bitmap {
    val flat = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    flat.eraseColor(color)
    Canvas(flat).drawBitmap(this, 0f, 0f, null)
    return flat
}

// ─── Writing ────────────────────────────────────────────────────────────────

enum class PictureFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val hasQuality: Boolean,
    val keepsTransparency: Boolean,
) {
    JPEG("JPEG", "jpg", "image/jpeg", hasQuality = true, keepsTransparency = false),
    PNG("PNG", "png", "image/png", hasQuality = false, keepsTransparency = true),
    WEBP("WebP", "webp", "image/webp", hasQuality = true, keepsTransparency = true),
    WEBP_LOSSLESS("WebP lossless", "webp", "image/webp", hasQuality = false, keepsTransparency = true),
    BMP("BMP", "bmp", "image/bmp", hasQuality = false, keepsTransparency = false);

    val isAvailable: Boolean get() = this != WEBP_LOSSLESS || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
}

/** Photos stay JPEG and keep their size; everything that may hold sharp edges or transparency becomes PNG. */
fun formatForEdited(mimeType: String, transparent: Boolean): PictureFormat = when {
    transparent -> PictureFormat.PNG
    mimeType in setOf("image/jpeg", "image/jpg", "image/heif", "image/heic", "image/avif", "image/webp") -> PictureFormat.JPEG
    else -> PictureFormat.PNG
}

const val EDITED_QUALITY = 95

/** Transparent parts become white in formats that have none. */
fun Bitmap.encodeTo(out: OutputStream, format: PictureFormat, quality: Int = EDITED_QUALITY) {
    val source = if (hasAlpha() && !format.keepsTransparency) flattenedOn(Color.WHITE) else this
    try {
        val written = when (format) {
            PictureFormat.JPEG -> source.compress(Bitmap.CompressFormat.JPEG, quality, out)
            PictureFormat.PNG -> source.compress(Bitmap.CompressFormat.PNG, 100, out)
            PictureFormat.WEBP -> source.compress(lossyWebp(), quality, out)
            PictureFormat.WEBP_LOSSLESS ->
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    source.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
            PictureFormat.BMP -> {
                source.writeBmp(out)
                true
            }
        }
        if (!written) throw ImageProblem("This picture can't be written as ${format.label}. Choose another format.")
    } finally {
        if (source !== this) source.recycle()
    }
}

fun Bitmap.encodedAs(format: PictureFormat, quality: Int = EDITED_QUALITY): ByteArray =
    ByteArrayOutputStream().also { encodeTo(it, format, quality) }.toByteArray()

/** A finished file read back for display. */
fun decodePreview(file: ByteArray, size: PixelSize): Bitmap? {
    val options = BitmapFactory.Options()
    options.inSampleSize = sampleSizeFor(size, PREVIEW_SIDE.toLong() * PREVIEW_SIDE * 2)
    return BitmapFactory.decodeByteArray(file, 0, file.size, options)?.let {
        it.resizedTo(PixelSize(it.width, it.height).fitLongest(PREVIEW_SIDE))
    }
}

private fun lossyWebp(): Bitmap.CompressFormat =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

private fun Bitmap.writeBmp(out: OutputStream) {
    out.write(bmpHeader(width, height))
    val pixels = IntArray(width)
    val row = ByteArray(bmpRowSize(width))
    for (y in height - 1 downTo 0) {
        getPixels(pixels, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            row[x * 3] = pixels[x].toByte()
            row[x * 3 + 1] = (pixels[x] shr 8).toByte()
            row[x * 3 + 2] = (pixels[x] shr 16).toByte()
        }
        out.write(row)
    }
}

internal fun bmpRowSize(width: Int): Int = (width * 3 + 3) / 4 * 4

/** 54-byte header of a 24-bit, bottom-up BMP. */
internal fun bmpHeader(width: Int, height: Int): ByteArray {
    val header = ByteArray(54)
    fun put(at: Int, value: Int) {
        for (i in 0..3) header[at + i] = (value shr (8 * i)).toByte()
    }
    val pixelBytes = bmpRowSize(width) * height
    header[0] = 'B'.code.toByte()
    header[1] = 'M'.code.toByte()
    put(2, header.size + pixelBytes)
    put(10, header.size)
    put(14, 40)
    put(18, width)
    put(22, height)
    header[26] = 1
    header[28] = 24
    put(34, pixelBytes)
    put(38, 2835) // 72 dpi
    put(42, 2835)
    return header
}
