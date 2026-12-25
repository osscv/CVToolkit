package cv.toolkit.data

import java.util.Locale
import kotlin.math.abs

/** Rows of a dataset as the source wrote them. A missing value is an empty string. */
data class RawTable(val columns: List<String>, val rows: List<List<String>>) {
    fun index(column: String): Int = columns.indexOf(column)
}

enum class ColumnKind {
    /** A year, quarter, month or day: what a trend runs along. */
    DATE,

    /** A measure: something it makes sense to chart and average. */
    NUMBER,

    /** A handful of repeating names, such as states: filters and rankings. */
    CATEGORY,

    /** Free text. */
    TEXT,

    /** Codes, serial numbers and coordinates: digits that measure nothing. */
    ID,
}

/** What a publisher says about a column. Anything it does not say is null and gets detected. */
data class ColumnMeta(
    val title: String? = null,
    val description: String? = null,
    val kind: ColumnKind? = null,
    val unit: String? = null,
)

data class DatasetColumn(
    val name: String,
    val title: String,
    val kind: ColumnKind,
    val unit: String? = null,
    val description: String? = null,
)

/**
 * A table with its columns understood. [names] turns coded values ("p0") into words. [choices] lists
 * the values of a column where the source knows more of them than these rows show.
 */
data class TypedTable(
    val raw: RawTable,
    val columns: List<DatasetColumn>,
    val names: Map<String, String> = emptyMap(),
    val choices: Map<String, List<String>> = emptyMap(),
) {
    fun valuesOf(column: String, limit: Int = Int.MAX_VALUE): List<String> = choices[column] ?: raw.distinct(column, limit)

    fun column(name: String?): DatasetColumn? = columns.find { it.name == name }
    fun ofKind(vararg kinds: ColumnKind): List<DatasetColumn> = columns.filter { it.kind in kinds }
    fun valueName(value: String): String = names[value] ?: readableValue(value)
}

// ─── Values ─────────────────────────────────────────────────────────────────

private val MissingWords = setOf("", "-", "–", "—", "na", "n/a", "n.a.", "n.a", "null", "nan", "..", "...", ":", "nil", "#n/a")

fun isMissing(value: String): Boolean = value.length <= 8 && value.trim().lowercase(Locale.US) in MissingWords

private val Grouped = Regex("[+-]?\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?")
private val Plain = Regex("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?")

/** "1,234.5", "(12)", "12%" and "S$5" are numbers; "1,2", "10-14" and "2 rooms" are not. */
fun parseNumber(text: String): Double? {
    var value = text.trim()
    if (value.isEmpty() || value.length > 40) return null
    val negative = value.startsWith("(") && value.endsWith(")")
    if (negative) value = value.substring(1, value.length - 1)
    value = value.removeSuffix("%").trim()
    for (currency in Currencies) if (value.startsWith(currency)) { value = value.removePrefix(currency).trim(); break }
    val number = when {
        Plain.matches(value) -> value.toDoubleOrNull()
        Grouped.matches(value) -> value.replace(",", "").toDoubleOrNull()
        else -> null
    } ?: return null
    return if (negative) -number else number
}

private val Currencies = listOf("S$", "RM", "€", "$", "£")

// ─── Column detection ───────────────────────────────────────────────────────

private const val SAMPLE = 400
const val MAX_CATEGORIES = 300

private val WordSplit = Regex("(?<=[a-z0-9])(?=[A-Z])|[^A-Za-z0-9]+")
private val DateWords = setOf("date", "year", "tahun", "month", "bulan", "quarter", "day", "tarikh", "period", "time", "datetime", "timestamp", "fy", "yr", "week", "tlist")
private val IdWords = setOf(
    "id", "code", "kod", "no", "ref", "uuid", "guid", "objectid", "postcode", "poskod", "postal", "zip", "eircode",
    "lat", "latitude", "lng", "lon", "longitude", "coord", "coords", "coordinate", "coordinates", "easting", "northing",
    "msic", "sitc", "serial", "fid", "gid", "crc",
)
private val RowNumberNames = setOf("s/n", "sn", "#", "bil", "bil.")
// Ireland's statistics office pairs every label column with a code column: STATISTIC, TLIST(M1), C02199V02655.
private val CodedName = Regex("STATISTIC|TLIST\\(.*\\)|C\\d{5}V\\d{5}")

