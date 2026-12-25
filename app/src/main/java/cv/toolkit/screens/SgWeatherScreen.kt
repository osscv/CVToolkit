package cv.toolkit.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.AreaForecasts
import cv.toolkit.data.DayForecast
import cv.toolkit.data.OutlookDay
import cv.toolkit.data.PeriodForecast
import cv.toolkit.data.SgRegion
import cv.toolkit.data.Sky
import cv.toolkit.data.ValueRange
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.dayLabel
import cv.toolkit.data.loadParts
import cv.toolkit.data.readAreas
import cv.toolkit.data.readDayForecast
import cv.toolkit.data.readOutlook
import cv.toolkit.data.readPeriods
import cv.toolkit.data.sentenceCase
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.skyOf
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

private class SgWeather(val day: DayForecast?, val periods: List<PeriodForecast>, val outlook: List<OutlookDay>, val areas: AreaForecasts?)

private fun rangeText(range: ValueRange?): String {
    if (range == null) return "–"
    val low = formatNumber(range.low, 0)
    val high = formatNumber(range.high, 0)
    return if (low == high) low else "$low–$high"
}

private fun windText(range: ValueRange?, direction: String?): String? =
    range?.let { listOfNotNull("${rangeText(it)} km/h", direction).joinToString(" ") }

@Composable
fun SgWeatherScreen(navController: NavController) {
    val title = stringResource(R.string.sg_weather_title)
    val loader = rememberLoader { refresh ->
        val (day, outlook, areas) = loadParts(
            { singaporeLive("twenty-four-hr-forecast", API_KEY, refresh) },
            { singaporeLive("four-day-outlook", API_KEY, refresh) },
            { singaporeLive("two-hr-forecast", API_KEY, refresh) },
        )
        SgWeather(day?.let(::readDayForecast), day?.let(::readPeriods).orEmpty(), outlook?.let(::readOutlook).orEmpty(), areas?.let(::readAreas))
    }
    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Meteorological Service Singapore, via data.gov.sg",
        actions = { loader.data?.let { weather -> ShareReport(title, dateAndTime(weather.day?.time)) { weather.report() } } },
    ) { weather ->
        val areas = weather.areas?.takeIf { it.areas.isNotEmpty() }
        if (weather.day == null && weather.outlook.isEmpty() && areas == null) {
            item(key = "empty") { EmptyState(Icons.Filled.CloudOff, "No forecast right now", message = "Try again in a few minutes.") }
            return@DataPage
        }
        weather.day?.let { day ->
            item(key = "day") { DayCard(day) }
            item(key = "figures") {
                StatGrid(
                    listOf(
                        Stat("Humidity", if (day.humidity == null) "–" else "${rangeText(day.humidity)}%"),
                        Stat("Wind", day.wind?.let { "${rangeText(it)} km/h" } ?: "–", note = day.windDirection?.let { "From $it" }),
                    ),
                )
            }
        }
        if (areas != null) item(key = "area") { MyArea(areas) }
        if (weather.periods.isNotEmpty()) item(key = "periods") { PeriodCard(weather.periods) }
        if (weather.outlook.isNotEmpty()) item(key = "outlook") { OutlookCard(weather.outlook) }
        if (areas != null) {
            item(key = "areas") {
                LongList(
                    title = listOfNotNull("All towns", areas.period).joinToString(", "),
                    items = areas.areas,
                    hint = "Search towns",
                    matches = { (area, forecast), words -> area.contains(words, ignoreCase = true) || forecast.contains(words, ignoreCase = true) },
                ) { (area, forecast) -> InfoRow(area, sentenceCase(forecast), Modifier.padding(vertical = 6.dp)) }
            }
        }
    }
}

private fun SgWeather.report(): List<String> = buildList {
    day?.let { add("Next 24 hours: ${sentenceCase(it.summary)}, ${rangeText(it.temperature)} °C") }
    outlook.forEach { add("${it.day}: ${it.summary}, ${rangeText(it.temperature)} °C") }
}

