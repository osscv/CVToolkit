package cv.toolkit.imaging

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A colour with 0..255 channels. */
data class Rgb(val red: Int, val green: Int, val blue: Int) {
    val argb: Int get() = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    val hex: String get() = String.format(Locale.US, "#%02X%02X%02X", red, green, blue)
    val css: String get() = "rgb($red, $green, $blue)"

    /** True when dark text reads better on it than light text. */
    val isLight: Boolean get() = red * 299 + green * 587 + blue * 114 > 150_000

    companion object {
        fun fromArgb(argb: Int) = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
    }
}

/** [hue] in 0..360, the rest in 0..1. */
data class Hsl(val hue: Double, val saturation: Double, val lightness: Double) {
    val css: String get() = "hsl(${wholeDegrees(hue)}, ${percent(saturation)}, ${percent(lightness)})"
}

/** [hue] in 0..360, the rest in 0..1. */
data class Hsv(val hue: Double, val saturation: Double, val value: Double) {
    val css: String get() = "hsv(${wholeDegrees(hue)}, ${percent(saturation)}, ${percent(value)})"
}

/** All in 0..1. */
data class Cmyk(val cyan: Double, val magenta: Double, val yellow: Double, val key: Double) {
    val css: String get() = "cmyk(${percent(cyan)}, ${percent(magenta)}, ${percent(yellow)}, ${percent(key)})"
}

private fun percent(share: Double) = "${(share * 100).roundToInt()}%"

/** 359.7° rounds up to a full turn, which is 0°. */
private fun wholeDegrees(hue: Double) = hue.roundToInt() % 360

fun Rgb.toHsl(): Hsl {
    val high = maxOf(red, green, blue) / 255.0
    val low = minOf(red, green, blue) / 255.0
    val lightness = (high + low) / 2
    val saturation = if (high == low) 0.0 else (high - low) / (1 - abs(2 * lightness - 1))
    return Hsl(hue(), saturation.coerceIn(0.0, 1.0), lightness)
}

fun Rgb.toHsv(): Hsv {
    val high = maxOf(red, green, blue) / 255.0
    val low = minOf(red, green, blue) / 255.0
    return Hsv(hue(), if (high == 0.0) 0.0 else (high - low) / high, high)
}

fun Rgb.toCmyk(): Cmyk {
    val high = maxOf(red, green, blue) / 255.0
    if (high == 0.0) return Cmyk(0.0, 0.0, 0.0, 1.0)
    return Cmyk(
        (high - red / 255.0) / high,
        (high - green / 255.0) / high,
        (high - blue / 255.0) / high,
        1 - high,
    )
}

private fun Rgb.hue(): Double {
    val high = maxOf(red, green, blue)
    val span = (high - minOf(red, green, blue)).toDouble()
    if (span == 0.0) return 0.0
    val sixth = when (high) {
        red -> (green - blue) / span
        green -> (blue - red) / span + 2
        else -> (red - green) / span + 4
    }
    return (sixth * 60 + 360) % 360
}

fun Hsl.toRgb(): Rgb {
    val chroma = (1 - abs(2 * lightness - 1)) * saturation
    return fromHue(hue, chroma, lightness - chroma / 2)
}

fun Hsv.toRgb(): Rgb {
    val chroma = value * saturation
    return fromHue(hue, chroma, value - chroma)
}

fun Cmyk.toRgb(): Rgb = Rgb(
    channel((1 - cyan) * (1 - key)),
    channel((1 - magenta) * (1 - key)),
    channel((1 - yellow) * (1 - key)),
)

private fun fromHue(hue: Double, chroma: Double, floor: Double): Rgb {
    val sixth = ((hue % 360) + 360) % 360 / 60
    val second = chroma * (1 - abs(sixth % 2 - 1))
    val (red, green, blue) = when (sixth.toInt()) {
        0 -> Triple(chroma, second, 0.0)
        1 -> Triple(second, chroma, 0.0)
        2 -> Triple(0.0, chroma, second)
        3 -> Triple(0.0, second, chroma)
        4 -> Triple(second, 0.0, chroma)
        else -> Triple(chroma, 0.0, second)
    }
    return Rgb(channel(red + floor), channel(green + floor), channel(blue + floor))
}

