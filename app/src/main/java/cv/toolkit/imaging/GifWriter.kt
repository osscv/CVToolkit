package cv.toolkit.imaging

import java.io.OutputStream

/**
 * Writes an animated GIF straight to [out], one frame at a time, so only a single frame is in
 * memory. Every frame gets its own 256-colour palette.
 */
class GifWriter(private val out: OutputStream, private val width: Int, private val height: Int) {
    private val lzw = LzwEncoder()

    init {
        require(width in 1..0xFFFF && height in 1..0xFFFF)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        out.write(byteArrayOf(0x70, 0, 0)) // no global palette, background 0, square pixels
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1, 0, 0, 0)) // loop forever
    }

    /** [argb] holds width × height opaque pixels, row by row. */
    fun addFrame(argb: IntArray, delayMs: Int) {
        require(argb.size == width * height)
        val image = reduceColors(argb)
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x04))
        writeShort((delayMs + 5) / 10)
        out.write(byteArrayOf(0, 0))
        out.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        out.write(0x87) // local palette with 256 entries
        out.write(image.palette)
        lzw.write(image.indices, out)
    }

    fun finish() {
        out.write(0x3B)
        out.flush()
    }

    private fun writeShort(value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }
}

/** [palette] is 256 RGB triples; [indices] points each pixel at one of them. */
internal class IndexedImage(val palette: ByteArray, val indices: ByteArray)

private const val BINS = 1 shl 15

/** Median cut over a 5-bits-per-channel histogram. */
internal fun reduceColors(argb: IntArray): IndexedImage {
    val count = IntArray(BINS)
    val red = LongArray(BINS)
    val green = LongArray(BINS)
    val blue = LongArray(BINS)
    for (pixel in argb) {
        val bin = binOf(pixel)
        count[bin]++
        red[bin] += (pixel shr 16 and 0xFF).toLong()
        green[bin] += (pixel shr 8 and 0xFF).toLong()
        blue[bin] += (pixel and 0xFF).toLong()
    }

    val boxes = mutableListOf(ColorBox((0 until BINS).filter { count[it] > 0 }.toIntArray(), count))
    while (boxes.size < 256) {
        val widest = boxes.filter { it.spread > 0 }.maxByOrNull { it.weight * it.spread } ?: break
        boxes.remove(widest)
        boxes += widest.split(count)
    }

    val palette = ByteArray(256 * 3)
    val indexOfBin = ByteArray(BINS)
    boxes.forEachIndexed { index, box ->
        var r = 0L
        var g = 0L
        var b = 0L
        for (bin in box.bins) {
            r += red[bin]
            g += green[bin]
            b += blue[bin]
            indexOfBin[bin] = index.toByte()
        }
        val half = box.weight / 2
        palette[index * 3] = ((r + half) / box.weight).toByte()
        palette[index * 3 + 1] = ((g + half) / box.weight).toByte()
        palette[index * 3 + 2] = ((b + half) / box.weight).toByte()
    }
    return IndexedImage(palette, ByteArray(argb.size) { indexOfBin[binOf(argb[it])] })
}

private fun binOf(pixel: Int) =
    (pixel shr 9 and 0x7C00) or (pixel shr 6 and 0x3E0) or (pixel shr 3 and 0x1F)

private class ColorBox(val bins: IntArray, count: IntArray) {
    val weight: Long = bins.sumOf { count[it].toLong() }
    val spread: Int
    private val shift: Int

    init {
        val ranges = intArrayOf(10, 5, 0).map { shift ->
            val low = bins.minOf { it shr shift and 0x1F }
            val high = bins.maxOf { it shr shift and 0x1F }
            shift to high - low
        }
        val longest = ranges.maxBy { it.second }
        shift = longest.first
        spread = longest.second
    }

    /** Cuts across the longest side where half of the pixels lie on each side. */
    fun split(count: IntArray): List<ColorBox> {
        val sorted = bins.sortedBy { it shr shift and 0x1F }
        var seen = 0L
        var cut = 0
        while (cut < sorted.size && seen < (weight + 1) / 2) seen += count[sorted[cut++]]
        // Bins with the same level stay together, and neither half may be empty.
        val level = sorted[(cut - 1).coerceAtLeast(0)] shr shift and 0x1F
        var end = sorted.indexOfFirst { (it shr shift and 0x1F) > level }
        if (end < 0) end = sorted.indexOfFirst { (it shr shift and 0x1F) == level }
        return listOf(
            ColorBox(sorted.subList(0, end).toIntArray(), count),
            ColorBox(sorted.subList(end, sorted.size).toIntArray(), count),
        )
    }
}

private class LzwEncoder {
    // Slot = prefix code and next byte. The upper bits say which table generation wrote it,
    // so a clear code costs nothing.
    private val slots = IntArray(MAX_CODES * 256)
    private var generation = 0

    private val block = ByteArray(255)
    private var blockSize = 0
    private var buffer = 0
    private var bits = 0
    private var codeSize = 9

    fun write(indices: ByteArray, out: OutputStream) {
        out.write(8)
        buffer = 0
        bits = 0
        blockSize = 0
        reset()
        var next = FIRST_CODE
        emit(CLEAR, out)
        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val byte = indices[i].toInt() and 0xFF
            val slot = prefix * 256 + byte
            val entry = slots[slot]
            if (entry ushr 12 == generation) {
                prefix = entry and 0xFFF
                continue
            }
            emit(prefix, out)
            if (next < MAX_CODES) {
                slots[slot] = generation shl 12 or next
                next++
                // The decoder adds this entry one code later, so its width grows one code later too.
                if (next > 1 shl codeSize && codeSize < 12) codeSize++
            } else {
                emit(CLEAR, out)
                reset()
                next = FIRST_CODE
            }
            prefix = byte
        }
        emit(prefix, out)
        if (next >= 1 shl codeSize && codeSize < 12) codeSize++
        emit(END, out)
        if (bits > 0) push(buffer and 0xFF, out)
        flushBlock(out)
        out.write(0)
    }

    private fun reset() {
        codeSize = 9
        generation++
        if (generation > MAX_GENERATION) {
            slots.fill(0)
            generation = 1
        }
    }

    private fun emit(code: Int, out: OutputStream) {
        buffer = buffer or (code shl bits)
        bits += codeSize
        while (bits >= 8) {
            push(buffer and 0xFF, out)
            buffer = buffer ushr 8
            bits -= 8
        }
    }

    private fun push(byte: Int, out: OutputStream) {
        block[blockSize++] = byte.toByte()
        if (blockSize == block.size) flushBlock(out)
    }

    private fun flushBlock(out: OutputStream) {
        if (blockSize == 0) return
        out.write(blockSize)
        out.write(block, 0, blockSize)
        blockSize = 0
    }

    private companion object {
        const val CLEAR = 256
        const val END = 257
        const val FIRST_CODE = 258
        const val MAX_CODES = 4096
        const val MAX_GENERATION = (1 shl 20) - 1
    }
}