private fun words(name: String) = name.split(WordSplit).filter { it.isNotEmpty() }.map { it.lowercase(Locale.US) }

private fun isIdName(name: String): Boolean {
    if (CodedName.matches(name.trim())) return true
    if (name.trim().lowercase(Locale.US) in RowNumberNames) return true
    val words = words(name)
    // "No. of births" and "Number at work" are counts; "Registration no" and "No" are not.
    return words.withIndex().any { (i, word) -> word in IdWords && !(word == "no" && i == 0 && words.size > 1) }
}

private fun isDateName(name: String) = words(name).any { it in DateWords }

private fun <T> List<T>.sample(size: Int): List<T> =
    if (this.size <= size) this else List(size) { this[(it.toLong() * this.size / size).toInt()] }

/** Works out what a column holds from its values, with its name settling the unclear cases. */
fun detectKind(name: String, values: List<String>): ColumnKind {
    val known = values.sample(SAMPLE).filterNot(::isMissing)
    if (known.isEmpty()) return ColumnKind.TEXT
    if (isIdName(name)) return ColumnKind.ID

    fun share(test: (String) -> Boolean) = known.count(test) / known.size.toFloat()

    val datesByName = isDateName(name)
    val onlyDigits = known.all { value -> value.all(Char::isDigit) }
    // Bare digits are dates only in a column that says so: 2,019 people is not a year.
    if ((!onlyDigits || datesByName) && share { (if (datesByName) readPeriod(it) else parsePeriod(it)) != null } >= 0.9f) return ColumnKind.DATE

    if (share { parseNumber(it) != null } >= 0.8f) {
        return if (isRowNumber(known) || hasLeadingZeros(known)) ColumnKind.ID else ColumnKind.NUMBER
    }

    val distinct = known.toSet().size
    val typicalLength = known.sumOf { it.length } / known.size
    return if (distinct <= MAX_CATEGORIES && typicalLength <= 48) ColumnKind.CATEGORY else ColumnKind.TEXT
}

/** "0111" is a code or a phone number; a measure would be written "111". */
private fun hasLeadingZeros(values: List<String>) = values.any { it.length > 1 && it[0] == '0' && it.all(Char::isDigit) }

/** 1, 2, 3… down the whole column. */
private fun isRowNumber(values: List<String>): Boolean {
    if (values.size < 5) return false
    val numbers = values.map { it.trim().toLongOrNull() ?: return false }
    val step = numbers[1] - numbers[0]
    return numbers[0] in 0L..1L && step > 0 && numbers.zipWithNext().all { (a, b) -> b - a in step - 1..step + 1 && b > a }
}

fun typeColumns(
    raw: RawTable,
    meta: Map<String, ColumnMeta> = emptyMap(),
    names: Map<String, String> = emptyMap(),
    choices: Map<String, List<String>> = emptyMap(),
): TypedTable {
    val columns = raw.columns.mapIndexed { i, name ->
        val known = meta[name]
        val declared = known?.kind
        val kind = when (declared) {
            null -> detectKind(name, raw.rows.map { it[i] })
            // "Text" may be a name worth filtering by, free text, or codes written in digits.
            ColumnKind.TEXT, ColumnKind.CATEGORY -> {
                val detected = detectKind(name, raw.rows.map { it[i] })
                val digits = detected == ColumnKind.NUMBER || (detected == ColumnKind.ID && !isIdName(name))
                when {
                    !digits && declared == ColumnKind.TEXT -> detected
                    raw.distinct(name, MAX_CATEGORIES + 1).size <= MAX_CATEGORIES -> ColumnKind.CATEGORY
                    digits -> ColumnKind.ID
                    else -> ColumnKind.TEXT
                }
            }
            // Years and postcodes are declared as integers too.
            ColumnKind.NUMBER -> when {
                isIdName(name) -> ColumnKind.ID
                isDateName(name) && detectKind(name, raw.rows.map { it[i] }) == ColumnKind.DATE -> ColumnKind.DATE
                else -> ColumnKind.NUMBER
            }
            else -> declared
        }
        DatasetColumn(
            name = name,
            title = known?.title?.ifBlank { null } ?: columnTitle(name),
            kind = kind,
            unit = if (kind == ColumnKind.NUMBER) known?.unit else null,
            description = known?.description?.ifBlank { null },
        )
    }
    return TypedTable(raw, columns, names, choices)
}

