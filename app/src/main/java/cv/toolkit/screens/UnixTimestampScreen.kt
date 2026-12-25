package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

@Composable
fun UnixTimestampScreen(navController: NavController) {
    var inMillis by rememberSaveable { mutableStateOf(false) }
    var stampText by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf("") }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000 - System.currentTimeMillis() % 1000)
            value = System.currentTimeMillis()
        }
    }
    val zone = TimeZone.getDefault()
    val stamp = readTimestamp(stampText, inMillis)
    val date = parseDateText(dateText, zone)

    fun written(millis: Long) = (if (inMillis) millis else Math.floorDiv(millis, 1000L)).toString()

    val stampRows = if (stamp == null) emptyList() else listOf(
        "Your time" to stampDate(stamp.millis, zone, "EEE, d MMM yyyy, HH:mm:ss z"),
        "UTC" to stampDate(stamp.millis, utcZone, "EEE, d MMM yyyy, HH:mm:ss"),
        "ISO 8601" to stampDate(stamp.millis, zone, "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US),
        "RFC 2822" to stampDate(stamp.millis, zone, "EEE, dd MMM yyyy HH:mm:ss Z", Locale.US),
    )
    val dateRow = date?.let { stampDate(it, zone, "EEEE, d MMMM yyyy, HH:mm:ss") to written(it) }

    ToolPage(
        stringResource(R.string.unix_timestamp_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(stamp != null || date != null) {
                val typed = if (stamp == null) emptyList() else listOf("Timestamp" to stampText.trim())
                resultReport("Unix timestamp", typed + stampRows + listOfNotNull(dateRow))
            }
        },
    ) {
        ResultFigure("Now", written(now), note = stampDate(now, zone, "EEE, d MMM yyyy, HH:mm:ss")) {
            PillTabs(listOf(false, true), inMillis, { inMillis = it }) { if (it) "Milliseconds" else "Seconds" }
        }
        SectionCard(title = "Timestamp to date") {
            AppTextField(
                value = stampText,
                onValueChange = { stampText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Timestamp") },
                placeholder = { Text("1735128000") },
                trailingIcon = { SignButton(stampText) { stampText = it } },
                supportingText = when {
                    stampText.isBlank() -> null
                    stamp == null -> {
                        { Text("Enter a whole number for a date between the years 1 and 9999") }
                    }
                    stamp.unit != (if (inMillis) "milliseconds" else "seconds") -> {
                        { Text("Read as ${stamp.unit}, because the number is that long") }
                    }
                    else -> null
                },
                isError = stampText.isNotBlank() && stamp == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            )
            if (stampRows.isNotEmpty()) {
                Column {
                    stampRows.forEachIndexed { index, (label, value) ->
                        if (index > 0) RowDivider()
                        // The last two are written for programs.
                        CopyRow(label, value, mono = index >= 2)
                    }
                }
            }
        }
        SectionCard(
            title = "Date to timestamp",
            trailing = {
                TextButton(onClick = { dateText = stampDate(System.currentTimeMillis(), zone, "yyyy-MM-dd HH:mm:ss", Locale.US) }) { Text("Use now") }
            },
        ) {
            AppTextField(
                value = dateText,
                onValueChange = { dateText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Date and time") },
                placeholder = { Text("2026-12-25 18:30:00") },
                supportingText = {
                    Text(
                        if (dateText.isNotBlank() && date == null) "Write the date like 2026-12-25, 25-12-2026 or 12/25/2026"
                        else "Your time zone, unless the text ends in Z or an offset like +08:00",
                    )
                },
                isError = dateText.isNotBlank() && date == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
            dateRow?.let { (label, value) -> CopyRow(label, value) }
        }
        InfoRowsCard(
            "Well-known timestamps",
            listOf(
                "Start of Unix time, 1 Jan 1970" to written(0),
                "Year 2000, 1 Jan 2000" to written(946684800_000),
                "Last 32-bit second, 19 Jan 2038" to written(2147483647_000),
            ),
            mono = true,
        )
    }
}

private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")

private fun stampDate(millis: Long, zone: TimeZone, pattern: String, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat(pattern, locale).apply {
        // Today's calendar for all years, as ISO 8601 asks, instead of switching to the Julian one before 1582.
        setCalendar(GregorianCalendar(zone, locale).apply { gregorianChange = Date(Long.MIN_VALUE) })
    }.format(Date(millis))

internal data class ReadTimestamp(val millis: Long, val unit: String)

private const val FIRST_MILLI = -62_135_596_800_000L
private const val LAST_MILLI = 253_402_300_799_999L

/** Milliseconds for a typed timestamp. Numbers too long for the chosen unit are read in the smaller one they fit. */
internal fun readTimestamp(text: String, inMillis: Boolean): ReadTimestamp? {
    val digits = text.trim().filterNot { it == ',' || it == ' ' || it == '_' }.replace('\u2212', '-')
    val number = digits.toLongOrNull() ?: return null
    val (millis, unit) = when {
        number in -99_999_999_999_999..99_999_999_999_999 && (inMillis || number !in -99_999_999_999..99_999_999_999) -> number to "milliseconds"
        number in -99_999_999_999..99_999_999_999 -> number * 1000 to "seconds"
        number in -99_999_999_999_999_999..99_999_999_999_999_999 -> Math.floorDiv(number, 1000L) to "microseconds"
        else -> Math.floorDiv(number, 1_000_000L) to "nanoseconds"
    }
    return if (millis in FIRST_MILLI..LAST_MILLI) ReadTimestamp(millis, unit) else null
}

private val dateTextPattern = Regex(
    """(?:(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})|(\d{1,2})([-/.])(\d{1,2})\5(\d{4}))""" +
        """(?:[T,\s]\s*(\d{1,2}):(\d{2})(?::(\d{2})(?:[.,](\d{1,9}))?)?\s*([AaPp][Mm])?)?\s*(Z|z|UTC|GMT|[+-]\d{2}:?\d{2})?""",
)

/**
 * Reads 2026-12-25, 2026/12/25, 25-12-2026 and 12/25/2026 with an optional time and zone.
 * With slashes the month comes first, unless that number can only be a day.
 */
internal fun parseDateText(text: String, zone: TimeZone): Long? {
    val plain = text.trim().map { if (it.isDigit()) '0' + Character.digit(it, 10) else it }.joinToString("")
    val parts = dateTextPattern.matchEntire(plain)?.groupValues ?: return null
    val year: Int
    val month: Int
    val day: Int
    if (parts[1].isNotEmpty()) {
        year = parts[1].toInt()
        month = parts[2].toInt()
        day = parts[3].toInt()
    } else {
        val first = parts[4].toInt()
        val second = parts[6].toInt()
        val monthFirst = parts[5] == "/" && first <= 12
        year = parts[7].toInt()
        month = if (monthFirst) first else second
        day = if (monthFirst) second else first
    }
    if (year < 1 || month !in 1..12 || day !in 1..daysInMonth(year, month)) return null

    var hour = parts[8].ifEmpty { "0" }.toInt()
    val minute = parts[9].ifEmpty { "0" }.toInt()
    val second = parts[10].ifEmpty { "0" }.toInt()
    val milli = parts[11].padEnd(3, '0').take(3).toInt()
    val half = parts[12].lowercase(Locale.ROOT)
    if (half.isNotEmpty()) {
        if (hour !in 1..12) return null
        hour = hour % 12 + if (half == "pm") 12 else 0
    }
    if (hour > 23 || minute > 59 || second > 59) return null

    val written = parts[13]
    val used = when {
        written.isEmpty() -> zone
        written[0] == '+' || written[0] == '-' -> {
            if (written.substring(1, 3).toInt() > 14) return null
            TimeZone.getTimeZone("GMT$written")
        }
        else -> utcZone
    }
    return GregorianCalendar(used, Locale.US).apply {
        gregorianChange = Date(Long.MIN_VALUE)
        clear()
        set(year, month - 1, day, hour, minute, second)
    }.timeInMillis + milli
}
