package cv.toolkit.data

import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/**
 * Address of a data.gov.my dataset, newest rows first. [filter] is "value@column", several joined
 * by commas. The slash before "?" matters: without it every call is answered with a redirect.
 */
fun malaysiaDataset(id: String, limit: Int, filter: String? = null): String =
    "https://api.data.gov.my/data-catalogue/?id=$id&sort=-date&limit=$limit" + if (filter == null) "" else "&filter=$filter"

/** Bank Negara Malaysia's own API: same-day figures that data.gov.my only has as monthly averages. */
fun bankNegaraUrl(path: String): String = "https://api.bnm.gov.my/public/$path"

val BankNegaraHeaders: Map<String, String> = mapOf("Accept" to "application/vnd.BNM.API.v1+json")

/** The result of [load], or null if it fails. For figures a page can do without. */
suspend fun <T : Any> loadOrNull(load: suspend () -> T): T? = try {
    load()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

// ─── Dates ──────────────────────────────────────────────────────────────────
// The datasets use ISO days ("2026-05-01"), which sort and compare correctly as text.
// java.time needs Android 8, and the app supports 7.

/** A figure on an ISO day. */
data class Dated(val date: String, val value: Double)

private val MonthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val WeekdayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

private fun yearMonthDay(date: String): Triple<Int, Int, Int>? {
    val parts = date.take(10).split('-').map { it.toIntOrNull() ?: return null }
    if (parts.size != 3 || parts[1] !in 1..12) return null
    return Triple(parts[0], parts[1], parts[2])
}

/** "2026-05-01" → "May 2026". Text that is not a date comes back as it is. */
fun monthLabel(date: String): String {
    val (year, month) = yearMonthDay(date) ?: return date
    return "${MonthNames[month - 1]} $year"
}

/** "2026-05-01" → "1 May 2026". A time after the day is ignored. */
fun dayLabel(date: String): String {
    val (year, month, day) = yearMonthDay(date) ?: return date
    return "$day ${MonthNames[month - 1]} $year"
}

fun yearLabel(date: String): String = date.take(4)

/** "2026-12-25" → "Friday", or an empty string when it is not a date. */
fun weekdayName(date: String): String {
    val (year, month, day) = yearMonthDay(date) ?: return ""
    return WeekdayNames[GregorianCalendar(year, month - 1, day).get(Calendar.DAY_OF_WEEK) - 1]
}

/** The ISO day [months] calendar months before [date]. The day may not exist, which is fine for comparing. */
fun monthsBefore(date: String, months: Int): String {
    val (year, month, day) = yearMonthDay(date) ?: return date
    val total = year * 12 + (month - 1) - months
    return String.format(Locale.US, "%04d-%02d-%02d", total / 12, total % 12 + 1, day)
}

/** The ISO day [days] before [date]. */
fun daysBefore(date: String, days: Int): String {
    val (year, month, day) = yearMonthDay(date) ?: return date
    val calendar = GregorianCalendar(year, month - 1, day - days)
    return String.format(
        Locale.US, "%04d-%02d-%02d",
        calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH),
    )
}

/** Date and time in Malaysia now, as "2026-12-25T14:40:00", wherever the phone is. */
fun malaysiaNow(millis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("GMT+08:00") }
        .format(Date(millis))

// ─── Series ─────────────────────────────────────────────────────────────────

/** The figure for the same month a year before [latest], or null if that month is missing. */
fun List<Dated>.yearBefore(latest: Dated): Dated? {
    val month = monthsBefore(latest.date, 12).take(7)
    return find { it.date.startsWith(month) }
}

/** Number with exactly [decimals] places, for prices and rates: 3.7 → "3.70". */
fun fixedNumber(value: Double, decimals: Int = 2): String = String.format(Locale.US, "%,.${decimals}f", value)

/** Change between two percentages. Points, because "+5%" of a rate would mean something else. */
fun pointsText(change: Double, decimals: Int = 2): String {
    val text = fixedNumber(change, decimals)
    if (text.none { it in '1'..'9' }) return "No change"
    val unit = if (roundTo(kotlin.math.abs(change), decimals) == 1.0) "point" else "points"
    return "${if (change > 0) "+" else ""}$text $unit"
}

/** Rounds away binary noise, so that 3.37 - 3.42 is -0.05 and 1.9 - 1.9 is 0. */
fun roundTo(value: Double, decimals: Int): Double {
    var scale = 1.0
    repeat(decimals) { scale *= 10 }
    return Math.round(value * scale) / scale
}
