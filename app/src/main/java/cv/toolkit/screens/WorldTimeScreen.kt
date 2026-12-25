package cv.toolkit.screens

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.theme.NumberText
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

internal data class WorldCity(val zone: String, val city: String, val country: String)

private val mainCities = listOf(
    WorldCity("America/New_York", "New York", "USA"),
    WorldCity("America/Los_Angeles", "Los Angeles", "USA"),
    WorldCity("America/Chicago", "Chicago", "USA"),
    WorldCity("Europe/London", "London", "United Kingdom"),
    WorldCity("Europe/Paris", "Paris", "France"),
    WorldCity("Europe/Berlin", "Berlin", "Germany"),
    WorldCity("Asia/Tokyo", "Tokyo", "Japan"),
    WorldCity("Asia/Shanghai", "Shanghai", "China"),
    WorldCity("Asia/Hong_Kong", "Hong Kong", "China"),
    WorldCity("Asia/Singapore", "Singapore", "Singapore"),
    WorldCity("Asia/Kuala_Lumpur", "Kuala Lumpur", "Malaysia"),
    WorldCity("Asia/Seoul", "Seoul", "South Korea"),
    WorldCity("Asia/Dubai", "Dubai", "United Arab Emirates (UAE)"),
    WorldCity("Asia/Kolkata", "Mumbai", "India"),
    WorldCity("Asia/Jakarta", "Jakarta", "Indonesia"),
    WorldCity("Australia/Sydney", "Sydney", "Australia"),
    WorldCity("Pacific/Auckland", "Auckland", "New Zealand"),
    WorldCity("Europe/Moscow", "Moscow", "Russia"),
    WorldCity("America/Sao_Paulo", "São Paulo", "Brazil"),
    WorldCity("Africa/Johannesburg", "Johannesburg", "South Africa"),
)

private val zoneRegions = setOf("Africa", "America", "Antarctica", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")

private const val MINUTE = 60_000L

@Composable
fun WorldTimeScreen(navController: NavController) {
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("world_time", Context.MODE_PRIVATE) }
    var fullDay by remember { mutableStateOf(settings.getBoolean("24h", DateFormat.is24HourFormat(context))) }
    var query by rememberSaveable { mutableStateOf("") }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            // Waking right after each full second keeps the display from skipping one.
            delay(1000 - System.currentTimeMillis() % 1000)
            value = System.currentTimeMillis()
        }
    }
    val home = TimeZone.getDefault()
    val cities = remember(query) { findCities(query, TimeZone.getAvailableIDs().asList()) }
    val minute = now / MINUTE * MINUTE

    ListPage(
        stringResource(R.string.world_time_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(cities.isNotEmpty()) {
                val pattern = if (fullDay) "HH:mm, EEE d MMM" else "h:mm a, EEE d MMM"
                resultReport("World time", cities.map { it.city to clock(minute, TimeZone.getTimeZone(it.zone), pattern) }, minute)
            }
        },
    ) {
        section("local") {
            ResultFigure(
                "Your time",
                clock(now, home, if (fullDay) "HH:mm:ss" else "h:mm:ss a"),
                note = "${clock(now, home, "EEEE, d MMMM yyyy")}\n${home.id.replace('_', ' ')}, ${utcOffset(home.getOffset(now))}",
            ) {
                PillTabs(listOf(true, false), fullDay, {
                    fullDay = it
                    settings.edit { putBoolean("24h", it) }
                }) { if (it) "24-hour" else "12-hour" }
            }
        }
        section("search") {
            SearchField(query, { query = it }, "City, country or time zone", container = MaterialTheme.colorScheme.surface)
        }
        if (cities.isEmpty()) {
            section("empty") { EmptyState(Icons.Filled.Search, "No city found", message = "Try a larger city in the same time zone.") }
        } else {
            cardRows("city", cities, { it.zone }, header = {
                Text(if (query.isBlank()) "Cities" else countOf(cities.size, "place"), style = MaterialTheme.typography.titleMedium)
            }) { city ->
                if (city != cities.first()) RowDivider(Modifier.padding(horizontal = 16.dp))
                CityRow(city, minute, home, fullDay)
            }
        }
    }
}

@Composable
private fun CityRow(city: WorldCity, minute: Long, home: TimeZone, fullDay: Boolean) {
    val zone = remember(city.zone) { TimeZone.getTimeZone(city.zone) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    HostRow {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(city.city, style = MaterialTheme.typography.titleSmall)
            Text(city.country, style = MaterialTheme.typography.bodySmall, color = muted)
            Text(zoneDifference(zone.getOffset(minute) - home.getOffset(minute)), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(remember(minute, zone, fullDay) { clock(minute, zone, if (fullDay) "HH:mm" else "h:mm a") }, style = NumberText.Medium)
            Text(remember(minute, zone) { clock(minute, zone, "EEE, d MMM") }, style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

private fun clock(time: Long, zone: TimeZone, pattern: String): String =
    SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = zone }.format(Date(time))

/** The main cities, or with a [query] every zone Android knows that matches it. */
internal fun findCities(query: String, zoneIds: List<String>): List<WorldCity> {
    val words = query.trim()
    if (words.isEmpty()) return mainCities
    fun matches(vararg names: String) = names.any { it.contains(words, ignoreCase = true) }
    val main = mainCities.filter { matches(it.city, it.country, it.zone.replace('_', ' ')) }
    val known = mainCities.map { it.zone }.toSet()
    val others = zoneIds
        .filter { it.substringBefore('/') in zoneRegions && it !in known }
        .map { WorldCity(it, it.substringAfterLast('/').replace('_', ' '), it.substringBeforeLast('/').replace("/", ", ").replace('_', ' ')) }
        .filter { matches(it.city, it.country, it.zone.replace('_', ' ')) }
        .sortedBy { it.city }
    return main + others
}

/** Distance to the user's own time, from a difference in milliseconds. */
internal fun zoneDifference(millis: Int): String {
    val minutes = abs(millis) / 60_000
    if (minutes == 0) return "Same time as you"
    val hours = minutes / 60
    val length = listOfNotNull(
        if (hours > 0) "$hours h" else null,
        if (minutes % 60 > 0) "${minutes % 60} min" else null,
    ).joinToString(" ")
    return if (millis > 0) "$length ahead" else "$length behind"
}

internal fun utcOffset(millis: Int): String {
    val minutes = abs(millis) / 60_000
    if (minutes == 0) return "UTC"
    return "UTC" + (if (millis < 0) "−" else "+") + minutes / 60 + if (minutes % 60 > 0) String.format(Locale.US, ":%02d", minutes % 60) else ""
}
