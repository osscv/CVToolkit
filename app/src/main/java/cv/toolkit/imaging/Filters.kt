package cv.toolkit.imaging

import kotlin.math.roundToInt
import kotlin.math.sqrt

// Color matrices are 4 × 5 in Android's order: rows R, G, B, A; the fifth column is added, in 0..255.

private val unchanged = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

enum class PhotoFilter(val label: String, internal val matrix: FloatArray) {
    NONE("Original", unchanged),
    GRAYSCALE("Grayscale", saturationMatrix(0f)),
    NOIR("Noir", chain(saturationMatrix(0f), contrastMatrix(1.45f))),
    SEPIA(
        "Sepia",
        floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
    VIVID("Vivid", chain(saturationMatrix(1.45f), contrastMatrix(1.1f))),
    WARM("Warm", gainMatrix(1.12f, 1.02f, 0.86f)),
    COOL("Cool", gainMatrix(0.88f, 1.0f, 1.14f)),
    VINTAGE("Vintage", chain(chain(saturationMatrix(0.6f), gainMatrix(1.08f, 0.98f, 0.82f)), fadeMatrix(0.86f, 26f))),
    FADE("Fade", chain(saturationMatrix(0.75f), fadeMatrix(0.8f, 38f))),
    INVERT(
        "Invert",
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
}

/** Sliders run from -1 to 1 with 0 as "no change"; [blur] from 0 to 1. */
data class FilterSettings(
    val filter: PhotoFilter = PhotoFilter.NONE,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val blur: Float = 0f,
) {
    /** The preset first, then the sliders on top of it. */
    fun colorMatrix(): FloatArray {
        val adjusted = chain(filter.matrix, saturationMatrix(1 + saturation))
        val contrasted = chain(adjusted, contrastMatrix(if (contrast < 0) 1 + contrast * 0.8f else 1 + contrast * 1.5f))
        return chain(contrasted, fadeMatrix(1f, brightness * 110f))
    }

    /** Blur radius in pixels for a picture whose longest side is [longest], so previews match the saved file. */
    fun blurRadius(longest: Int): Float = blur * blur * longest * 0.04f
}

/** 0 is grey, 1 leaves the picture alone. */
private fun saturationMatrix(amount: Float): FloatArray {
    val red = 0.213f * (1 - amount)
    val green = 0.715f * (1 - amount)
    val blue = 0.072f * (1 - amount)
    return floatArrayOf(
        red + amount, green, blue, 0f, 0f,
        red, green + amount, blue, 0f, 0f,
        red, green, blue + amount, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/** Stretches around mid-grey. */
private fun contrastMatrix(scale: Float) = fadeMatrix(scale, 127.5f * (1 - scale))

private fun fadeMatrix(scale: Float, lift: Float) = floatArrayOf(
    scale, 0f, 0f, 0f, lift,
    0f, scale, 0f, 0f, lift,
    0f, 0f, scale, 0f, lift,
    0f, 0f, 0f, 1f, 0f,
)

private fun gainMatrix(red: Float, green: Float, blue: Float) = floatArrayOf(
    red, 0f, 0f, 0f, 0f,
    0f, green, 0f, 0f, 0f,
    0f, 0f, blue, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

/** One matrix that does [first] and then [second]. */
internal fun chain(first: FloatArray, second: FloatArray): FloatArray = FloatArray(20) { index ->
    val row = index / 5
    val column = index % 5
    var sum = if (column == 4) second[row * 5 + 4] else 0f
    for (k in 0..3) sum += second[row * 5 + k] * first[k * 5 + column]
    sum
}

/** Three box blurs in a row, which is close to a Gaussian. Changes [pixels] in place. */
fun blurPixels(pixels: IntArray, width: Int, height: Int, radius: Int) {
    if (radius < 1) return
    val line = IntArray(maxOf(width, height))
    repeat(3) {
        for (row in 0 until height) blurLine(pixels, row * width, 1, width, radius, line)
        for (column in 0 until width) blurLine(pixels, column, width, height, radius, line)
    }
}

private fun blurLine(pixels: IntArray, start: Int, step: Int, count: Int, radius: Int, line: IntArray) {
    for (i in 0 until count) line[i] = pixels[start + i * step]
    var alpha = 0
    var red = 0
    var green = 0
    var blue = 0
    fun add(index: Int, sign: Int) {
        val pixel = line[index.coerceIn(0, count - 1)]
        alpha += sign * (pixel ushr 24)
        red += sign * (pixel shr 16 and 0xFF)
        green += sign * (pixel shr 8 and 0xFF)
        blue += sign * (pixel and 0xFF)
    }
    for (i in -radius..radius) add(i, 1)
    val size = 2 * radius + 1
    val half = size / 2
    for (i in 0 until count) {
        pixels[start + i * step] = ((alpha + half) / size shl 24) or ((red + half) / size shl 16) or
            ((green + half) / size shl 8) or ((blue + half) / size)
        add(i + radius + 1, 1)
        add(i - radius, -1)
    }
}

/**
 * Clears pixels within [tolerance] of [target] (distance in RGB, 0..441) and fades the ones up to
 * [feather] further away, so edges stay soft. Transparency that was there already is kept.
 */
fun clearColor(pixels: IntArray, target: Rgb, tolerance: Float, feather: Float) {
    for (i in pixels.indices) {
        val pixel = pixels[i]
        val red = (pixel shr 16 and 0xFF) - target.red
        val green = (pixel shr 8 and 0xFF) - target.green
        val blue = (pixel and 0xFF) - target.blue
        val beyond = sqrt((red * red + green * green + blue * blue).toFloat()) - tolerance
        if (beyond <= 0f) {
            pixels[i] = 0
        } else if (beyond < feather) {
            val alpha = ((pixel ushr 24) * beyond / feather).roundToInt()
            pixels[i] = (alpha shl 24) or (pixel and 0xFFFFFF)
        }
    }
}

/** "+20%", "−5%" or "0%". */
fun signedPercentText(value: Float): String {
    val percent = (value * 100).roundToInt()
    return when {
        percent > 0 -> "+$percent%"
        percent < 0 -> "−${-percent}%"
        else -> "0%"
    }
}