private val Sky.icon: ImageVector
    get() = when (this) {
        Sky.THUNDER -> Icons.Filled.Thunderstorm
        Sky.RAIN -> Icons.Filled.WaterDrop
        Sky.CLOUD -> Icons.Filled.Cloud
        Sky.HAZE -> Icons.Filled.BlurOn
        Sky.WIND -> Icons.Filled.Air
        Sky.SUN -> Icons.Filled.WbSunny
        Sky.NIGHT -> Icons.Filled.NightsStay
    }

@Composable
private fun SkyIcon(forecast: String, size: Dp) {
    val sky = skyOf(forecast)
    val tint = when (sky) {
        Sky.SUN -> extendedColors.chart[1]
        Sky.RAIN -> extendedColors.info
        Sky.THUNDER -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(sky.icon, null, Modifier.size(size), tint = tint)
}

@Composable
private fun DayCard(day: DayForecast) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Next 24 hours", style = MaterialTheme.typography.titleSmall, color = muted)
                Row {
                    Text(rangeText(day.temperature), Modifier.alignByBaseline(), style = NumberText.Hero, maxLines = 1)
                    Text("°C", Modifier.alignByBaseline().padding(start = 4.dp), style = MaterialTheme.typography.titleSmall, color = muted)
                }
                Text(sentenceCase(day.summary), style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.width(12.dp))
            SkyIcon(day.summary, 56.dp)
        }
    }
}

/** The next two hours in the town the user cares about, remembered for next time. */
@Composable
private fun MyArea(areas: AreaForecasts) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sg_weather", Context.MODE_PRIVATE) }
    var chosen by rememberSaveable { mutableStateOf(prefs.getString("area", null)) }
    val area = areas.areas.find { it.first == chosen } ?: areas.areas.first()
    SectionCard(title = "Next 2 hours") {
        SelectField(
            label = "Town",
            options = areas.areas,
            selected = area,
            onSelect = {
                chosen = it.first
                prefs.edit { putString("area", it.first) }
            },
            optionLabel = { it.first },
        )
        ForecastRow(sentenceCase(area.second), areas.period, area.second)
    }
}

@Composable
private fun ForecastRow(title: String, detail: String?, forecast: String, value: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SkyIcon(forecast, 24.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(value, style = NumberText.Small, maxLines = 1)
        }
    }
}

/** "Cloudy" when it is the same everywhere, otherwise each kind of weather with its regions. */
private fun byWeather(regions: Map<SgRegion, String>): List<Pair<String, List<SgRegion>>> =
    regions.entries.groupBy({ it.value }, { it.key }).toList().sortedByDescending { it.second.size }

@Composable
private fun PeriodCard(periods: List<PeriodForecast>) {
    SectionCard(title = "By part of the day") {
        Column {
            periods.forEachIndexed { i, period ->
                if (i > 0) RowDivider(Modifier.padding(start = 38.dp))
                val kinds = byWeather(period.regions)
                val text = kinds.joinToString("\n") { (forecast, regions) ->
                    if (kinds.size == 1) sentenceCase(forecast) else "${sentenceCase(forecast)}: ${regions.joinToString { it.label.lowercase() }}"
                }
                ForecastRow(period.period, text, kinds.first().first)
            }
        }
    }
}

@Composable
private fun OutlookCard(days: List<OutlookDay>) {
    SectionCard(title = "Coming days") {
        Column {
            days.forEachIndexed { i, day ->
                if (i > 0) RowDivider(Modifier.padding(start = 38.dp))
                ForecastRow(
                    // The year is left out: these are the next few days.
                    title = listOfNotNull(day.day, day.date?.let { dayLabel(it).substringBeforeLast(' ') }).joinToString(", "),
                    detail = listOfNotNull(day.summary, windText(day.wind, day.windDirection)?.let { "Wind $it" }).joinToString("\n"),
                    forecast = day.summary,
                    value = "${rangeText(day.temperature)} °C",
                )
            }
        }
    }
}
