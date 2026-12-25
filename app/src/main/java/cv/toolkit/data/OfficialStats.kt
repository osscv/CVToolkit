package cv.toolkit.data

import com.google.gson.JsonParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.pow

// ─── Files ──────────────────────────────────────────────────────────────────
// Malaysian statistics are also published as plain files. They have no request limit and can be
// newer than the API's copy, so prefer one whenever the whole file is small enough to download.

/** A file of the Department of Statistics Malaysia. */
fun statisticsFile(path: String): String = "https://storage.dosm.gov.my/$path.csv"

/** A file of data.gov.my. */
fun openDataFile(path: String): String = "https://storage.data.gov.my/$path.csv"

/** Downloads a file and turns each row's [columns] into a [T]; rows that give null are left out. */
suspend fun <T : Any> loadCsv(url: String, columns: List<String>, refresh: Boolean, read: (List<String>) -> T?): List<T> {
    val text = OpenData.text(url, refresh, maxAgeMinutes = 6 * 60)
    return withContext(Dispatchers.Default) { parseCsv(text, columns, read) }
}

/** Reads an unquoted comma-separated file. [read] gets the cells of [columns], in that order. */
fun <T : Any> parseCsv(text: String, columns: List<String>, read: (List<String>) -> T?): List<T> {
    val lines = text.lineSequence().filter { it.isNotBlank() }.iterator()
    if (!lines.hasNext()) throw JsonParseException("The file is empty")
    val header = lines.next().removePrefix("\uFEFF").split(',').map { it.trim() }
    val positions = columns.map { name ->
        header.indexOf(name).also { if (it < 0) throw JsonParseException("The file has no column $name") }
    }
    return lines.asSequence()
        .mapNotNull { line ->
            val cells = line.split(',')
            read(positions.map { cells.getOrNull(it)?.trim().orEmpty() })
        }
        .toList()
}

// ─── Places ─────────────────────────────────────────────────────────────────

/** How the datasets name the whole country, next to its 13 states and 3 federal territories. */
const val MALAYSIA = "Malaysia"

/** "W.P. Kuala Lumpur" → "Kuala Lumpur": the prefix only says that it is a federal territory. */
fun placeName(name: String): String = name.removePrefix("W.P. ")

/** The whole country first, then the states from A to Z. */
fun placesInOrder(names: Collection<String>): List<String> =
    names.distinct().sortedWith(compareBy<String>({ it != MALAYSIA }, { placeName(it) }))

/** Position of [name] when the largest value comes first, as "3 of 16". */
fun rankText(name: String, values: Map<String, Double>): String? {
    val own = values[name] ?: return null
    return "${values.values.count { it > own } + 1} of ${values.size}"
}

// ─── Figures ────────────────────────────────────────────────────────────────

/** 17406800.0 → "17.41M". Below a million every digit is shown. For tiles, where more would not fit. */
fun shortFigure(value: Double): String {
    val (scaled, suffix) = when {
        abs(value) >= 1e12 -> value / 1e12 to "T"
        abs(value) >= 1e9 -> value / 1e9 to "B"
        abs(value) >= 1e6 -> value / 1e6 to "M"
        else -> return wholeNumber(value)
    }
    return fixedNumber(scaled, if (abs(scaled) >= 100) 1 else 2) + suffix
}

/** 1234.6 → "1,235"; null → "–". */
fun wholeNumber(value: Double?): String = when {
    value == null -> "–"
    abs(value) < 0.5 -> "0"
    else -> fixedNumber(value, 0)
}

/** A change in a count: "+168,900", "-1,204" or "No change". */
fun signedCount(change: Double): String = when (val text = wholeNumber(change)) {
    "0" -> "No change"
    else -> if (change > 0) "+$text" else text
}

/** [part] of [whole] as "12.3%", or "–" when there is nothing to divide by. */
fun shareText(part: Double?, whole: Double?): String =
    if (part == null || whole == null || whole == 0.0) "–" else "${fixedNumber(part / whole * 100, 1)}%"

/** Average growth in percent that turns [from] into [to] when it repeats for [years]. */
fun growthPerYear(from: Double, to: Double, years: Int): Double? =
    if (from <= 0 || to <= 0 || years <= 0) null else ((to / from).pow(1.0 / years) - 1) * 100

/** The datasets write a year as its first day. */
fun yearDate(year: Int): String = "$year-01-01"

fun yearOf(date: String): Int? = date.take(4).toIntOrNull()