/** "flat_type" → "Flat type", "SHOUTING NAME" → "Shouting name"; a name already written for people stays. */
fun columnTitle(name: String): String {
    val text = name.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
    if (text.isEmpty()) return "Column"
    val readable = '_' !in name && text.any(Char::isLowerCase) && text.first().isUpperCase()
    if (readable || (text.length <= 3 && text.none(Char::isLowerCase))) return text
    val lower = if (text.none(Char::isLowerCase)) text.lowercase(Locale.US) else text
    return lower.replaceFirstChar { it.titlecase(Locale.US) }
}

private val MachineName = Regex("[a-z0-9]+(?:_[a-z0-9]+)+|[a-z]{4,}")

/** "all_fuels" → "All fuels", "petrol" → "Petrol"; anything written for people stays. */
fun readableValue(value: String): String = if (MachineName.matches(value)) columnTitle(value) else value

// ─── Wide tables ────────────────────────────────────────────────────────────

const val PERIOD_COLUMN = "Period"
const val VALUE_COLUMN = "Value"

private val PeriodNote = Regex("\\s*\\(.*\\)$")
private val MarkedYear = Regex("\\d{4} ?[aefpr]", RegexOption.IGNORE_CASE)

/** The period in a cell known to hold one, allowing a remark behind it: "2025 (Jan-Nov)". */
fun readPeriod(text: String): Period? = parsePeriod(text, compact = true) ?: parsePeriod(text.replace(PeriodNote, ""))

/** Keeps the remarks publishers put on a period, such as "2025p" for provisional. */
fun periodText(text: String, period: Period, precision: Precision): String {
    val note = PeriodNote.find(text)?.value?.trim()?.let { " $it" }.orEmpty()
    val bare = text.replace(PeriodNote, "").trim()
    return (if (precision == Precision.YEAR && MarkedYear.matches(bare)) bare else period.label(precision)) + note
}

/**
 * Many tables have one column per year. Turns those into a period and a value on each row, so
 * they chart and filter like any other table. Returns the table unchanged when it is not wide.
 */
fun unpivot(table: RawTable): RawTable {
    val periodColumns = table.columns.indices.filter { i ->
        parsePeriod(table.columns[i].replace(PeriodNote, "")) != null
    }
    if (periodColumns.size < 2 || periodColumns.size * 2 < table.columns.size - 1) return table
    if (PERIOD_COLUMN in table.columns || VALUE_COLUMN in table.columns) return table
    val periodSet = periodColumns.toSet()
    val kept = table.columns.indices.filter { it !in periodSet }
    val labels = periodColumns.associateWith { table.columns[it].replace('\n', ' ').trim() }
    val seen = HashMap<List<String>, Int>()
    val rows = table.rows.flatMap { row ->
        var fixed = kept.map { row[it].trim() }
        // "Males" under one heading and "Males" under the next are different series.
        val repeat = (seen[fixed] ?: 0) + 1
        seen[fixed] = repeat
        if (repeat > 1 && fixed.isNotEmpty()) fixed = listOf("${fixed[0]} ($repeat)") + fixed.drop(1)
        periodColumns.mapNotNull { i -> if (isMissing(row[i])) null else fixed + labels.getValue(i) + row[i] }
    }
    return RawTable(kept.map { table.columns[it] } + PERIOD_COLUMN + VALUE_COLUMN, rows)
}

// ─── What to show ───────────────────────────────────────────────────────────

/** The chosen figure, what it runs along, and the one value each filter column is held at. */
data class ViewChoice(
    val value: String?,
    val along: String?,
    val filters: Map<String, String> = emptyMap(),
)

enum class Combine { AVERAGE, TOTAL }

private val TotalWords = listOf("overall", "all", "both", "total", "jumlah", "both sexes", "all ages", "malaysia", "singapore", "ireland", "p0", "abs")

