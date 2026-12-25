package cv.toolkit.imaging

import java.io.ByteArrayOutputStream

/**
 * Removes EXIF, XMP, IPTC, comments and anything appended to the file, without re-encoding the
 * picture. The colour profile stays, and so does the rotation, or a photo taken upright would
 * turn sideways. Returns null for formats it cannot edit in place.
 *
 * [orientation] is the EXIF orientation to keep, 1..8.
 */
fun stripMetadata(file: ByteArray, orientation: Int): ByteArray? = when {
    file.startsWith(0xFF, 0xD8, 0xFF) -> stripJpeg(file, orientation)
    file.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> stripPng(file, orientation)
    file.size > 12 && file.text(0, 4) == "RIFF" && file.text(8, 4) == "WEBP" -> stripWebp(file, orientation)
    else -> null
}

private fun ByteArray.startsWith(vararg bytes: Int) =
    size >= bytes.size && bytes.indices.all { this[it] == bytes[it].toByte() }

private fun ByteArray.text(at: Int, length: Int) = String(this, at, length, Charsets.ISO_8859_1)

private fun ByteArray.unsigned(at: Int) = this[at].toInt() and 0xFF

private val exifHeader = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)

/** A TIFF block with the orientation tag and nothing else. */
private fun orientationTiff(orientation: Int) = byteArrayOf(
    0x49, 0x49, 0x2A, 0, 8, 0, 0, 0, // little endian, first directory at 8
    1, 0, // one entry
    0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation.toByte(), 0, 0, 0,
    0, 0, 0, 0,
)

private fun needsOrientation(orientation: Int) = orientation in 2..8

// ─── JPEG ───────────────────────────────────────────────────────────────────

private fun stripJpeg(file: ByteArray, orientation: Int): ByteArray? {
    val out = ByteArrayOutputStream(file.size)
    out.write(file, 0, 2)
    var at = 2
    var orientationWritten = !needsOrientation(orientation)
    while (at + 1 < file.size) {
        if (file.unsigned(at) != 0xFF) return null
        val marker = file.unsigned(at + 1)
        if (marker == 0xFF) { // padding
            at++
            continue
        }
        if (marker == 0xD9) {
            out.write(file, at, 2)
            return out.toByteArray()
        }
        if (at + 3 >= file.size) return null
        val length = (file.unsigned(at + 2) shl 8) or file.unsigned(at + 3)
        val end = at + 2 + length
        if (length < 2 || end > file.size) return null
        if (!orientationWritten && marker != 0xE0) {
            val tiff = orientationTiff(orientation)
            val size = 2 + exifHeader.size + tiff.size
            out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (size shr 8).toByte(), size.toByte()))
            out.write(exifHeader)
            out.write(tiff)
            orientationWritten = true
        }
        if (keepsJpegSegment(file, marker, at + 4, length - 2)) out.write(file, at, end - at)
        at = end
        if (marker == 0xDA) {
            // Compressed data runs to the next real marker.
            val start = at
            while (at + 1 < file.size && !(file.unsigned(at) == 0xFF && isRealMarker(file.unsigned(at + 1)))) at++
            if (at + 1 >= file.size) at = file.size // cut-off file: keep what is there
            out.write(file, start, at - start)
        }
    }
    return out.toByteArray()
}

private fun isRealMarker(byte: Int) = byte != 0 && byte != 0xFF && byte !in 0xD0..0xD7

private fun keepsJpegSegment(file: ByteArray, marker: Int, at: Int, length: Int): Boolean = when (marker) {
    0xE2 -> length >= 11 && file.text(at, 11) == "ICC_PROFILE"
    0xE0, 0xEE -> true // JFIF and Adobe colour information, needed to decode
    in 0xE1..0xEF, 0xFE -> false
    else -> true
}

// ─── PNG ────────────────────────────────────────────────────────────────────

private val privatePngChunks = setOf("eXIf", "tEXt", "zTXt", "iTXt", "tIME")

private fun stripPng(file: ByteArray, orientation: Int): ByteArray? {
    val out = ByteArrayOutputStream(file.size)
    out.write(file, 0, 8)
    var at = 8
    while (at + 12 <= file.size) {
        val length = file.bigEndian(at)
        if (length < 0 || length > file.size - at - 12) return null
        val type = file.text(at + 4, 4)
        val end = at + 12 + length
        if (type !in privatePngChunks) out.write(file, at, end - at)
        if (type == "IHDR" && needsOrientation(orientation)) out.writePngChunk("eXIf", orientationTiff(orientation))
        if (type == "IEND") return out.toByteArray()
        at = end
    }
    return null
}

private fun ByteArrayOutputStream.writePngChunk(type: String, data: ByteArray) {
    val body = type.toByteArray(Charsets.ISO_8859_1) + data
    val sum = java.util.zip.CRC32().apply { update(body) }.value.toInt()
    writeBigEndian(data.size)
    write(body)
    writeBigEndian(sum)
}

private fun ByteArray.bigEndian(at: Int) =
    (unsigned(at) shl 24) or (unsigned(at + 1) shl 16) or (unsigned(at + 2) shl 8) or unsigned(at + 3)

private fun ByteArrayOutputStream.writeBigEndian(value: Int) {
    for (shift in intArrayOf(24, 16, 8, 0)) write(value ushr shift and 0xFF)
}

// ─── WebP ───────────────────────────────────────────────────────────────────

private fun stripWebp(file: ByteArray, orientation: Int): ByteArray? {
    // Only the extended layout (VP8X) can carry metadata, and only it can hold a rotation.
    val body = ByteArrayOutputStream(file.size)
    var extended = false
    var at = 12
    while (at + 8 <= file.size) {
        val type = file.text(at, 4)
        val length = file.littleEndian(at + 4)
        if (length < 0 || length > file.size - at - 8) return null
        val end = (at + 8 + length + (length and 1)).coerceAtMost(file.size)
        when (type) {
            "VP8X" -> {
                extended = true
                val chunk = file.copyOfRange(at, end)
                val flags = chunk.unsigned(8) and WEBP_METADATA_FLAGS.inv()
                chunk[8] = (if (needsOrientation(orientation)) flags or WEBP_EXIF_FLAG else flags).toByte()
                body.write(chunk)
            }
            "EXIF", "XMP " -> Unit
            else -> body.write(file, at, end - at)
        }
        at = end
    }
    if (extended && needsOrientation(orientation)) {
        val tiff = orientationTiff(orientation)
        body.write("EXIF".toByteArray(Charsets.ISO_8859_1))
        body.writeLittleEndian(tiff.size)
        body.write(tiff)
    }
    val out = ByteArrayOutputStream(body.size() + 12)
    out.write("RIFF".toByteArray(Charsets.ISO_8859_1))
    out.writeLittleEndian(body.size() + 4)
    out.write("WEBP".toByteArray(Charsets.ISO_8859_1))
    body.writeTo(out)
    return out.toByteArray()
}

private const val WEBP_EXIF_FLAG = 0x08
private const val WEBP_METADATA_FLAGS = 0x0C

private fun ByteArray.littleEndian(at: Int) =
    unsigned(at) or (unsigned(at + 1) shl 8) or (unsigned(at + 2) shl 16) or (unsigned(at + 3) shl 24)

private fun ByteArrayOutputStream.writeLittleEndian(value: Int) {
    for (shift in intArrayOf(0, 8, 16, 24)) write(value ushr shift and 0xFF)
}
