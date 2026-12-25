package cv.toolkit.imaging

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

data class PixelSize(val width: Int, val height: Int) {
    val pixels: Long get() = width.toLong() * height
    val longest: Int get() = maxOf(width, height)
    val label: String get() = "$width × $height"

    fun heightFor(width: Int): Int = (width.toDouble() * this.height / this.width).roundToInt().coerceAtLeast(1)

    fun widthFor(height: Int): Int = (height.toDouble() * this.width / this.height).roundToInt().coerceAtLeast(1)

    /** Shrinks so the longest side is at most [max]; never enlarges. */
    fun fitLongest(max: Int): PixelSize = when {
        longest <= max -> this
        width >= height -> PixelSize(max, heightFor(max))
        else -> PixelSize(widthFor(max), max)
    }

    fun scaledBy(factor: Double): PixelSize = PixelSize(
        (width * factor).roundToInt().coerceAtLeast(1),
        (height * factor).roundToInt().coerceAtLeast(1),
    )

    /** Largest size with this shape that fits inside [box]. */
    fun fitInside(box: PixelSize): PixelSize =
        if (box.width.toLong() * height <= box.height.toLong() * width) {
            PixelSize(box.width, heightFor(box.width).coerceAtMost(box.height))
        } else {
            PixelSize(widthFor(box.height).coerceAtMost(box.width), box.height)
        }
}

/** Power of two to decode with so the picture has at most [maxPixels]. */
fun sampleSizeFor(size: PixelSize, maxPixels: Long): Int {
    var sample = 1
    while (size.pixels / (sample.toLong() * sample) > maxPixels) sample *= 2
    return sample
}

const val LONGEST_OUTPUT = 16_384
private const val MOST_OUTPUT_PIXELS = 64_000_000L

/** What is wrong with a typed output size, or null when it can be made. */
fun outputSizeProblem(width: String, height: String): String? {
    val sides = listOf(width.toIntOrNull() ?: 0, height.toIntOrNull() ?: 0)
    return when {
        sides.any { it !in 1..LONGEST_OUTPUT } -> "Use 1 to $LONGEST_OUTPUT pixels for each side"
        sides[0].toLong() * sides[1] > MOST_OUTPUT_PIXELS -> "Too large for a phone. Stay under 64 megapixels"
        else -> null
    }
}

fun parseOutputSize(width: String, height: String): PixelSize? =
    if (outputSizeProblem(width, height) == null) PixelSize(width.toInt(), height.toInt()) else null

/** 1536 → "1.5 KB". */
fun formatBytes(bytes: Long): String {
    val units = listOf("KB", "MB", "GB")
    if (bytes < 1024) return "$bytes B"
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1023.95 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.US, "%.1f", value).removeSuffix(".0") + " " + units[unit]
}

/** "62% smaller", "8% larger" or "Same size". */
fun describeSizeChange(before: Long, after: Long): String {
    if (before <= 0) return formatBytes(after)
    val percent = ((after - before) * 100.0 / before).roundToLong()
    return when {
        percent < 0 -> "${-percent}% smaller"
        percent > 0 -> "$percent% larger"
        else -> "Same size"
    }
}

/** "IMG_1.HEIC" + "cropped" + "jpg" → "IMG_1_cropped.jpg". */
fun outputName(original: String, suffix: String, extension: String): String {
    val base = (if ('.' in original) original.substringBeforeLast('.') else original)
        .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
        .trim()
        .take(80)
        .ifEmpty { "image" }
    return (if (suffix.isEmpty()) base else "${base}_$suffix") + ".$extension"
}

data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** What to do when a picture and its new size have different shapes. */
enum class FitMode(val label: String) { CROP("Crop"), PAD("Fit"), STRETCH("Stretch") }

/** Largest centred part of [source] with the shape of [target]. */
fun centerCrop(source: PixelSize, target: PixelSize): PixelRect {
    val part = target.fitInside(source)
    val left = (source.width - part.width) / 2
    val top = (source.height - part.height) / 2
    return PixelRect(left, top, left + part.width, top + part.height)
}

/** Size of the box around a picture turned by [degrees]. */
fun rotatedBounds(size: PixelSize, degrees: Float): PixelSize {
    val turn = ((degrees % 360) + 360) % 360
    if (turn == 0f || turn == 180f) return size
    if (turn == 90f || turn == 270f) return PixelSize(size.height, size.width)
    val radians = Math.toRadians(turn.toDouble())
    val sine = abs(sin(radians))
    val cosine = abs(cos(radians))
    return PixelSize(
        ceil(size.width * cosine + size.height * sine - 1e-6).toInt(),
        ceil(size.width * sine + size.height * cosine - 1e-6).toInt(),
    )
}

