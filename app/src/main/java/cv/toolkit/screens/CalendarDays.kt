package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.min

// Dates without a time or zone, as days since 1 Jan 1970. Counting days this way can't be thrown
// off by daylight saving, and java.time isn't there on the oldest Android this app runs on.

private const val DAY_MILLIS = 86_400_000L

/** A calendar date; [month] is 1 to 12. */
internal data class Ymd(val year: Int, val month: Int, val day: Int)

internal data class DateSpan(val years: Int, val months: Int, val days: Int)

internal fun isLeapYear(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

internal fun daysInMonth(year: Int, month: Int): Int = when (month) {
    2 -> if (isLeapYear(year)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

internal fun epochDay(date: Ymd): Long {
    // Years start in March here, so the leap day is the last day of the year.
    val year = if (date.month <= 2) date.year - 1L else date.year.toLong()
    val era = Math.floorDiv(year, 400L)
    val yearOfEra = year - era * 400
    val dayOfYear = (153 * ((date.month + 9) % 12) + 2) / 5 + date.day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}

internal fun dateOf(epochDay: Long): Ymd {
    val shifted = epochDay + 719_468
    val era = Math.floorDiv(shifted, 146_097L)
    val dayOfEra = shifted - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val monthIndex = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * monthIndex + 2) / 5 + 1).toInt()
    val month = (if (monthIndex < 10) monthIndex + 3 else monthIndex - 9).toInt()
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return Ymd(year.toInt(), month, day)
}

/** 31 Jan plus one month is the last day of February. */
internal fun plusMonths(epochDay: Long, months: Long): Long {
    val date = dateOf(epochDay)
    val total = date.year * 12L + (date.month - 1) + months
    val year = Math.floorDiv(total, 12L).toInt()
    val month = Math.floorMod(total, 12L).toInt() + 1
    return epochDay(Ymd(year, month, min(date.day, daysInMonth(year, month))))
}

/** Full years, months and days from [start] to a later [end]. */
internal fun spanBetween(start: Long, end: Long): DateSpan {
    val from = dateOf(start)
    val to = dateOf(end)
    var months = (to.year * 12L + to.month) - (from.year * 12L + from.month)
    if (to.day < from.day) months--
    return DateSpan((months / 12).toInt(), (months % 12).toInt(), (end - plusMonths(start, months)).toInt())
}

/** Mondays to Fridays from [start] up to and including the day before [end]. */
internal fun workdaysBetween(start: Long, end: Long): Long {
    val weeks = (end - start) / 7
    return weeks * 5 + (start + weeks * 7 until end).count { isoWeekday(it) <= 5 }
}

/** Monday is 1, Sunday is 7. */
internal fun isoWeekday(epochDay: Long): Int = Math.floorMod(epochDay + 3, 7L).toInt() + 1

internal fun epochDayToday(): Long = Calendar.getInstance().let {
    epochDay(Ymd(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)))
}

internal fun dateText(epochDay: Long, pattern: String = "d MMM yyyy"): String =
    SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(epochDay * DAY_MILLIS))

/** Shows a date like the app's other fields and opens the calendar when tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayField(label: String, epochDay: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val value = dateText(epochDay, "EEE, d MMM yyyy")
    Surface(
        onClick = { open = true },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "$label: $value" },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
    }
    if (open) {
        // The picker counts in UTC, which is exactly how these days are stored.
        val state = rememberDatePickerState(initialSelectedDateMillis = epochDay * DAY_MILLIS, yearRange = 1800..2200)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Math.floorDiv(it, DAY_MILLIS)) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
