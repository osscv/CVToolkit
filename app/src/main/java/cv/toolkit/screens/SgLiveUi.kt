package cv.toolkit.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cv.toolkit.data.Band
import cv.toolkit.data.Concern
import cv.toolkit.data.OpenData
import cv.toolkit.data.SgRegion
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.Loader
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val LIVE_INTERVAL = 60_000L

/**
 * Loads now and then once a minute while the screen is visible, without a spinner each time. When
 * the user returns after a longer break it loads straight away.
 */
@Composable
internal fun <T : Any> rememberLiveLoader(load: suspend (refresh: Boolean) -> T): Loader<T> {
    val loader = rememberLoader(load = load)
    val current by rememberUpdatedState(load)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(loader, owner) {
        var last = SystemClock.elapsedRealtime()
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay((last + LIVE_INTERVAL - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                last = SystemClock.elapsedRealtime()
                if (loader.loading) continue
                try {
                    loader.data = current(true)
                    loader.error = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    loader.error = OpenData.describe(e)
                }
            }
        }
    }
    return loader
}

internal val Concern.tone: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        Concern.NONE -> extendedColors.success
        Concern.SOME -> extendedColors.info
        Concern.HIGH -> extendedColors.warning
        Concern.SEVERE -> extendedColors.danger
    }

/** The page's one figure, its band in words and what that means for the day. */
@Composable
internal fun BandHero(label: String, value: String, band: Band, unit: String? = null, time: String? = null, advice: String = band.advice) {
    HeroStat(label, value, unit = unit, period = time) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusBadge(band.name, band.concern.tone)
            Text(advice, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** One tile per region with its band. Regions without a reading show a dash. */
@Composable
internal fun RegionTiles(values: Map<SgRegion, Double>, band: (Double) -> Band, format: (Double) -> String) {
    val stats = SgRegion.entries.map { region ->
        val value = values[region]
        val level = value?.let(band)
        Stat(region.label, value?.let(format) ?: "–", note = level?.name ?: "No reading", color = level?.concern?.tone)
    }
    StatGrid(stats, columns = 3)
}

private const val FIRST_ROWS = 10
private const val MORE_ROWS = 40

/**
 * A titled card of rows: a few at first, the rest on request, with a search once the list is long.
 * [matches] gets what the user typed, trimmed. [controls], such as a sort order, stand right above the rows.
 */
@Composable
internal fun <T> LongList(
    title: String,
    items: List<T>,
    hint: String,
    matches: (T, String) -> Boolean,
    modifier: Modifier = Modifier,
    controls: @Composable () -> Unit = {},
    row: @Composable (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableIntStateOf(FIRST_ROWS) }
    val words = query.trim()
    val found = remember(items, words) { if (words.isEmpty()) items else items.filter { matches(it, words) } }
    val shown = found.take(limit)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title)
        if (items.size > 15) SearchField(query, { query = it }, hint, container = MaterialTheme.colorScheme.surface)
        controls()
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                shown.forEachIndexed { i, item ->
                    if (i > 0) RowDivider()
                    row(item)
                }
                if (shown.isEmpty()) {
                    Text(
                        if (words.isEmpty()) "Nothing has been reported." else "Nothing matches “$words”.",
                        Modifier.padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (shown.size < found.size) {
            ActionButton("Show more (${found.size - shown.size})", { limit += MORE_ROWS }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
    }
}

internal class StationRow(val name: String, val value: String, val detail: String? = null, val band: Band? = null)

/** Readings by weather station. */
@Composable
internal fun StationList(title: String, stations: List<StationRow>) {
    LongList(
        title,
        stations,
        hint = "Search stations",
        matches = { station, words -> station.name.contains(words, ignoreCase = true) || station.detail?.contains(words, ignoreCase = true) == true },
    ) { StationLine(it) }
}

@Composable
private fun StationLine(station: StationRow) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(station.name, style = MaterialTheme.typography.titleSmall)
            if (station.detail != null) {
                Text(station.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (station.band != null) {
            Spacer(Modifier.width(8.dp))
            StatusBadge(station.band.name, station.band.concern.tone)
        }
        Spacer(Modifier.width(12.dp))
        Text(station.value, style = NumberText.Small, maxLines = 1)
    }
}

/** Shares the page as plain text: heading, time of the reading, then a line per figure. */
@Composable
internal fun ShareReport(heading: String, time: String?, lines: () -> List<String>) {
    val context = LocalContext.current
    IconButton(onClick = { context.shareText((listOfNotNull(heading, time, "") + lines()).joinToString("\n")) }) {
        Icon(Icons.Filled.Share, "Share")
    }
}

/** A sentence or two that explains the figures above it. */
@Composable
internal fun InfoNote(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
