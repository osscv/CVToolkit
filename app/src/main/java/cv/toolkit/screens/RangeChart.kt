package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cv.toolkit.data.Dated
import cv.toolkit.data.monthLabel
import cv.toolkit.data.monthsBefore
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.formatNumber

/** How far back a chart looks from its latest point. */
enum class HistoryRange(val label: String, val months: Int?) {
    ONE_MONTH("1M", 1),
    THREE_MONTHS("3M", 3),
    ONE_YEAR("1Y", 12),
    FIVE_YEARS("5Y", 60),
    TEN_YEARS("10Y", 120),
    THIRTY_YEARS("30Y", 360),
    ALL("All", null),
}

/** One line of a [RangeChartCard], oldest point first. */
data class RangeSeries(val label: String, val color: Color, val points: List<Dated>)

/** Those of [ranges] that would hide something: "10Y" is pointless when the data covers six years. */
internal fun usableRanges(ranges: List<HistoryRange>, series: List<RangeSeries>): List<HistoryRange> {
    val dates = series.flatMap { line -> line.points.map { it.date } }
    val first = dates.minOrNull() ?: return emptyList()
    val last = dates.max()
    return ranges.filter { it.months == null || monthsBefore(last, it.months) > first }
}

/**
 * The part of [series] inside [range]. The chart lines points up by the dates of the longest
 * series, so points on other dates are dropped rather than drawn in the wrong place.
 */
internal fun inRange(series: List<RangeSeries>, range: HistoryRange): List<RangeSeries> {
    val last = series.mapNotNull { line -> line.points.maxOfOrNull { it.date } }.maxOrNull() ?: return emptyList()
    val from = range.months?.let { monthsBefore(last, it) }.orEmpty()
    val cut = series.map { line -> line.copy(points = line.points.filter { it.date >= from }) }.filter { it.points.isNotEmpty() }
    val shared = cut.maxByOrNull { it.points.size }?.points?.mapTo(HashSet()) { it.date } ?: return emptyList()
    return cut.map { line -> line.copy(points = line.points.filter { it.date in shared }) }.filter { it.points.isNotEmpty() }
}

/** Trend card with a choice of how far back to look. All [series] share one [unit]. */
@Composable
fun RangeChartCard(
    title: String,
    series: List<RangeSeries>,
    ranges: List<HistoryRange>,
    modifier: Modifier = Modifier,
    unit: String? = null,
    initial: HistoryRange = HistoryRange.ONE_YEAR,
    dateLabel: (String) -> String = ::monthLabel,
    valueFormat: (Double) -> String = { formatNumber(it) },
) {
    val usable = remember(series, ranges) { usableRanges(ranges, series) }
    var chosen by rememberSaveable { mutableStateOf(initial) }
    val range = if (chosen in usable) chosen else usable.lastOrNull() ?: HistoryRange.ALL
    val lines = remember(series, range) {
        inRange(series, range).map { line ->
            ChartLine(line.label, line.points.map { ChartPoint(dateLabel(it.date), it.value.toFloat()) }, line.color)
        }
    }
    if (lines.isEmpty()) return
    SectionCard(modifier, title = title) {
        if (usable.size > 1) RangeTabs(usable, range, { chosen = it })
        SimpleLineChart(lines, yAxisLabel = unit, valueFormat = valueFormat)
    }
}

@Composable
fun RangeTabs(ranges: List<HistoryRange>, selected: HistoryRange, onSelect: (HistoryRange) -> Unit, modifier: Modifier = Modifier) {
    PillTabs(ranges, selected, onSelect, modifier.fillMaxWidth()) { it.label }
}

/** Two or three small figures in equal columns, to put a headline in context. */
@Composable
fun MetricRow(metrics: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f)) }
    }
}
