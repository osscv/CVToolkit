package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Age
import cv.toolkit.data.BirthCalendar
import cv.toolkit.data.CivilDay
import cv.toolkit.data.ageOn
import cv.toolkit.data.dayLabel
import cv.toolkit.data.daysToBirthday
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.loadCsv
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.openDataFile
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.weekdayName
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.GregorianCalendar

private const val DAY_MILLIS = 86_400_000L

private class BirthdayData(
    val calendar: BirthCalendar,
    /** Births per 1,000 people, by year; the statistics department starts in 2000. */
    val rates: Map<Int, Double>,
)

private suspend fun loadBirths(refresh: Boolean): BirthdayData = coroutineScope {
    val rates = async {
        loadOrNull {
            loadCsv(statisticsFile("demography/birth"), listOf("date", "rate"), refresh) { (date, rate) ->
                val year = yearOf(date)
                val value = rate.toDoubleOrNull()
                if (year == null || value == null) null else year to value
            }.toMap()
        }
    }
    val days = loadCsv(openDataFile("demography/births"), listOf("date", "births"), refresh) { (date, births) ->
        val day = CivilDay.parse(date)
        val count = births.toIntOrNull()
        if (day == null || count == null) null else day to count
    }
    val calendar = withContext(Dispatchers.Default) { BirthCalendar(days) }
    BirthdayData(calendar, rates.await().orEmpty())
}

// Not Calendar.getInstance(), which counts Buddhist years on phones set to Thai.
private fun today(): CivilDay = GregorianCalendar().let {
    CivilDay(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH))
}

private fun counted(count: Int, noun: String): String = "${wholeNumber(count.toDouble())} $noun${if (count == 1) "" else "s"}"

internal fun ageNote(age: Age): String = "and ${counted(age.months, "month")}, ${counted(age.days, "day")}"

@Composable
fun BirthdayExplorerScreen(navController: NavController) {
    val loader = rememberLoader { refresh -> loadBirths(refresh) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val born = remember(chosen) { chosen?.let { CivilDay.parse(it) } }
    val now = remember { today() }

    if (picking) {
        BirthdayPicker(
            selected = born ?: CivilDay(2000, 1, 1),
            first = CivilDay(1920, 1, 1),
            last = now,
            onPick = { chosen = it.toString() },
            onDismiss = { picking = false },
        )
    }

    DataPage(
        title = stringResource(R.string.birthday_explorer_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "National Registration Department and Department of Statistics Malaysia, via data.gov.my. Counts births registered in Malaysia.",
        filters = if (born == null) null else {
            { DateField("Birthday", dayLabel(born.toString())) { picking = true } }
        },
    ) { data ->
        if (born == null) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Filled.Cake,
                    title = "Pick a birthday",
                    message = "See how many babies were born in Malaysia on that day, in any year since 1920.",
                    action = { ActionButton("Choose a date", { picking = true }) },
                )
            }
            return@DataPage
        }
        val births = data.calendar.on(born)
        val year = data.calendar.inYear(born.year)
        val fullYear = year.takeIf { it.size == born.daysInYear }
        val anniversary = dayLabel(born.toString()).substringBeforeLast(' ')
        val sameDay = data.calendar.sameDay(born.month, born.day)

        item(key = "hero") {
            if (births != null) {
                HeroStat(
                    label = "Babies born in Malaysia that day",
                    value = wholeNumber(births.toDouble()),
                    period = weekdayName(born.toString()),
                    change = percentChange(year.average(), births.toDouble()),
                    changeNote = "against an average day in ${born.year}",
                )
            } else {
                SectionCard(title = "No count for this day") {
                    Text(
                        "Daily births are published up to ${dayLabel(data.calendar.last.toString())}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "tiles") {
            StatGrid(
                buildList {
                    ageOn(now, born)?.let { age ->
                        add(Stat("Age today", counted(age.years, "year"), note = ageNote(age)))
                        add(Stat("Days since birth", wholeNumber((now.epochDay - born.epochDay).toDouble())))
                    }
                    if (births != null && fullYear != null) {
                        val rank = fullYear.count { it > births } + 1
                        add(Stat("Rank in ${born.year}", "$rank", note = "of ${born.daysInYear} days, most births first"))
                        add(Stat("Born in ${born.year}", wholeNumber(fullYear.sum().toDouble()), note = "${wholeNumber(fullYear.average())} a day"))
                    }
                    data.rates[born.year]?.let { add(Stat("Birth rate in ${born.year}", fixedNumber(it, 1), note = "per 1,000 people")) }
                    val wait = daysToBirthday(now, born)
                    add(
                        Stat(
                            "Next birthday", if (wait == 0) "Today" else counted(wait, "day"),
                            note = weekdayName(CivilDay.ofEpochDay(now.epochDay + wait).toString()),
                        ),
                    )
                },
            )
        }
        item(key = "date") {
            SectionCard(title = "About the date") {
                Column {
                    InfoRow("Day of the week", weekdayName(born.toString()))
                    RowDivider()
                    InfoRow("Day of the year", "${born.dayOfYear} of ${born.daysInYear}")
                    RowDivider()
                    InfoRow("Week of the year", "${born.isoWeek}")
                }
            }
        }
        if (sameDay.isNotEmpty()) {
            item(key = "same-day") {
                RangeChartCard(
                    title = "Births on $anniversary, year by year",
                    series = listOf(RangeSeries("Births", extendedColors.chart[0], sameDay)),
                    ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                    initial = HistoryRange.ALL,
                    dateLabel = ::yearLabel,
                    valueFormat = { wholeNumber(it) },
                )
            }
            item(key = "table") {
                DataTable(
                    title = "$anniversary in other years",
                    columns = listOf("Year", "Births"),
                    rows = sameDay.asReversed().map { DataRow(yearLabel(it.date), listOf(wholeNumber(it.value)), note = weekdayName(it.date)) },
                )
            }
        }
    }
}

/** Looks like a `SelectField`, but opens a calendar. */
@Composable
private fun DateField(label: String, value: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = "$label: $value" },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
            Icon(Icons.Filled.CalendarMonth, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthdayPicker(selected: CivilDay, first: CivilDay, last: CivilDay, onPick: (CivilDay) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selected.epochDay * DAY_MILLIS,
        yearRange = first.year..last.year,
        selectableDates = remember(last) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= last.epochDay * DAY_MILLIS
                override fun isSelectableYear(year: Int): Boolean = year in first.year..last.year
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onPick(CivilDay.ofEpochDay(it.floorDiv(DAY_MILLIS).toInt())) }
                    onDismiss()
                },
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state)
    }
}
