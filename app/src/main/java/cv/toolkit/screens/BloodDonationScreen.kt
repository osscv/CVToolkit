package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.dayLabel
import cv.toolkit.data.daysBefore
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.monthLabel
import cv.toolkit.data.monthsBefore
import cv.toolkit.data.shortFigure
import cv.toolkit.data.weekdayName
import cv.toolkit.data.wholeNumber
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.DonutChart
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** Donations of one blood group on one day; group "all" is that day's total. */
internal data class DonationRow(
    val date: String?,
    @SerializedName("blood_type") val group: String?,
    val donations: Double?,
)

private enum class BloodGroup(val label: String, val code: String) {
    ALL("All groups", "all"),
    O("O", "o"),
    A("A", "a"),
    B("B", "b"),
    AB("AB", "ab"),
}

// Two years and ten days, five rows a day: enough to compare the last twelve months with the twelve before.
private const val ROWS = 5 * 741

internal fun donationsOf(rows: List<DonationRow>, group: String): List<Dated> = rows
    .mapNotNull { row -> if (row.group == group && row.date != null && row.donations != null) Dated(row.date, row.donations) else null }
    .sortedBy { it.date }

/** Those after [from] and up to [to], both ISO days. */
internal fun List<Dated>.between(from: String, to: String): List<Dated> = filter { it.date > from && it.date <= to }

/** Totals of the months that are complete: a month still running, or cut off at the start, would look like a slump. */
internal fun fullMonths(days: List<Dated>): List<Dated> = days
    .groupBy { it.date.take(7) }
    .toSortedMap()
    .filter { (month, same) ->
        val nextMonth = monthsBefore("$month-01", -1)
        same.any { it.date == "$month-01" } && same.any { it.date == daysBefore(nextMonth, 1) }
    }
    .map { (month, same) -> Dated("$month-01", same.sumOf { it.value }) }

private fun List<Dated>.averageOrNull(): Double? = if (isEmpty()) null else map { it.value }.average()

@Composable
fun BloodDonationScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        val rows: List<DonationRow> = OpenData.json(
            malaysiaDataset("blood_donations", limit = ROWS),
            object : TypeToken<List<DonationRow>>() {}.type,
            refresh,
        )
        BloodGroup.entries.associate { it.code to donationsOf(rows, it.code) }.also {
            if (it["all"].isNullOrEmpty()) throw IllegalStateException("No donations were published. Try again later.")
        }
    }
    var group by rememberSaveable { mutableStateOf(BloodGroup.ALL) }
    val days = remember(loader.data, group) { loader.data?.get(group.code).orEmpty() }

    DataPage(
        title = stringResource(R.string.blood_donation_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "National Blood Centre, via data.gov.my. Covers the 22 main collection centres, about 80% of donations in Malaysia.",
        filters = { ChipSelector(BloodGroup.entries, group, { group = it }) { it.label } },
    ) { byGroup ->
        val latest = days.lastOrNull() ?: return@DataPage
        val end = latest.date
        val yearAgo = monthsBefore(end, 12)

        item(key = "hero") {
            val recent = days.between(daysBefore(end, 30), end).averageOrNull()
            val before = days.between(daysBefore(yearAgo, 30), yearAgo).averageOrNull()
            HeroStat(
                label = "Donations a day, average of the last 30 days",
                value = wholeNumber(recent),
                period = "To ${dayLabel(end)}",
                change = percentChange(before, recent),
                changeNote = "since a year earlier",
                rise = RiseIs.GOOD,
                history = days.takeLast(364).chunked(7).map { week -> week.map { it.value }.average().toFloat() },
            )
        }
        item(key = "tiles") {
            val year = days.between(yearAgo, end)
            val yearBefore = days.between(monthsBefore(end, 24), yearAgo).takeIf { it.size >= 360 }
            val busiest = year.maxBy { it.value }
            StatGrid(
                listOf(
                    Stat("Latest day", wholeNumber(latest.value), note = "${weekdayName(end)}, ${dayLabel(end)}"),
                    Stat("Last 7 days", wholeNumber(days.between(daysBefore(end, 7), end).averageOrNull()), note = "a day on average"),
                    Stat(
                        "Last 12 months", shortFigure(year.sumOf { it.value }), note = yearBefore?.let { "since the 12 months before" },
                        change = percentChange(yearBefore?.sumOf { it.value }, year.sumOf { it.value }), rise = RiseIs.GOOD,
                    ),
                    Stat("Busiest day in 12 months", wholeNumber(busiest.value), note = "${weekdayName(busiest.date)}, ${dayLabel(busiest.date)}"),
                ),
            )
        }
        if (group == BloodGroup.ALL) {
            item(key = "groups") {
                SectionCard(title = "Blood groups, last 12 months") {
                    DonutChart(
                        BloodGroup.entries.filter { it != BloodGroup.ALL }.map { each ->
                            val count = byGroup[each.code].orEmpty().between(yearAgo, end).sumOf { it.value }
                            ChartPoint("Group ${each.label}", count.toFloat())
                        },
                        centerLabel = "donations",
                    )
                }
            }
        }
        item(key = "days") {
            RangeChartCard(
                title = "Donations by day",
                series = listOf(RangeSeries(group.label, extendedColors.chart[0], days)),
                ranges = listOf(HistoryRange.ONE_MONTH, HistoryRange.THREE_MONTHS, HistoryRange.ONE_YEAR),
                initial = HistoryRange.THREE_MONTHS,
                dateLabel = ::dayLabel,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "months") {
            SectionCard(title = "Donations by month") {
                SimpleBarChart(
                    fullMonths(days).takeLast(12).map { ChartPoint(monthLabel(it.date), it.value.toFloat()) },
                    valueFormat = { wholeNumber(it) },
                )
            }
        }
        item(key = "table") {
            DataTable(
                title = "By day",
                columns = listOf("Day", "Donations"),
                rows = days.takeLast(365).asReversed().map { DataRow(dayLabel(it.date), listOf(wholeNumber(it.value)), note = weekdayName(it.date)) },
            )
        }
    }
}