/** Largest upright rectangle without empty corners in a picture turned by [degrees]. */
fun insideRotated(size: PixelSize, degrees: Float): PixelSize {
    if (degrees % 90 == 0f) return rotatedBounds(size, degrees)
    val radians = Math.toRadians(degrees.toDouble())
    val sine = abs(sin(radians))
    val cosine = abs(cos(radians))
    val long = maxOf(size.width, size.height).toDouble()
    val short = min(size.width, size.height).toDouble()
    val isWide = size.width >= size.height
    val (width, height) = if (short <= 2 * sine * cosine * long || abs(sine - cosine) < 1e-9) {
        // Two corners touch the long sides, the others are free.
        val half = short / 2
        if (isWide) half / sine to half / cosine else half / cosine to half / sine
    } else {
        val double = cosine * cosine - sine * sine
        (size.width * cosine - size.height * sine) / double to (size.height * cosine - size.width * sine) / double
    }
    return PixelSize(floor(width + 1e-6).toInt().coerceAtLeast(1), floor(height + 1e-6).toInt().coerceAtLeast(1))
}

/** Keeps an angle in -180..180, with 180 rather than -180. */
fun normalizeAngle(degrees: Float): Float {
    val turn = ((degrees % 360) + 360) % 360
    return if (turn > 180) turn - 360 else turn
}

// ─── Crop box ───────────────────────────────────────────────────────────────

/** Part of a picture, as fractions of its width and height. */
data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun toPixels(size: PixelSize): PixelRect {
        val x = (left * size.width).roundToInt().coerceIn(0, size.width - 1)
        val y = (top * size.height).roundToInt().coerceIn(0, size.height - 1)
        return PixelRect(
            x,
            y,
            (right * size.width).roundToInt().coerceIn(x + 1, size.width),
            (bottom * size.height).roundToInt().coerceIn(y + 1, size.height),
        )
    }

    fun movedBy(dx: Float, dy: Float): CropBox {
        val x = dx.coerceIn(-left, 1f - right)
        val y = dy.coerceIn(-top, 1f - bottom)
        return CropBox(left + x, top + y, right + x, bottom + y)
    }
}

/** Which edges a drag moves. All false moves the whole box. */
data class CropGrip(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
    val movesBox: Boolean get() = !left && !top && !right && !bottom
}

/** Edges within [reachX] / [reachY] of the touch point, or null when the touch is outside the box. */
fun CropBox.gripAt(x: Float, y: Float, reachX: Float, reachY: Float): CropGrip? {
    if (x < left - reachX || x > right + reachX || y < top - reachY || y > bottom + reachY) return null
    val nearLeft = abs(x - left) <= reachX
    val nearRight = abs(x - right) <= reachX
    val nearTop = abs(y - top) <= reachY
    val nearBottom = abs(y - bottom) <= reachY
    return CropGrip(
        left = nearLeft && (!nearRight || x - left < right - x),
        top = nearTop && (!nearBottom || y - top < bottom - y),
        right = nearRight && (!nearLeft || x - left >= right - x),
        bottom = nearBottom && (!nearTop || y - top >= bottom - y),
    )
}

/**
 * Drags the gripped edges. [aspect] is the wanted width ÷ height in fractions of the picture
 * (already divided by the picture's own shape), or null for a free crop.
 */
fun CropBox.resizedBy(grip: CropGrip, dx: Float, dy: Float, aspect: Float?, smallest: Float = 0.05f): CropBox {
    if (grip.movesBox) return movedBy(dx, dy)
    if (aspect == null) {
        return CropBox(
            left = if (grip.left) (left + dx).coerceIn(0f, right - smallest) else left,
            top = if (grip.top) (top + dy).coerceIn(0f, bottom - smallest) else top,
            right = if (grip.right) (right + dx).coerceIn(left + smallest, 1f) else right,
            bottom = if (grip.bottom) (bottom + dy).coerceIn(top + smallest, 1f) else bottom,
        )
    }
    val sideways = grip.left || grip.right
    val wanted = when {
        sideways && (grip.top || grip.bottom) -> {
            val byWidth = width + if (grip.left) -dx else dx
            val byHeight = (height + if (grip.top) -dy else dy) * aspect
            if (abs(byWidth - width) >= abs(byHeight - width)) byWidth else byHeight
        }
        sideways -> width + if (grip.left) -dx else dx
        else -> (height + if (grip.top) -dy else dy) * aspect
    }
    val anchorRight = grip.left
    val anchorBottom = grip.top
    val roomX = if (anchorRight) right else 1f - left
    val roomY = if (anchorBottom) bottom else 1f - top
    val largest = min(roomX, roomY * aspect)
    val newWidth = wanted.coerceIn(min(smallest * maxOf(1f, aspect), largest), largest)
    val newHeight = newWidth / aspect
    val x = if (anchorRight) right - newWidth else left
    val y = if (anchorBottom) bottom - newHeight else top
    return CropBox(x, y, x + newWidth, y + newHeight)
}

/** Centred box covering [share] of the picture; [aspect] as in [resizedBy]. */
fun startingCrop(aspect: Float?, share: Float = 0.9f): CropBox {
    val width = if (aspect == null || aspect >= 1f) share else share * aspect
    val height = if (aspect == null || aspect <= 1f) share else share / aspect
    return CropBox((1 - width) / 2, (1 - height) / 2, (1 + width) / 2, (1 + height) / 2)
}

// ─── Stitching ──────────────────────────────────────────────────────────────