private fun channel(share: Double) = (share * 255).roundToInt().coerceIn(0, 255)

private val hexColor = Regex("#?([0-9a-f]{3}|[0-9a-f]{6})")
private val colorFunction = Regex("(rgb|hsl|hsv|hsb|cmyk)a?\\b(.*)")
private val number = Regex("-?\\d+(?:\\.\\d+)?")

/** Reads "#FF5722", "F52", "rgb(255, 87, 34)", "255 87 34", "hsl(14, 100%, 57%)", "hsv(…)" or "cmyk(…)". */
fun parseColor(text: String): Rgb? {
    val input = text.trim().lowercase(Locale.ROOT)
    hexColor.matchEntire(input)?.let { match ->
        val digits = match.groupValues[1]
        val full = if (digits.length == 3) digits.map { "$it$it" }.joinToString("") else digits
        return Rgb.fromArgb(full.toInt(16))
    }
    val function = colorFunction.matchEntire(input)
    val kind = function?.groupValues?.get(1) ?: "rgb"
    val numbers = number.findAll(function?.groupValues?.get(2) ?: input).map { it.value.toDouble() }.toList()
    if (function == null && !input.all { it.isDigit() || it in " ,.;" }) return null
    fun share(index: Int) = numbers[index] / 100
    fun sharesValid(range: IntRange) = range.all { numbers[it] in 0.0..100.0 }
    return when (kind) {
        "cmyk" ->
            if (numbers.size == 4 && sharesValid(0..3)) Cmyk(share(0), share(1), share(2), share(3)).toRgb() else null
        "hsl" -> if (numbers.size in 3..4 && sharesValid(1..2)) Hsl(numbers[0], share(1), share(2)).toRgb() else null
        "hsv", "hsb" ->
            if (numbers.size in 3..4 && sharesValid(1..2)) Hsv(numbers[0], share(1), share(2)).toRgb() else null
        else -> {
            val valid = numbers.size == 3 || function != null && numbers.size == 4
            if (valid && (0..2).all { numbers[it] in 0.0..255.0 }) {
                Rgb(numbers[0].roundToInt(), numbers[1].roundToInt(), numbers[2].roundToInt())
            } else {
                null
            }
        }
    }
}

// ─── Palettes ───────────────────────────────────────────────────────────────

data class NamedColor(val name: String, val color: Rgb)

enum class PaletteType(val label: String) {
    COMPLEMENTARY("Complementary"),
    ANALOGOUS("Analogous"),
    TRIADIC("Triadic"),
    SPLIT_COMPLEMENTARY("Split complementary"),
    MONOCHROMATIC("Monochromatic"),
}

fun paletteOf(base: Rgb, type: PaletteType): List<NamedColor> {
    val hsl = base.toHsl()
    fun turned(name: String, degrees: Int) = NamedColor(name, hsl.copy(hue = (hsl.hue + degrees + 360) % 360).toRgb())
    val start = NamedColor("Base", base)
    return when (type) {
        PaletteType.COMPLEMENTARY -> listOf(start, turned("Opposite, 180°", 180))
        PaletteType.ANALOGOUS -> listOf(turned("Neighbor, −30°", -30), start, turned("Neighbor, +30°", 30))
        PaletteType.TRIADIC -> listOf(start, turned("Third, +120°", 120), turned("Third, +240°", 240))
        PaletteType.SPLIT_COMPLEMENTARY -> listOf(start, turned("Split, +150°", 150), turned("Split, +210°", 210))
        PaletteType.MONOCHROMATIC -> {
            val shades = listOf("Darkest" to 0.20, "Dark" to 0.35, "Light" to 0.75, "Lightest" to 0.90)
                .map { (name, lightness) -> NamedColor(name, hsl.copy(lightness = lightness).toRgb()) }
            (shades + start).sortedBy { it.color.toHsl().lightness }
        }
    }
}