/** The value that stands for everything in a category column ("Overall", "Both sexes"), if there is one. */
fun totalValue(values: Collection<String>): String? {
    fun plain(value: String) = value.trim().lowercase(Locale.US).replace('_', ' ')
    val byName = values.associateBy(::plain)
    TotalWords.forEach { word -> byName[word]?.let { return it } }
    return values.firstOrNull { value ->
        val text = plain(value)
        text.startsWith("overall") || text.startsWith("all ") || text.startsWith("total")
    }
}

private val CountryNames = setOf("malaysia", "singapore", "ireland")

/** Splits off the entry that sums up the others. A country is one only if it does add up; else it is one of many. */
fun splitTotal(points: List<SeriesPoint>): Pair<SeriesPoint?, List<SeriesPoint>> {
    val name = totalValue(points.map { it.label }) ?: return null to points
    val total = points.first { it.label == name }
    val others = points - total
    if (others.isEmpty()) return null to points
    if (name.trim().lowercase(Locale.US) in CountryNames) {
        val sum = others.sumOf { it.value }
        if (abs(sum - total.value) > abs(total.value) * 0.02) return null to points
    }
    return total to others
}

private val MonthStarts = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private val DayStarts = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
private val LongDays = setOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
private val LongMonths = setOf(
    "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
)
private val FirstNumber = Regex("\\d+")

/** Months, weekdays and age groups in the order people expect them, or null when the names have none. */
fun inNaturalOrder(points: List<SeriesPoint>): List<SeriesPoint>? {
    if (points.size < 3) return null
    val names = points.map { it.label.trim().lowercase(Locale.US) }
    fun ranks(starts: List<String>, full: Set<String>) = names.map { name -> if (name.length == 3 || name in full) starts.indexOf(name.take(3)) else -1 }
    for (ranks in listOf(ranks(MonthStarts, LongMonths), ranks(DayStarts, LongDays))) {
        if (ranks.all { it >= 0 }) return points.zip(ranks).sortedBy { it.second }.map { it.first }
    }
    // "0-4", "5-9", "85 and over"; one may start with a word, such as "Under 15".
    if (names.count { it.first().isDigit() } >= names.size - 1) {
        val starts = names.map { FirstNumber.find(it)?.value?.toDoubleOrNull() ?: return null }
        return points.zip(starts).sortedWith(compareBy({ it.second }, { it.first.label.first().isDigit() })).map { it.first }
    }
    return null
}

/** Distinct values of a column in order of appearance, without the missing ones. */
fun RawTable.distinct(column: String, limit: Int = Int.MAX_VALUE): List<String> {
    val i = index(column)
    if (i < 0) return emptyList()
    val seen = LinkedHashSet<String>()
    for (row in rows) {
        if (!isMissing(row[i])) seen.add(row[i])
        if (seen.size >= limit) break
    }
    return seen.toList()
}

private val VagueMeasures = setOf("rank", "row", "position", "digits", "sort")
private val LikelyMeasures = setOf("value", "price", "amount", "population", "count", "number", "total", "index", "abs")

fun defaultValueColumn(table: TypedTable): DatasetColumn? {
    val numbers = table.ofKind(ColumnKind.NUMBER)
    // Some tables keep a sparse column of remarks in digits; the figure is the column that is filled in.
    fun filled(column: DatasetColumn) = table.raw.index(column.name).let { i ->
        val sample = table.raw.rows.sample(SAMPLE)
        sample.isEmpty() || sample.count { !isMissing(it[i]) } * 2 >= sample.size
    }
    return numbers.firstOrNull { it.name.equals(VALUE_COLUMN, ignoreCase = true) }
        ?: numbers.firstOrNull { words(it.name).any { word -> word in LikelyMeasures } && filled(it) }
        ?: numbers.firstOrNull { words(it.name).none { word -> word in VagueMeasures } && filled(it) }
        ?: numbers.firstOrNull()
}

/** Date first; failing that, the category that tells the most rows apart. */
fun defaultAlongColumn(table: TypedTable): DatasetColumn? {
    val dates = table.ofKind(ColumnKind.DATE).filter { table.raw.distinct(it.name, 2).size > 1 }
    dates.firstOrNull { isDateName(it.name) }?.let { return it }
    dates.firstOrNull()?.let { return it }
    return table.ofKind(ColumnKind.CATEGORY).maxByOrNull { table.raw.distinct(it.name).size }
        ?: table.ofKind(ColumnKind.TEXT).firstOrNull()
}

