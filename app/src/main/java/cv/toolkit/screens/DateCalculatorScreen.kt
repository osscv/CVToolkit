package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class DateMode(val label: String) { BETWEEN("Days between"), SHIFT("Add or subtract"), AGE("Age") }

@Composable
fun DateCalculatorScreen(navController: NavController) {
    var mode by rememberSaveable { mutableStateOf(DateMode.BETWEEN) }
    val report = remember { mutableStateOf(emptyList<Pair<String, String?>>()) }
    ToolPage(
        stringResource(R.string.date_calculator_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(report.value.isNotEmpty()) { resultReport(mode.label, report.value) } },
    ) {
        ChipSelector(DateMode.entries, mode, { mode = it }) { it.label }
        when (mode) {
            DateMode.BETWEEN -> DaysBetween { report.value = it }
            DateMode.SHIFT -> ShiftDate { report.value = it }
            DateMode.AGE -> Age { report.value = it }
        }
    }
}

@Composable
private fun DaysBetween(onReport: (List<Pair<String, String?>>) -> Unit) {
    var start by rememberSaveable { mutableLongStateOf(epochDayToday()) }
    var end by rememberSaveable { mutableLongStateOf(epochDayToday() + 30) }
    var countEnd by rememberSaveable { mutableStateOf(false) }
    val first = min(start, end)
    val last = max(start, end) + if (countEnd) 1 else 0
    val days = last - first

    SectionCard {
        SwapFields(
            onSwap = { start = end.also { end = start } },
            from = { DayField("From", start, { start = it }) },
            to = { DayField("To", end, { end = it }) },
        )
        SwitchRow("Count the last day too", countEnd, { countEnd = it })
    }
    val span = spanText(spanBetween(first, last))
    val units = listOf(
        "Weeks" to if (days % 7 == 0L) amount(days / 7, "week") else "${amount(days / 7, "week")}, ${amount(days % 7, "day")}",
        "Monday to Friday" to amount(workdaysBetween(first, last), "day"),
        "Hours" to amount(days * 24, "hour"),
    )
    SideEffect {
        onReport(listOf("From" to dateText(start), "To" to dateText(end), "Time between" to amount(days, "day"), "Years, months, days" to span) + units)
    }
    ResultFigure(
        if (end < start) "Counted backwards" else "Time between",
        amount(days, "day"),
        note = span,
        copy = days.toString(),
    )
    InfoRowsCard("In other units", units)
}

@Composable
private fun ShiftDate(onReport: (List<Pair<String, String?>>) -> Unit) {
    var start by rememberSaveable { mutableLongStateOf(epochDayToday()) }
    var subtract by rememberSaveable { mutableStateOf(false) }
    var years by rememberSaveable { mutableStateOf("") }
    var months by rememberSaveable { mutableStateOf("") }
    var weeks by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("") }

    SectionCard {
        DayField("Start date", start, { start = it })
        PillTabs(listOf(false, true), subtract, { subtract = it }) { if (it) "Subtract" else "Add" }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField("Years", years, { years = it }, {}, Modifier.weight(1f), placeholder = "0")
            NumberField("Months", months, { months = it }, {}, Modifier.weight(1f), placeholder = "0")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField("Weeks", weeks, { weeks = it }, {}, Modifier.weight(1f), placeholder = "0")
            NumberField("Days", days, { days = it }, {}, Modifier.weight(1f), placeholder = "0")
        }
    }
    val label = if (subtract) "Date before" else "Date after"
    val result = shiftDate(start, years.count(), months.count(), weeks.count(), days.count(), subtract)
    SideEffect {
        val amounts = listOf("Years" to years, "Months" to months, "Weeks" to weeks, "Days" to days).filter { it.second.count() > 0 }
        onReport(if (result == null) emptyList() else listOf("Start date" to dateText(start)) + amounts + (label to dateText(result, "EEE, d MMM yyyy")))
    }
    if (result == null) {
        ErrorCard("The result has to be between the years 1 and 9999.")
    } else {
        ResultFigure(
            label,
            dateText(result),
            note = "${dateText(result, "EEEE")}, ${amount(abs(result - start), "day")} ${if (subtract) "earlier" else "later"}",
        )
    }
}

@Composable
private fun Age(onReport: (List<Pair<String, String?>>) -> Unit) {
    var born by rememberSaveable { mutableLongStateOf(epochDay(Ymd(2000, 1, 1))) }
    val now = epochDayToday()
    SectionCard { DayField("Date of birth", born, { born = it }) }
    if (born > now) {
        SideEffect { onReport(emptyList()) }
        ErrorCard("This date is in the future. Choose a date of birth up to today.")
        return
    }
    val age = spanBetween(born, now)
    val next = nextBirthday(born, now)
    val wait = next - now
    val birthday = listOf(
        "Date" to dateText(next, "EEE, d MMM yyyy"),
        "Turns" to (dateOf(next).year - dateOf(born).year).toString(),
        "In" to when (wait) {
            0L -> "Today"
            1L -> "Tomorrow"
            else -> amount(wait, "day")
        },
    )
    val lived = listOf(
        "Born on a" to dateText(born, "EEEE"),
        "Months" to number(age.years * 12L + age.months),
        "Weeks" to number((now - born) / 7),
        "Days" to number(now - born),
        "Hours" to number((now - born) * 24),
    )
    SideEffect {
        onReport(listOf("Date of birth" to dateText(born), "Age" to spanText(age), "Next birthday" to dateText(next, "EEE, d MMM yyyy")) + lived)
    }
    ResultFigure(
        "Age",
        amount(age.years.toLong(), "year"),
        note = "${amount(age.months.toLong(), "month")} and ${amount(age.days.toLong(), "day")} since the last birthday",
        copy = spanText(age),
    )
    InfoRowsCard("Next birthday", birthday)
    InfoRowsCard("Since birth", lived)
    if (dateOf(born).let { it.month == 2 && it.day == 29 }) HintText("In years without a 29 February, the birthday counts on 1 March.")
}

private fun String.count(): Long = toLongOrNull() ?: 0

private fun number(value: Long): String = String.format(Locale.US, "%,d", value)

private fun amount(value: Long, unit: String): String = "${number(value)} $unit${if (value == 1L) "" else "s"}"

/** "1 year, 2 months, 3 days"; parts that are zero are left out. */
internal fun spanText(span: DateSpan): String {
    val parts = listOf(span.years to "year", span.months to "month", span.days to "day").filter { it.first > 0 }
    return if (parts.isEmpty()) "0 days" else parts.joinToString(", ") { amount(it.first.toLong(), it.second) }
}

/** Years and months move first, then weeks and days. Null outside the years 1 to 9999. */
internal fun shiftDate(start: Long, years: Long, months: Long, weeks: Long, days: Long, subtract: Boolean): Long? {
    val sign = if (subtract) -1 else 1
    val result = plusMonths(start, sign * (years * 12 + months)) + sign * (weeks * 7 + days)
    return result.takeIf { dateOf(it).year in 1..9999 }
}

/** The next birthday from [now] on, which may be today. */
internal fun nextBirthday(born: Long, now: Long): Long {
    val birth = dateOf(born)
    fun inYear(year: Int) =
        epochDay(if (birth.month == 2 && birth.day == 29 && !isLeapYear(year)) Ymd(year, 3, 1) else Ymd(year, birth.month, birth.day))
    val year = dateOf(now).year
    return inYear(year).takeIf { it >= now } ?: inYear(year + 1)
}
