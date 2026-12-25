package cv.toolkit.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Earthquake
import cv.toolkit.data.ForecastDay
import cv.toolkit.data.MalaysiaSky
import cv.toolkit.data.OpenData
import cv.toolkit.data.WeatherWarning
import cv.toolkit.data.currentWarnings
import cv.toolkit.data.dateTimeLabel
import cv.toolkit.data.dayLabel
import cv.toolkit.data.distanceText
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.forecastFor
import cv.toolkit.data.forecastPlaces
import cv.toolkit.data.isAllClear
import cv.toolkit.data.malaysiaNow
import cv.toolkit.data.malaysiaSkyOf
import cv.toolkit.data.placeKind
import cv.toolkit.data.positionText
import cv.toolkit.data.sentenceCase
import cv.toolkit.data.warningParagraphs
import cv.toolkit.data.warningsNaming
import cv.toolkit.data.weatherText
import cv.toolkit.data.weatherWhen
import cv.toolkit.data.weekdayName
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.Loader
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors

private const val WEATHER_URL = "https://api.data.gov.my/weather"
private const val WEATHER_SOURCE = "MET Malaysia, via data.gov.my"
private const val KUALA_LUMPUR = "Ds058"

private enum class WeatherTab(val label: String) { FORECAST("Forecast"), WARNINGS("Warnings"), EARTHQUAKES("Quakes") }

@Composable
fun WeatherScreen(navController: NavController) {
    var tab by rememberSaveable { mutableStateOf(WeatherTab.FORECAST) }
    val forecast = rememberLoader { refresh ->
        OpenData.json<List<ForecastDay>>(
            "$WEATHER_URL/forecast/?limit=5000", object : TypeToken<List<ForecastDay>>() {}.type, refresh,
        ).ifEmpty { throw IllegalStateException("No forecast was published. Try again later.") }
    }
    val warnings = rememberLoader { refresh ->
        OpenData.json<List<WeatherWarning>>(
            "$WEATHER_URL/warning/?limit=100", object : TypeToken<List<WeatherWarning>>() {}.type, refresh,
        )
    }
    val onBack: () -> Unit = { navController.popBackStack() }
    val tabs: @Composable () -> Unit = {
        PillTabs(WeatherTab.entries, tab, { tab = it }, Modifier.fillMaxWidth()) { it.label }
    }
    when (tab) {
        WeatherTab.FORECAST -> ForecastPage(forecast, warnings, onBack, tabs) { tab = WeatherTab.WARNINGS }
        WeatherTab.WARNINGS -> WarningsPage(warnings, onBack, tabs)
        WeatherTab.EARTHQUAKES -> EarthquakesPage(onBack, tabs)
    }
}

// ─── Forecast ───────────────────────────────────────────────────────────────

@Composable
private fun ForecastPage(
    loader: Loader<List<ForecastDay>>,
    warnings: Loader<List<WeatherWarning>>,
    onBack: () -> Unit,
    tabs: @Composable () -> Unit,
    onWarnings: () -> Unit,
) {
    val prefs = LocalContext.current.let { context -> remember { context.getSharedPreferences("weather", Context.MODE_PRIVATE) } }
    var placeId by rememberSaveable { mutableStateOf(prefs.getString("place", null) ?: KUALA_LUMPUR) }
    var openDate by rememberSaveable { mutableStateOf<String?>(null) }
    val places = remember(loader.data) { forecastPlaces(loader.data.orEmpty()) }
    val place = places.find { it.id == placeId } ?: places.find { it.id == KUALA_LUMPUR } ?: places.firstOrNull()

    DataPage(
        title = stringResource(R.string.weather_title),
        onBack = onBack,
        loader = loader,
        source = WEATHER_SOURCE,
        filters = {
            tabs()
            SelectField(
                label = "Location",
                options = places,
                selected = place,
                onSelect = { chosen ->
                    placeId = chosen.id.orEmpty()
                    prefs.edit { putString("place", chosen.id) }
                },
                placeholder = if (loader.loading) "Loading places" else "No places loaded",
                optionSupporting = { placeKind(it.id) },
                optionLabel = { it.name.orEmpty() },
            )
        },
    ) { all ->
        val now = malaysiaNow()
        val days = forecastFor(all, place?.id.orEmpty(), now.take(10))
        val active = warnings.data?.let { currentWarnings(it, now) }.orEmpty()
        if (active.isNotEmpty()) {
            item(key = "warnings") { WarningBanner(active, place?.name.orEmpty(), onWarnings) }
        } else if (warnings.error != null && warnings.data == null) {
            item(key = "warnings") {
                NoticeCard("Weather warnings didn't load", "Open Warnings to try again.", danger = false, onWarnings)
            }
        }
        val first = days.firstOrNull()
        if (first == null) {
            item(key = "empty") {
                EmptyState(Icons.Filled.CloudOff, "No forecast for ${place?.name ?: "this place"}", message = "Choose a place nearby.")
            }
            return@DataPage
        }
        item(key = "today") { FirstDayCard(first, isToday = first.date == now.take(10)) }
        val coming = days.drop(1)
        if (coming.isNotEmpty()) {
            item(key = "coming") {
                SectionCard(title = "Coming days") {
                    Column {
                        coming.forEachIndexed { i, day ->
                            if (i > 0) RowDivider(Modifier.padding(start = 38.dp))
                            ComingDay(day, open = openDate == day.date) { openDate = day.date.takeIf { it != openDate } }
                        }
                    }
                }
            }
        }
    }
}

