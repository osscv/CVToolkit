package cv.toolkit.device

import java.io.File
import java.text.NumberFormat
import java.util.Locale

/** Facts that belong together. A fact the phone doesn't give is null. */
data class FactGroup(val title: String, val facts: List<Pair<String, String?>>)

/** What [read] gives, or null: phone makers leave out services and drivers that Android promises. */
inline fun <T> readOrNull(read: () -> T?): T? = try {
    read()
} catch (_: Exception) {
    null
} catch (_: LinkageError) {
    null
}

/** A line the kernel publishes under /sys or /proc. Most phones hide some of them from apps. */
fun kernelValue(path: String): String? =
    readOrNull { File(path).readText().trim() }?.takeIf { it.isNotEmpty() && !it.equals("N/A", ignoreCase = true) && !it.equals("Unknown", ignoreCase = true) }

fun yesNo(value: Boolean?): String? = value?.let { if (it) "Yes" else "No" }

/** At most [digits] decimals, without trailing zeros, in the phone's number format. */
fun decimalText(value: Double, digits: Int = 1): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = digits }.format(value)

/** "2 h 5 min", or "3 days 4 h" for long times. */
fun durationText(millis: Long): String {
    val minutes = millis / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days > 0 -> "$days ${if (days == 1L) "day" else "days"} ${hours % 24} h"
        hours > 0 -> "$hours h ${minutes % 60} min"
        else -> "$minutes min"
    }
}

/** Always [digits] decimals, so figures that change all the time don't jump around. */
fun fixedText(value: Double, digits: Int = 1): String = String.format(Locale.getDefault(), "%.${digits}f", value)
