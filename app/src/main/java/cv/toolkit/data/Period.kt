package cv.toolkit.data

import java.util.Locale

enum class Precision { YEAR, QUARTER, MONTH, DAY }

/**
 * A year, quarter, month or day as open-data tables write it. [key] is yyyyMMddHHmm, so periods
 * sort and compare as numbers; the parts the text did not give are the first of their kind.
 */
data class Period(val key: Long, val precision: Precision, val financialYear: Boolean = false) : Comparable<Period> {
    val year: Int get() = (key / 100_000_000).toInt()
    val month: Int get() = (key / 1_000_000 % 100).toInt()
    val day: Int get() = (key / 10_000 % 100).toInt()

    override fun compareTo(other: Period): Int = key.compareTo(other.key)

    fun label(precision: Precision = this.precision): String = when (precision) {
        Precision.YEAR -> if (financialYear) String.format(Locale.US, "%d/%02d", year, (year + 1) % 100) else "$year"
        Precision.QUARTER -> "Q${(month - 1) / 3 + 1} $year"
        Precision.MONTH -> "${MONTHS[month - 1]} $year"
        Precision.DAY -> "$day ${MONTHS[month - 1]} $year"
    }
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MONTH_NUMBERS = MONTHS.withIndex().associate { (i, name) -> name.lowercase(Locale.US) to i + 1 }

private const val YEAR = "((?:19|20)\\d\\d)"
private const val MONTH_NAME = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?"

private val IsoDay = Regex("$YEAR-(\\d\\d)-(\\d\\d)(?:[T ](\\d\\d):(\\d\\d).*)?")
private val SlashDay = Regex("(\\d{1,2})[/.-](\\d{1,2})[/.-]$YEAR(?:[ T].*)?")
private val YearSlashDay = Regex("$YEAR/(\\d{1,2})/(\\d{1,2})(?:[ T].*)?")
private val IsoMonth = Regex("$YEAR[-/](\\d\\d)")
private val CodedMonth = Regex("${YEAR}M(\\d\\d)(?:D(\\d\\d))?", RegexOption.IGNORE_CASE)
private val YearMonthName = Regex("$YEAR[ -]?$MONTH_NAME(?: (\\d{1,2}))?", RegexOption.IGNORE_CASE)
private val DayMonthName = Regex("(?:(\\d{1,2})[ -])?$MONTH_NAME[ -]$YEAR", RegexOption.IGNORE_CASE)
private val YearQuarter = Regex("$YEAR[ -]?(?:Q([1-4])|([1-4])Q)", RegexOption.IGNORE_CASE)
private val QuarterYear = Regex("(?:Q([1-4])|([1-4])Q)[ -]?$YEAR", RegexOption.IGNORE_CASE)
// "2025p" and "2025e" mark provisional and estimated years.
private val PlainYear = Regex("(?:FY ?)?$YEAR ?[aefpr]?", RegexOption.IGNORE_CASE)
private val SplitYear = Regex("(?:FY ?)?$YEAR[/-](?:\\d\\d)?(\\d\\d)", RegexOption.IGNORE_CASE)
private val CompactMonth = Regex("$YEAR(\\d\\d)")
private val CompactDay = Regex("$YEAR(\\d\\d)(\\d\\d)")

/**
 * Reads the ways these catalogues write a date, or returns null. [compact] also accepts "202511"
 * and "20251103", which only a column named like a date can be trusted to mean.
 */
fun parsePeriod(text: String, compact: Boolean = false): Period? {
    val value = text.trim()
    if (value.length !in 4..40) return null
    IsoDay.matchEntire(value)?.destructured?.let { (y, m, d, hour, minute) ->
        return period(y, m, d, Precision.DAY, (hour.toIntOrNull() ?: 0) * 100 + (minute.toIntOrNull() ?: 0))
    }
    PlainYear.matchEntire(value)?.destructured?.let { (y) -> return period(y, "1", "1", Precision.YEAR) }
    IsoMonth.matchEntire(value)?.destructured?.let { (y, m) -> period(y, m, "1", Precision.MONTH)?.let { return it } }
    YearQuarter.matchEntire(value)?.destructured?.let { (y, a, b) -> return quarter(y, a + b) }
    QuarterYear.matchEntire(value)?.destructured?.let { (a, b, y) -> return quarter(y, a + b) }
    YearMonthName.matchEntire(value)?.destructured?.let { (y, name, d) -> return named(y, name, d) }
    DayMonthName.matchEntire(value)?.destructured?.let { (d, name, y) -> return named(y, name, d) }
    SlashDay.matchEntire(value)?.destructured?.let { (d, m, y) -> return period(y, m, d, Precision.DAY) }
    YearSlashDay.matchEntire(value)?.destructured?.let { (y, m, d) -> return period(y, m, d, Precision.DAY) }
    CodedMonth.matchEntire(value)?.destructured?.let { (y, m, d) ->
        return period(y, m, d.ifEmpty { "1" }, if (d.isEmpty()) Precision.MONTH else Precision.DAY)
    }
    parseFinancialYear(value)?.let { return it }
    if (compact) {
        CompactMonth.matchEntire(value)?.destructured?.let { (y, m) -> return period(y, m, "1", Precision.MONTH) }
        CompactDay.matchEntire(value)?.destructured?.let { (y, m, d) -> return period(y, m, d, Precision.DAY) }
    }
    return null
}

/** "2023/24", "2023-24" or "FY2023/2024": a year that starts in one calendar year and ends in the next. */
fun parseFinancialYear(text: String): Period? {
    val (year, next) = SplitYear.matchEntire(text.trim())?.destructured ?: return null
    if ((year.toInt() + 1) % 100 != next.toInt()) return null
    return period(year, "1", "1", Precision.YEAR)?.copy(financialYear = true)
}

private fun period(year: String, month: String, day: String, precision: Precision, time: Int = 0): Period? {
    val m = month.toInt()
    val d = day.toInt()
    if (m !in 1..12 || d !in 1..31) return null
    return Period(((year.toLong() * 100 + m) * 100 + d) * 10_000 + time, precision)
}

private fun quarter(year: String, number: String) = period(year, "${number.toInt() * 3 - 2}", "1", Precision.QUARTER)

private fun named(year: String, name: String, day: String): Period? {
    val month = MONTH_NUMBERS[name.lowercase(Locale.US)] ?: return null
    return period(year, "$month", day.ifEmpty { "1" }, if (day.isEmpty()) Precision.MONTH else Precision.DAY)
}

/**
 * How precisely to write a column of periods. Yearly and monthly tables often store the first day
 * of the period ("2025-01-01"), which should read as "2025", not "1 Jan 2025".
 */
fun displayPrecision(periods: Collection<Period>): Precision {
    val finest = periods.maxOfOrNull { it.precision } ?: return Precision.YEAR
    if (finest != Precision.DAY || periods.any { it.day != 1 }) return finest
    val months = periods.mapTo(HashSet()) { it.month }
    return when {
        months == setOf(1) -> Precision.YEAR
        months.size > 1 && months.all { it % 3 == 1 } -> Precision.QUARTER
        else -> Precision.MONTH
    }
}