private fun skyIcon(sky: MalaysiaSky, night: Boolean = false): ImageVector = when (sky) {
    MalaysiaSky.CLEAR -> if (night) Icons.Filled.NightsStay else Icons.Filled.WbSunny
    MalaysiaSky.RAIN -> Icons.Filled.WaterDrop
    MalaysiaSky.STORM -> Icons.Filled.Thunderstorm
    MalaysiaSky.WIND -> Icons.Filled.Air
    MalaysiaSky.HAZE -> Icons.Filled.BlurOn
    MalaysiaSky.UNKNOWN -> Icons.Filled.Cloud
}

@Composable
private fun skyTint(sky: MalaysiaSky): Color = when (sky) {
    MalaysiaSky.CLEAR -> extendedColors.chart[1]
    MalaysiaSky.RAIN -> extendedColors.info
    MalaysiaSky.STORM -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun temperatures(day: ForecastDay): String = when {
    day.minTemp == null && day.maxTemp == null -> "–"
    day.minTemp == null || day.maxTemp == null || day.minTemp == day.maxTemp -> "${day.maxTemp ?: day.minTemp}"
    else -> "${day.minTemp}–${day.maxTemp}"
}

private fun partsOf(day: ForecastDay): List<Pair<String, String?>> =
    listOf("Morning" to day.morning, "Afternoon" to day.afternoon, "Night" to day.night)

@Composable
private fun FirstDayCard(day: ForecastDay, isToday: Boolean) {
    val date = dayLabel(day.date.orEmpty())
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isToday) "Today, $date" else "${weekdayName(day.date.orEmpty())}, $date",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    Text(temperatures(day), Modifier.alignByBaseline(), style = NumberText.Hero, maxLines = 1)
                    Text(
                        "°C",
                        Modifier.alignByBaseline().padding(start = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    listOfNotNull(weatherText(day.summary), weatherWhen(day.summaryWhen)?.lowercase()).joinToString(", "),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(skyIcon(malaysiaSkyOf(day.summary)), null, Modifier.size(56.dp), tint = skyTint(malaysiaSkyOf(day.summary)))
        }
        Column {
            partsOf(day).forEach { (part, forecast) ->
                RowDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val sky = malaysiaSkyOf(forecast)
                    Icon(skyIcon(sky, night = part == "Night"), null, Modifier.size(24.dp), tint = skyTint(sky))
                    Spacer(Modifier.width(14.dp))
                    Text(part, Modifier.weight(0.42f), style = MaterialTheme.typography.titleSmall)
                    Text(
                        weatherText(forecast),
                        Modifier.weight(0.58f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun ComingDay(day: ForecastDay, open: Boolean, onToggle: () -> Unit) {
    val sky = malaysiaSkyOf(day.summary)
    ExpandableRow(
        open = open,
        onToggle = onToggle,
        // The year is left out: these are the next few days.
        title = "${weekdayName(day.date.orEmpty())}, ${dayLabel(day.date.orEmpty()).substringBeforeLast(' ')}",
        lines = listOf(weatherText(day.summary)),
        leading = { Icon(skyIcon(sky), null, Modifier.size(24.dp), tint = skyTint(sky)) },
        value = "${temperatures(day)}°C",
    ) {
        partsOf(day).forEach { (part, forecast) -> InfoRow(part, weatherText(forecast)) }
    }
}

/** Row that opens to show more about itself. */
@Composable
private fun ExpandableRow(
    open: Boolean,
    onToggle: () -> Unit,
    title: String,
    lines: List<String>,
    leading: @Composable () -> Unit,
    value: String? = null,
    details: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (open) "Hide details" else "Show details", role = Role.Button, onClick = onToggle)
                .heightIn(min = 56.dp)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                lines.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (value != null) {
                Spacer(Modifier.width(8.dp))
                Text(value, style = NumberText.Small, maxLines = 1)
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                null,
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (open) Column(Modifier.padding(bottom = 10.dp), content = details)
    }
}

// ─── Warnings ───────────────────────────────────────────────────────────────

private fun titleOf(warning: WeatherWarning): String = sentenceCase(warning.issue?.title ?: warning.heading ?: "Weather warning")

@Composable
private fun WarningBanner(warnings: List<WeatherWarning>, place: String, onClick: () -> Unit) {
    val here = if (place.isEmpty()) emptyList() else warningsNaming(place, warnings)
    val title = when {
        here.isNotEmpty() -> "$place is named in a weather warning"
        warnings.size == 1 -> "1 weather warning in Malaysia"
        else -> "${warnings.size} weather warnings in Malaysia"
    }
    NoticeCard(title, here.ifEmpty { warnings }.map(::titleOf).distinct().joinToString(". "), danger = true, onClick)
}

@Composable
private fun NoticeCard(title: String, message: String, danger: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (danger) scheme.onErrorContainer else scheme.onSurface
    AppCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (danger) scheme.errorContainer else scheme.surface, contentColor = ink),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null, Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(message, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun WarningsPage(loader: Loader<List<WeatherWarning>>, onBack: () -> Unit, tabs: @Composable () -> Unit) {
    DataPage(title = stringResource(R.string.weather_title), onBack = onBack, loader = loader, source = WEATHER_SOURCE, filters = tabs) { rows ->
        val now = malaysiaNow()
        val active = currentWarnings(rows, now)
        if (active.isEmpty()) {
            item(key = "none") {
                EmptyState(Icons.Filled.CheckCircle, "No weather warnings", message = "Nothing is in force in Malaysia right now.")
            }
        }
        active.forEachIndexed { i, warning ->
            item(key = "warning-$i") { WarningCard(warning, now) }
        }
        val allClear = rows.firstOrNull { it.isAllClear() && !it.text.isNullOrBlank() }?.text
        if (allClear != null) {
            item(key = "cyclones") {
                SectionCard(title = "Tropical cyclones") {
                    Text(allClear, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WarningCard(warning: WeatherWarning, now: String) {
    val upcoming = warning.validFrom != null && warning.validFrom > now
    val paragraphs = remember(warning) { warningParagraphs(warning.text.orEmpty()) }
    val long = paragraphs.size > 1 || (paragraphs.firstOrNull()?.length ?: 0) > 280
    var open by rememberSaveable(warning.issue?.issued, warning.heading) { mutableStateOf(false) }
    SectionCard(
        title = titleOf(warning),
        trailing = {
            Spacer(Modifier.width(8.dp))
            if (upcoming) StatusBadge("Upcoming", extendedColors.warning) else StatusBadge("In force", extendedColors.danger)
        },
    ) {
        if (long && !open) {
            Text(paragraphs.joinToString(" "), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        } else {
            paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        if (!warning.instruction.isNullOrBlank()) Text(warning.instruction, style = MaterialTheme.typography.titleSmall)
        val times = listOf("From" to warning.validFrom, "Until" to warning.validTo, "Issued" to warning.issue?.issued)
            .mapNotNull { (label, time) -> time?.let { label to dateTimeLabel(it) } }
        Column {
            times.forEachIndexed { i, (label, time) ->
                if (i > 0) RowDivider()
                InfoRow(label, time)
            }
        }
        if (long) {
            ActionButton(
                if (open) "Show less" else "Read all",
                onClick = { open = !open },
                modifier = Modifier.fillMaxWidth(),
                tone = ActionTone.SECONDARY,
            )
        }
    }
}

// ─── Earthquakes ────────────────────────────────────────────────────────────

@Composable
private fun EarthquakesPage(onBack: () -> Unit, tabs: @Composable () -> Unit) {
    val loader = rememberLoader { refresh ->
        // Without the sort the service starts with its oldest records, from 2023.
        OpenData.json<List<Earthquake>>(
            "$WEATHER_URL/warning/earthquake/?sort=-localdatetime&limit=50", object : TypeToken<List<Earthquake>>() {}.type, refresh,
        ).filter { it.time != null && it.magnitude != null }.sortedByDescending { it.time }
    }
    var shown by rememberSaveable { mutableIntStateOf(10) }
    var openTime by rememberSaveable { mutableStateOf<String?>(null) }

    DataPage(title = stringResource(R.string.weather_title), onBack = onBack, loader = loader, source = WEATHER_SOURCE, filters = tabs) { quakes ->
        val latest = quakes.firstOrNull()
        if (latest == null) {
            item(key = "none") { EmptyState(Icons.Filled.Public, "No earthquakes on record") }
            return@DataPage
        }
        item(key = "latest") {
            HeroStat(
                label = "Latest: ${placeOf(latest)}",
                value = fixedNumber(latest.magnitude ?: 0.0, 1),
                unit = "magnitude",
                period = dayLabel(latest.time.orEmpty()),
                extra = { Column { QuakeDetails(latest, withDistance = true) } },
            )
        }
        val earlier = quakes.drop(1)
        if (earlier.isNotEmpty()) {
            item(key = "earlier") {
                SectionCard(title = "Earlier") {
                    Column {
                        earlier.take(shown).forEachIndexed { i, quake ->
                            if (i > 0) RowDivider(Modifier.padding(start = 56.dp))
                            val id = "${quake.time} ${quake.lat} ${quake.lon}"
                            ExpandableRow(
                                open = openTime == id,
                                onToggle = { openTime = id.takeIf { it != openTime } },
                                title = placeOf(quake),
                                lines = listOfNotNull(quake.distance?.let(::distanceText), dateTimeLabel(quake.time.orEmpty())),
                                leading = { MagnitudeTile(quake.magnitude ?: 0.0) },
                            ) { QuakeDetails(quake, withDistance = false) }
                        }
                    }
                    if (earlier.size > shown) {
                        ActionButton("Show more", { shown += 20 }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
                    }
                }
            }
        }
    }
}

private fun placeOf(quake: Earthquake): String = quake.place?.trim() ?: quake.placeMalay?.trim() ?: "Unknown place"

@Composable
private fun QuakeDetails(quake: Earthquake, withDistance: Boolean) {
    val rows = listOfNotNull(
        quake.distance?.takeIf { withDistance }?.let { "Distance" to distanceText(it) },
        ("Time" to dateTimeLabel(quake.time.orEmpty())).takeIf { withDistance },
        quake.depth?.let { "Depth" to "${formatNumber(it, 1)} km" },
        if (quake.lat == null || quake.lon == null) null else "Position" to positionText(quake.lat, quake.lon),
        quake.scale?.let { "Magnitude scale" to it },
    )
    rows.forEachIndexed { i, (label, value) ->
        if (i > 0) RowDivider()
        InfoRow(label, value)
    }
}

@Composable
private fun MagnitudeTile(magnitude: Double) {
    val tone = when {
        magnitude >= 7 -> extendedColors.danger
        magnitude >= 5 -> extendedColors.warning
        else -> extendedColors.info
    }
    Box(
        Modifier.size(42.dp).clip(MaterialTheme.shapes.small).background(tone.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(fixedNumber(magnitude, 1), style = NumberText.Small, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}