/** Columns that can hold the picture still while it runs along [along]. */
fun filterColumns(table: TypedTable, along: String?): List<DatasetColumn> {
    val alongDate = table.column(along)?.kind == ColumnKind.DATE
    return table.columns.filter { column ->
        column.name != along &&
            (column.kind == ColumnKind.CATEGORY || (column.kind == ColumnKind.DATE && !alongDate)) &&
            table.valuesOf(column.name, MAX_CATEGORIES + 1).size in 2..MAX_CATEGORIES
    }
}

/**
 * Whether the table has one row for each combination of its categories, like a statistical table,
 * rather than one row per event, like a list of sales.
 */
private fun isPanel(raw: RawTable, along: Int, categories: List<Int>): Boolean {
    if (PERIOD_COLUMN in raw.columns) return true
    val rows = raw.rows.sample(4000)
    val keys = rows.mapTo(HashSet()) { row -> categories.mapTo(arrayListOf(row[along])) { row[it] } }
    return keys.size >= rows.size * 0.99
}

/**
 * Filters that leave one row per step along [along]: the overall figure where the data has one,
 * otherwise the first value that covers most steps. Columns where no single value does stay open
 * and their rows are combined, as are the rows of a table that lists events.
 */
fun defaultFilters(table: TypedTable, value: String?, along: String?): Map<String, String> {
    val raw = table.raw
    val alongIndex = raw.index(along ?: return emptyMap())
    val valueIndex = value?.let(raw::index) ?: -1
    if (alongIndex < 0) return emptyMap()
    var rows = raw.rows.filter { !isMissing(it[alongIndex]) && (valueIndex < 0 || !isMissing(it[valueIndex])) }
    val chosen = LinkedHashMap<String, String>()

    fun steps(of: List<List<String>>) = of.mapTo(HashSet()) { it[alongIndex] }.size
    fun hold(column: DatasetColumn, held: String) {
        val i = raw.index(column.name)
        chosen[column.name] = held
        rows = rows.filter { it[i] == held }
    }

    val columns = filterColumns(table, along)
    for (column in columns) {
        val i = raw.index(column.name)
        val here = rows.mapTo(LinkedHashSet()) { it[i] }
        // One value in these rows but more in the file: the others follow further down.
        val held = totalValue(here) ?: here.singleOrNull()?.takeUnless(::isMissing)
        if (held != null) hold(column, held)
    }
    if (!isPanel(raw, alongIndex, columns.map { raw.index(it.name) })) return chosen
    for (column in columns.filter { it.name !in chosen }) {
        val steps = steps(rows)
        if (rows.size <= steps) break
        val i = raw.index(column.name)
        val values = rows.mapTo(LinkedHashSet()) { it[i] }.filterNot(::isMissing)
        if (values.size < 2) continue
        val held = if (column.kind == ColumnKind.DATE) {
            values.maxByOrNull { readPeriod(it)?.key ?: 0L }
        } else {
            values.take(12).firstOrNull { candidate -> steps(rows.filter { it[i] == candidate }) * 5 >= steps * 3 }
        }
        if (held != null) hold(column, held)
    }
    return chosen
}

fun defaultChoice(table: TypedTable): ViewChoice {
    val value = defaultValueColumn(table)?.name
    val along = defaultAlongColumn(table)?.name
    return ViewChoice(value, along, defaultFilters(table, value, along))
}

fun RawTable.filtered(filters: Map<String, String>): List<List<String>> {
    val tests = filters.mapNotNull { (column, value) -> index(column).takeIf { it >= 0 }?.to(value) }
    return if (tests.isEmpty()) rows else rows.filter { row -> tests.all { (i, value) -> row[i] == value } }
}

// ─── Series and figures ─────────────────────────────────────────────────────

/** One step of a chart: its name, its figure and how many rows went into it. */
data class SeriesPoint(val label: String, val value: Double, val rows: Int, val period: Period? = null)

