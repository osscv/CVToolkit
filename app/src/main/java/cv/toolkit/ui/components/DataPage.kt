package cv.toolkit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cv.toolkit.data.OpenData
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.CancellationException

// ─── Loading ────────────────────────────────────────────────────────────────

/** Result of a load plus a way to run it again. Old data stays on screen while refreshing. */
@Stable
class Loader<T> internal constructor() {
    var data by mutableStateOf<T?>(null)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    var loading by mutableStateOf(true)
        internal set
    internal var attempt by mutableIntStateOf(0)

    /** Runs the load again, asking it to skip caches. */
    fun reload() { attempt++ }
}

/**
 * Loads something when the screen opens and again whenever [keys] change or [Loader.reload] is
 * called. A change of key drops the old data and cancels the load in progress, so a slow answer
 * for a previous choice can never replace the current one.
 */
@Composable
fun <T : Any> rememberLoader(vararg keys: Any?, load: suspend (refresh: Boolean) -> T): Loader<T> {
    val loader = remember(*keys) { Loader<T>() }
    LaunchedEffect(loader, loader.attempt) {
        loader.loading = true
        loader.error = null
        try {
            loader.data = load(loader.attempt > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loader.error = OpenData.describe(e)
        } finally {
            loader.loading = false
        }
    }
    return loader
}

// ─── Page ───────────────────────────────────────────────────────────────────

/**
 * Standard open-data page: title, refresh, then loading / error / content. [filters] stay above
 * the content while it loads, so the choice that triggered the load remains in view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Any> DataPage(
    title: String,
    onBack: () -> Unit,
    loader: Loader<T>,
    source: String? = null,
    actions: @Composable () -> Unit = {},
    filters: (@Composable () -> Unit)? = null,
    content: LazyListScope.(T) -> Unit,
) {
    ToolScaffold(
        title = title,
        onBack = onBack,
        actions = {
            actions()
            IconButton(onClick = loader::reload, enabled = !loader.loading) { Icon(Icons.Filled.Refresh, "Refresh") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (filters != null) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { filters() }
            }
            val data = loader.data
            val error = loader.error
            when {
                data != null -> PullToRefreshBox(loader.loading, loader::reload, Modifier.weight(1f)) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (error != null) item(key = "refresh-error") { ErrorCard(error) }
                        content(data)
                        if (source != null) item(key = "source") { SourceNote(source) }
                    }
                }
                error != null -> ErrorState(error, loader::reload)
                else -> LoadingState()
            }
        }
    }
}

@Composable
fun SourceNote(source: String, modifier: Modifier = Modifier) {
    Text(
        "Source: $source",
        modifier.padding(horizontal = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ─── Figures ────────────────────────────────────────────────────────────────

/** Whether a rise is good news. Decides the colour of a [TrendPill]; Neutral when it is neither. */
enum class RiseIs { GOOD, BAD, NEUTRAL }

/** Change against a named earlier point, e.g. "+2.4%". The arrow repeats what the colour says. */
@Composable
fun TrendPill(change: Double, text: String, modifier: Modifier = Modifier, rise: RiseIs = RiseIs.NEUTRAL) {
    val colors = extendedColors
    val tone = when {
        change == 0.0 || rise == RiseIs.NEUTRAL -> MaterialTheme.colorScheme.primary
        (change > 0) == (rise == RiseIs.GOOD) -> colors.success
        else -> colors.danger
    }
    val icon = when {
        change > 0 -> Icons.AutoMirrored.Filled.TrendingUp
        change < 0 -> Icons.AutoMirrored.Filled.TrendingDown
        else -> Icons.AutoMirrored.Filled.TrendingFlat
    }
    Row(
        modifier.clip(CircleShape).background(tone.copy(alpha = 0.13f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = tone)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tone, maxLines = 1)
    }
}

/** Signed percentage change from [from] to [to], or null when there is no base to compare with. */
fun percentChange(from: Double?, to: Double?): Double? =
    if (from == null || to == null || from == 0.0) null else (to - from) / kotlin.math.abs(from) * 100

fun signedPercent(value: Double): String = (if (value > 0) "+" else "") + formatNumber(value, 1) + "%"

/**
 * The one figure a data page is about: label, large value, how it moved and its recent history.
 * Use once at the top of a page and put everything else in a [StatGrid].
 */
@Composable
fun HeroStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    period: String? = null,
    change: Double? = null,
    changeText: String? = change?.let(::signedPercent),
    changeNote: String? = null,
    rise: RiseIs = RiseIs.NEUTRAL,
    history: List<Float> = emptyList(),
    extra: (@Composable () -> Unit)? = null,
) {
    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (period != null) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            period,
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    style = if (value.length <= 9) NumberText.Hero else MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                if (unit != null) {
                    Text(
                        unit,
                        Modifier.padding(start = 6.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (change != null && changeText != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrendPill(change, changeText, rise = rise)
                    if (changeNote != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(changeNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (history.size > 2) {
                Spacer(Modifier.height(10.dp))
                Sparkline(history)
            }
            if (extra != null) {
                Spacer(Modifier.height(14.dp))
                extra()
            }
        }
    }
}

/** One tile of a [StatGrid]. [color] marks the series it belongs to in the chart below. */
data class Stat(
    val label: String,
    val value: String,
    val note: String? = null,
    val icon: ImageVector? = null,
    val color: Color? = null,
    val change: Double? = null,
    val changeText: String? = change?.let(::signedPercent),
    val rise: RiseIs = RiseIs.NEUTRAL,
)

/** Supporting figures as equal white tiles, two to a row by default. */
@Composable
fun StatGrid(stats: List<Stat>, modifier: Modifier = Modifier, columns: Int = 2) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { StatTile(it, Modifier.weight(1f).fillMaxHeight()) }
                // Keeps the last tile the same width as the others when the row is not full.
                if (stats.size > columns) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun StatTile(stat: Stat, modifier: Modifier = Modifier) {
    AppCard(modifier, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (stat.color != null) {
                    Box(Modifier.size(width = 4.dp, height = 14.dp).clip(CircleShape).background(stat.color))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    stat.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (stat.icon != null) {
                    Icon(stat.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(6.dp))
            val size = if (stat.value.length <= 10) MaterialTheme.typography.headlineMedium.fontSize else NumberText.Medium.fontSize
            Text(
                stat.value,
                style = NumberText.Large.copy(fontSize = size, lineHeight = MaterialTheme.typography.headlineMedium.lineHeight),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                // A long value gets smaller instead of losing its last digits.
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = size, stepSize = 0.5.sp),
            )
            if (stat.change != null && stat.changeText != null) {
                Spacer(Modifier.height(6.dp))
                TrendPill(stat.change, stat.changeText, rise = stat.rise)
            }
            if (stat.note != null) {
                Spacer(Modifier.height(4.dp))
                Text(stat.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ─── Tables ─────────────────────────────────────────────────────────────────

/** One row of a [DataTable]: a name or date, then its figures in column order. */
data class DataRow(val name: String, val cells: List<String>, val note: String? = null)

/**
 * Exact figures behind a chart: one card, a header, right-aligned digits. Shows [initialRows]
 * and offers the rest, so a long history does not bury what comes after it.
 */
@Composable
fun DataTable(
    title: String,
    columns: List<String>,
    rows: List<DataRow>,
    modifier: Modifier = Modifier,
    initialRows: Int = 8,
) {
    if (rows.isEmpty()) return
    var shown by remember(rows) { mutableIntStateOf(initialRows) }
    SectionCard(modifier, title = title) {
        Column {
            TableRow(columns.first(), null, columns.drop(1), header = true)
            rows.take(shown).forEach { row ->
                RowDivider()
                TableRow(row.name, row.note, row.cells, header = false)
            }
        }
        if (rows.size > shown) {
            AppSecondaryButton(onClick = { shown += 24 }, modifier = Modifier.fillMaxWidth()) {
                Text("Show more (${rows.size - shown})")
            }
        }
    }
}

@Composable
private fun TableRow(name: String, note: String?, cells: List<String>, header: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.3f)) {
            Text(
                name,
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                color = if (header) muted else MaterialTheme.colorScheme.onSurface,
            )
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        cells.forEach { cell ->
            Text(
                cell,
                Modifier.weight(1f).padding(start = 8.dp),
                style = if (header) MaterialTheme.typography.labelMedium else NumberText.Small,
                color = if (header) muted else MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
}