/** One screenshot in a stitch, with rows to leave out at either end. */
data class StitchPart(val size: PixelSize, val cutTop: Int = 0, val cutBottom: Int = 0) {
    val rows: Int get() = (size.height - cutTop - cutBottom).coerceAtLeast(0)
}

data class StitchPlan(val size: PixelSize, val slots: List<StitchSlot>, val reduced: Boolean)

/** Where a part lands in the finished picture. */
data class StitchSlot(val top: Int, val height: Int)

/**
 * Lays [parts] out under each other at the width of the widest one, scaled down as a whole when
 * the result would pass [maxPixels] or [maxHeight].
 */
fun planStitch(parts: List<StitchPart>, maxPixels: Long, maxHeight: Int): StitchPlan {
    require(parts.isNotEmpty())
    val fullWidth = parts.maxOf { it.size.width }
    val heights = parts.map { it.rows.toDouble() * fullWidth / it.size.width }
    val fullHeight = heights.sum().coerceAtLeast(1.0)
    val factor = minOf(1.0, sqrt(maxPixels / (fullWidth * fullHeight)), maxHeight / fullHeight)
    val width = floor(fullWidth * factor + 1e-9).toInt().coerceAtLeast(1)
    // Rounding the running total, not each height, keeps rows from being lost or overlapped.
    var end = 0.0
    var top = 0
    val slots = heights.map { height ->
        end += height * width / fullWidth
        val bottom = end.roundToInt()
        StitchSlot(top, bottom - top).also { top = bottom }
    }
    return StitchPlan(PixelSize(width, top.coerceAtLeast(1)), slots, reduced = width < fullWidth)
}

/** Average brightness of [columns] blocks in every row of a picture. */
class RowProfile(val rows: Int, val columns: Int, private val luma: ByteArray) {
    /** How many rows above each row are not one flat colour. */
    private val busyBefore = IntArray(rows + 1).also { total ->
        for (row in 0 until rows) total[row + 1] = total[row] + if (isBusy(row)) 1 else 0
    }

    private fun value(row: Int, column: Int) = luma[row * columns + column].toInt() and 0xFF

    private fun isBusy(row: Int): Boolean {
        val first = value(row, 0)
        return (1 until columns).any { abs(value(row, it) - first) > 10 }
    }

    fun busyRows(from: Int, length: Int): Int = busyBefore[from + length] - busyBefore[from]

    fun matches(row: Int, other: RowProfile, otherRow: Int): Boolean {
        var difference = 0
        for (column in 0 until columns) {
            difference += abs(value(row, column) - other.value(otherRow, column))
            if (difference > columns * 3) return false
        }
        return true
    }
}

/** Repeated rows between two scrolled screenshots. */
data class StitchOverlap(val cutUpperBottom: Int, val cutLowerTop: Int)

/**
 * Finds the part of [lower] that already shows at the end of [upper]. Bars that stay put while
 * scrolling (status bar, title, navigation) are recognised and kept only once.
 * Returns null when the two do not overlap.
 */
fun findOverlap(upper: RowProfile, lower: RowProfile): StitchOverlap? {
    if (upper.columns != lower.columns || upper.rows != lower.rows) return null
    val rows = upper.rows
    val headers = fixedEdge(rows, share = 0.05, limit = rows / 3) { upper.matches(it, lower, it) }
    val footers = fixedEdge(rows, share = 0.04, limit = rows / 4) { upper.matches(rows - 1 - it, lower, rows - 1 - it) }
    val smallest = maxOf(24, rows / 50)

    var best: StitchOverlap? = null
    var bestScore = 0
    for (header in headers) for (footer in footers) {
        val repeat = longestRepeat(upper, lower, header, footer, maxOf(smallest, bestScore + 1)) ?: continue
        if (repeat.score > bestScore) {
            bestScore = repeat.score
            best = StitchOverlap(cutUpperBottom = footer, cutLowerTop = header + repeat.length)
        }
    }
    return best
}

/** Candidate heights for a bar at one edge: up to a clock or badge, past it, or neither. */
private fun fixedEdge(rows: Int, share: Double, limit: Int, same: (Int) -> Boolean): Set<Int> {
    var plain = 0
    while (plain < limit && same(plain)) plain++
    val zone = (rows * share).toInt()
    var beyond = zone
    while (beyond < limit && same(beyond)) beyond++
    return setOf(beyond, zone, plain, 0)
}

/** A longer repeat only wins when the rows it adds match, or part of a fixed bar would slip in. */
private class Repeat(val length: Int, misses: Int) {
    val score = length - 2 * misses
}

private fun longestRepeat(upper: RowProfile, lower: RowProfile, header: Int, footer: Int, smallest: Int): Repeat? {
    val end = upper.rows - footer
    var length = end - header
    while (length >= smallest) {
        // Blank space matches blank space anywhere, so only rows with something in them count.
        val busy = lower.busyRows(header, length)
        if (busy < 8) return null
        val allowed = busy / 10
        var misses = 0
        var row = 0
        while (row < length && misses <= allowed) {
            if (!upper.matches(end - length + row, lower, header + row)) misses++
            row++
        }
        if (misses <= allowed) return Repeat(length, misses)
        length--
    }
    return null
}