/**
 * The figures behind a choice: in time order along a date, otherwise highest first. Rows that
 * share a step are combined. Rows without a figure are left out rather than counted as zero.
 */
fun buildSeries(table: TypedTable, choice: ViewChoice, combine: Combine = Combine.AVERAGE): List<SeriesPoint> {
    val raw = table.raw
    val along = table.column(choice.along) ?: return emptyList()
    val alongIndex = raw.index(along.name)
    val valueIndex = raw.index(choice.value ?: return emptyList())
    if (valueIndex < 0) return emptyList()

    val figures = LinkedHashMap<String, MutableList<Double>>()
    for (row in raw.filtered(choice.filters)) {
        if (isMissing(row[alongIndex])) continue
        val number = parseNumber(row[valueIndex]) ?: continue
        figures.getOrPut(row[alongIndex]) { ArrayList(1) }.add(number)
    }
    fun combined(numbers: List<Double>) = if (combine == Combine.TOTAL) numbers.sum() else numbers.average()

    if (along.kind != ColumnKind.DATE) {
        return figures.map { (label, numbers) -> SeriesPoint(table.valueName(label), combined(numbers), numbers.size) }
            .sortedByDescending { it.value }
    }
    val periods = figures.keys.mapNotNull { text -> readPeriod(text)?.let { text to it } }
    val precision = displayPrecision(periods.map { it.second })
    return periods.sortedBy { it.second }.map { (text, period) ->
        val numbers = figures.getValue(text)
        SeriesPoint(periodText(text, period, precision), combined(numbers), numbers.size, period)
    }
}

data class SeriesStats(val average: Double, val min: SeriesPoint, val max: SeriesPoint, val total: Double)

fun seriesStats(points: List<SeriesPoint>): SeriesStats? {
    if (points.isEmpty()) return null
    val total = points.sumOf { it.value }
    val average = total / points.size
    // "122,299.28 cars" says no more than "122,299 cars".
    val whole = abs(average) >= 1000 && points.all { it.value % 1.0 == 0.0 }
    return SeriesStats(if (whole) Math.rint(average) else average, points.minBy { it.value }, points.maxBy { it.value }, total)
}

/** The other values of [column] at the last step of [choice], highest first, to put its figure in context. */
fun compareAtLatest(table: TypedTable, choice: ViewChoice, column: String): Pair<Period, List<SeriesPoint>>? {
    val along = choice.along ?: return null
    if (table.column(along)?.kind != ColumnKind.DATE) return null
    val alongIndex = table.raw.index(along)
    val others = choice.filters - column
    val latest = table.raw.filtered(others)
        .mapNotNullTo(HashSet()) { row -> row[alongIndex].takeUnless(::isMissing) }
        .mapNotNull { text -> readPeriod(text)?.let { text to it } }
        .maxByOrNull { it.second } ?: return null
    val points = buildSeries(table, ViewChoice(choice.value, column, others + (along to latest.first)))
    // The total is not one of the things being compared.
    val compared = splitTotal(points).second
    return if (compared.size < 2) null else latest.second to compared
}

/** What the chosen figure is counted in, where the table has a column that says so. */
fun figureUnit(table: TypedTable, choice: ViewChoice): String? {
    table.column(choice.value)?.unit?.let { return it }
    val column = table.columns.find { it.name.trim().lowercase(Locale.US) in setOf("unit", "units", "unit of measure") } ?: return null
    val i = table.raw.index(column.name)
    val unit = table.raw.filtered(choice.filters).mapTo(HashSet()) { it[i].trim() }.singleOrNull() ?: return null
    return unit.takeUnless { isMissing(it) || it.equals("number", ignoreCase = true) || it.length > 28 }
}

/** At most [max] points, evenly spread and always ending on the last, so a daily series of decades still draws. */
fun <T> thin(points: List<T>, max: Int): List<T> =
    if (points.size <= max) points else List(max) { points[((it + 1L) * points.size / max - 1).toInt()] }

/** Two decimals for ordinary figures, more for small ones that would otherwise read as zero. */
fun figureDecimals(value: Double): Int = when {
    value == 0.0 || abs(value) >= 1 -> 2
    abs(value) >= 0.01 -> 3
    else -> 5
}
