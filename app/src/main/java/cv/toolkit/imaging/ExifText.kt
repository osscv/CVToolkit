package cv.toolkit.imaging

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Turns raw EXIF values into something a person can read.

/** "72/1" → 72.0, "0.0166" → 0.0166. */
fun exifNumber(raw: String?): Double? {
    val text = raw?.trim() ?: return null
    if ('/' !in text) return text.toDoubleOrNull()?.takeIf { it.isFinite() }
    val top = text.substringBefore('/').toDoubleOrNull() ?: return null
    val bottom = text.substringAfter('/').toDoubleOrNull() ?: return null
    return if (bottom == 0.0) null else top / bottom
}

private fun short(value: Double): String = String.format(Locale.US, "%.1f", value).removeSuffix(".0")

/** 0.0166 → "1/60 s", 2.5 → "2.5 s". */
fun exposureText(raw: String?): String? {
    val seconds = exifNumber(raw)?.takeIf { it > 0 } ?: return null
    return if (seconds < 0.3) "1/${(1 / seconds).roundToInt()} s" else "${short(seconds)} s"
}

fun apertureText(raw: String?): String? = exifNumber(raw)?.takeIf { it > 0 }?.let { "f/${short(it)}" }

fun focalLengthText(raw: String?): String? = exifNumber(raw)?.takeIf { it > 0 }?.let { "${short(it)} mm" }

/** [unit] is the EXIF resolution unit: 2 inch, 3 centimetre. */
fun resolutionText(raw: String?, unit: Int): String? =
    exifNumber(raw)?.takeIf { it > 0 }?.let { "${short(it)} ${if (unit == 3) "dots per cm" else "dpi"}" }

/** [reference] 1 means below sea level. */
fun altitudeText(raw: String?, reference: Int): String? = exifNumber(raw)?.let {
    "${short(abs(it))} m" + if (reference == 1 || it < 0) " below sea level" else ""
}

fun flashText(raw: String?): String? {
    val value = raw?.trim()?.toIntOrNull() ?: return null
    if (value and 0x20 != 0) return "No flash on this camera"
    val fired = if (value and 1 != 0) "Fired" else "Did not fire"
    val mode = if (value shr 3 and 3 == 3) ", auto" else ""
    val redEye = if (value and 0x40 != 0) ", red-eye reduction" else ""
    return fired + mode + redEye
}

fun meteringText(raw: String?): String? = when (raw?.trim()?.toIntOrNull()) {
    1 -> "Average"
    2 -> "Center-weighted"
    3 -> "Spot"
    4 -> "Multi-spot"
    5 -> "Pattern"
    6 -> "Partial"
    else -> null
}

fun exposureProgramText(raw: String?): String? = when (raw?.trim()?.toIntOrNull()) {
    1 -> "Manual"
    2 -> "Normal"
    3 -> "Aperture priority"
    4 -> "Shutter priority"
    5 -> "Creative"
    6 -> "Action"
    7 -> "Portrait"
    8 -> "Landscape"
    else -> null
}

/** [orientation] as stored, 1..8. */
fun orientationText(orientation: Int): String? = when (orientation) {
    1 -> "Normal"
    2 -> "Mirrored"
    3 -> "Rotated 180°"
    4 -> "Mirrored, rotated 180°"
    5 -> "Mirrored, rotated 270°"
    6 -> "Rotated 90°"
    7 -> "Mirrored, rotated 90°"
    8 -> "Rotated 270°"
    else -> null
}

private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val exifDate = Regex("""(\d{4})[:/-](\d{2})[:/-](\d{2})(?:[ T](\d{2}):(\d{2})(?::\d{2})?.*)?""")

/** "2026:03:12 10:11:12" → "12 Mar 2026, 10:11". Unset dates such as "0000:00:00" give null. */
fun exifDateText(raw: String?): String? {
    val text = raw?.trim()?.trim('\u0000')?.takeIf { it.isNotEmpty() } ?: return null
    val (year, month, day, hour, minute) = exifDate.matchEntire(text)?.destructured ?: return null
    val name = months.getOrNull(month.toInt() - 1) ?: return null
    if (year == "0000" || day == "00") return null
    return "${day.toInt()} $name $year" + if (hour.isEmpty()) "" else ", $hour:$minute"
}

/** 3.139 → "3.139000° N". */
fun coordinateText(degrees: Double, positive: String, negative: String): String =
    String.format(Locale.US, "%.6f° %s", abs(degrees), if (degrees < 0) negative else positive)
