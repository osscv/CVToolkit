package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import cv.toolkit.R
import cv.toolkit.data.CdnEdge
import cv.toolkit.data.CloudProvider
import cv.toolkit.data.CloudRegion
import cv.toolkit.data.EdgeNetwork
import cv.toolkit.data.cloudRegions
import cv.toolkit.data.connectMillis
import cv.toolkit.data.findEdge
import cv.toolkit.navigation.Screen
import cv.toolkit.network.PingStats
import cv.toolkit.network.formatCount
import cv.toolkit.network.formatLatency
import cv.toolkit.network.formatLoss
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.latencyColor
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.util.Locale

private enum class CloudTab(val label: String) { COMPARE("Compare"), MONITOR("Monitor") }

private enum class RegionSort(val label: String) { FASTEST("Fastest first"), NAME("Name"), PLACE("Place") }

private enum class MonitorInterval(val label: String, val millis: Long) { FAST("1 s", 1_000), NORMAL("2 s", 2_000), SLOW("5 s", 5_000) }

/** As many handshakes at once as a phone handles without slowing each other down. */
private const val PARALLEL = 10

// Places in the ranking after every real time.
private const val NO_ANSWER = 1e9
private const val NOT_TESTED = 1e10

private const val CHART_LINES = 6
private const val CHART_ROUNDS = 40

private val CloudRegion.where: String get() = listOf(place, country).distinct().joinToString(", ")

private fun CloudRegion.matches(query: String) = listOf(name, place, country, provider.label).any { it.contains(query, ignoreCase = true) }

/** Results by region, so switching the provider neither mixes them up nor loses them. */
@Stable
private class CloudTest {
    /** Null for a region that didn't answer; regions not tested yet aren't in here. */
    val times = mutableStateMapOf<CloudRegion, Double?>()
    var done by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)

    suspend fun measure(regions: List<CloudRegion>) {
        regions.forEach { times.remove(it) }
        done = 0
        total = regions.size
        val permits = Semaphore(PARALLEL)
        coroutineScope {
            for (region in regions) launch {
                permits.withPermit { times[region] = connectMillis(region.host, tries = 3) }
                done++
            }
        }
    }
}

@Stable
private class CloudMonitor {
    val chosen = mutableStateListOf<CloudRegion>()
    val stats = mutableStateMapOf<CloudRegion, PingStats>()
    val points = mutableStateMapOf<CloudRegion, List<ChartPoint>>()
    var interval by mutableStateOf(MonitorInterval.NORMAL)

    fun toggle(region: CloudRegion) {
        if (chosen.remove(region)) forget(region) else chosen += region
    }

    fun forget(region: CloudRegion) {
        stats -= region
        points -= region
    }

    fun clear() {
        stats.clear()
        points.clear()
    }

    suspend fun watch() {
        val start = System.nanoTime()
        while (true) {
            val round = System.nanoTime()
            val seconds = (round - start) / 1_000_000_000
            val label = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
            val permits = Semaphore(PARALLEL)
            coroutineScope {
                for (region in chosen.toList()) launch {
                    val time = permits.withPermit { connectMillis(region.host, tries = 1) }
                    // It may have been taken off the list in the meantime.
                    if (region !in chosen) return@launch
                    stats[region] = (stats[region] ?: PingStats()).record(time)
                    if (time != null) points[region] = (points[region].orEmpty() + ChartPoint(label, time.toFloat())).takeLast(CHART_ROUNDS)
                }
            }
            val used = (System.nanoTime() - round) / 1_000_000
            delay((interval.millis - used).coerceAtLeast(200))
        }
    }
}

@Composable
fun CdnLatencyTestScreen(navController: NavController) {
    val run = rememberToolRun()
    val monitorRun = rememberToolRun()
    val test = remember { CloudTest() }
    val monitor = remember { CloudMonitor() }
    var tab by rememberSaveable { mutableStateOf(CloudTab.COMPARE) }
    var provider by rememberSaveable { mutableStateOf<CloudProvider?>(CloudProvider.AZURE) }
    var sort by rememberSaveable { mutableStateOf(RegionSort.FASTEST) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by remember { mutableStateOf<CloudRegion?>(null) }
    val edges = remember { mutableStateMapOf<EdgeNetwork, CdnEdge?>() }

    LaunchedEffect(Unit) {
        for (network in EdgeNetwork.entries) launch {
            edges[network] = try {
                findEdge(network)
            } catch (_: IOException) {
                null
            }
        }
    }

    val regions = remember(provider) { provider?.regions ?: cloudRegions }
    val shown by remember(regions) {
        derivedStateOf {
            val found = regions.filter { it.matches(query.trim()) }
            when (sort) {
                RegionSort.FASTEST -> found.sortedBy { test.times[it] ?: if (it in test.times) NO_ANSWER else NOT_TESTED }
                RegionSort.NAME -> found.sortedBy { it.name }
                RegionSort.PLACE -> found.sortedBy { it.where }
            }
        }
    }

    ListPage(
        title = stringResource(R.string.cdn_latency_title),
        onBack = { navController.popBackStack() },
        actions = {
            val hasResult = if (tab == CloudTab.COMPARE) regions.any { it in test.times } else monitor.stats.isNotEmpty()
            ShareResultAction(hasResult) { if (tab == CloudTab.COMPARE) compareReport(provider, regions, test) else monitorReport(monitor) }
        },
    ) {
        section("tabs") { PillTabs(CloudTab.entries, tab, { tab = it }, Modifier.fillMaxWidth(), label = { it.label }) }
        section("input") {
            SectionCard {
                SelectField(
                    label = "Provider",
                    options = listOf<CloudProvider?>(null) + CloudProvider.entries,
                    selected = provider,
                    onSelect = {
                        if (it != provider) run.stop()
                        provider = it
                    },
                    placeholder = "All providers",
                    optionSupporting = { "${it?.regions?.size ?: cloudRegions.size} regions" },
                    optionLabel = { it?.label ?: "All providers" },
                )
                if (tab == CloudTab.COMPARE) {
                    RunButton("Test ${regions.size} regions", run.isRunning, { run.start { test.measure(regions) } }, run::stop, icon = Icons.Filled.PlayArrow)
                    if (run.isRunning) {
                        ProgressBar(test.done.toFloat() / test.total.coerceAtLeast(1))
                        HintText("${test.done} of ${test.total} regions tested")
                    }
                } else {
                    MonitorControls(monitor, monitorRun)
                }
            }
        }
        if (tab == CloudTab.COMPARE) {
            compareSections(regions, provider, test, run.isRunning, edges)
            regionList(regions, shown, sort, { sort = it }, query, { query = it }) { region -> TimedRegionRow(region, test, provider == null) { opened = region } }
        } else {
            monitorSections(monitor)
            regionList(
                regions, shown, sort, { sort = it }, query, { query = it },
                extra = {
                    ActionRow {
                        ActionButton("Choose none", { monitor.chosen.toList().forEach(monitor::toggle) }, Modifier.weight(1f), ActionTone.SECONDARY)
                        ActionButton("Choose all", { shown.filter { it !in monitor.chosen }.forEach(monitor::toggle) }, Modifier.weight(1f), ActionTone.SECONDARY)
                    }
                },
            ) { region -> ChoiceRow(region, region in monitor.chosen) { monitor.toggle(region) } }
        }
    }
    opened?.let { HostActionsSheet(it.host, { opened = null }, "${it.provider.label} ${it.name}", Screen.CdnLatencyTest) }
}

private fun LazyListScope.regionList(
    regions: List<CloudRegion>,
    shown: List<CloudRegion>,
    sort: RegionSort,
    onSort: (RegionSort) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    extra: @Composable () -> Unit = {},
    row: @Composable (CloudRegion) -> Unit,
) {
    cardRows(
        key = "regions",
        rows = shown,
        rowKey = { it.host },
        header = {
            Text(if (shown.size == regions.size) "${regions.size} regions" else "${shown.size} of ${regions.size} regions", style = MaterialTheme.typography.titleMedium)
            SearchField(query, onQuery, "Search by city or country")
            ChipSelector(RegionSort.entries, sort, onSort) { it.label }
            extra()
            if (shown.isEmpty()) HintText("No region matches “${query.trim()}”.")
        },
        row = row,
    )
}

// ─── Compare ────────────────────────────────────────────────────────────────

private fun speedWord(millis: Double) = when {
    millis < 50 -> "Very close"
    millis < 100 -> "Close"
    millis < 200 -> "Far away"
    else -> "Very far away"
}

private fun LazyListScope.compareSections(
    regions: List<CloudRegion>,
    provider: CloudProvider?,
    test: CloudTest,
    isRunning: Boolean,
    edges: Map<EdgeNetwork, CdnEdge?>,
) {
    val tested = regions.filter { it in test.times }
    val reached = tested.mapNotNull { region -> test.times[region]?.let { region to it } }.sortedBy { it.second }
    val best = reached.firstOrNull()
    if (best != null) {
        section("verdict") {
            val (region, time) = best
            VerdictCard(
                if (time < 100) CheckLevel.GOOD else if (time < 200) CheckLevel.WARNING else CheckLevel.BAD,
                region.name,
                "${speedWord(time)}: ${formatLatency(time)} to ${region.provider.label}${if (isRunning) " so far" else ""}.",
            )
        }
        section("figures") {
            StatGrid(
                listOf(
                    Stat("Fastest", formatLatency(best.second)),
                    Stat("Average", formatLatency(reached.map { it.second }.average())),
                    Stat("Slowest", formatLatency(reached.last().second)),
                    Stat("Answered", "${reached.size} of ${tested.size}"),
                ),
            )
        }
        if (provider == null) {
            section("providers") {
                SectionCard(title = "Nearest region of each provider") {
                    val nearest = reached.distinctBy { it.first.provider }
                    RankedBars(
                        nearest.map { (region, time) -> ChartPoint("${region.provider.label}, ${region.place}", time.toFloat()) },
                        valueFormat = { formatLatency(it) },
                    )
                }
            }
        }
    } else if (tested.isNotEmpty() && !isRunning) {
        section("verdict") { VerdictCard(CheckLevel.BAD, "No region answered", "Check your internet connection, or a firewall that blocks port 443.") }
    }
    section("edges") {
        SectionCard(title = "Your nearest CDN edges") {
            Column {
                EdgeNetwork.entries.forEachIndexed { index, network ->
                    if (index > 0) RowDivider()
                    val edge = edges[network]
                    InfoRow(
                        network.label,
                        when {
                            network !in edges -> "Looking…"
                            edge == null -> "No answer"
                            edge.place == null -> edge.code
                            else -> "${edge.place} (${edge.code})"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Flag(code: String) {
    AsyncImage(
        model = "https://cdn.statically.io/gh/hampusborgos/country-flags/main/svg/$code.svg",
        contentDescription = null,
        modifier = Modifier.size(width = 30.dp, height = 20.dp).clip(MaterialTheme.shapes.extraSmall),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun RegionName(region: CloudRegion, withProvider: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(region.name, style = MaterialTheme.typography.titleSmall)
        val details = listOfNotNull(
            region.provider.label.takeIf { withProvider },
            region.where.takeIf { it != region.name },
            "${region.zones} zones".takeIf { region.zones > 1 },
        )
        if (details.isNotEmpty()) HintText(details.joinToString(" · "))
    }
}

@Composable
private fun TimedRegionRow(region: CloudRegion, test: CloudTest, withProvider: Boolean, onClick: () -> Unit) {
    HostRow(onClick) {
        Flag(region.flag)
        Spacer(Modifier.width(14.dp))
        RegionName(region, withProvider, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        val time = test.times[region]
        when {
            region !in test.times -> HintText("Not tested")
            time == null -> HintText("No answer")
            else -> Text(formatLatency(time), style = NumberText.Small, color = latencyColor(time))
        }
    }
}

// ─── Monitor ────────────────────────────────────────────────────────────────

@Composable
private fun MonitorControls(monitor: CloudMonitor, run: ToolRun) {
    var error by remember { mutableStateOf(false) }
    Text("Time between checks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    PillTabs(MonitorInterval.entries, monitor.interval, { monitor.interval = it }, Modifier.fillMaxWidth(), label = { it.label })
    val count = monitor.chosen.size
    if (error && count == 0) {
        Text("Choose at least one region below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    } else {
        HintText(
            when (count) {
                0 -> "Choose the regions to watch below."
                1 -> "1 region chosen"
                else -> "$count regions chosen" + if (count > CHART_LINES) ", the graph shows the first $CHART_LINES" else ""
            },
        )
    }
    RunButton(
        text = "Start monitoring",
        running = run.isRunning,
        onRun = {
            error = count == 0
            if (count > 0) {
                monitor.clear()
                run.start { monitor.watch() }
            }
        },
        onStop = run::stop,
        icon = Icons.Filled.PlayArrow,
    )
}

private fun LazyListScope.monitorSections(monitor: CloudMonitor) {
    if (monitor.stats.isEmpty()) return
    section("chart") {
        SectionCard(title = "Connection time") {
            val colors = extendedColors.chart
            val lines = monitor.chosen.take(CHART_LINES).mapIndexedNotNull { index, region ->
                monitor.points[region]?.let { ChartLine("${region.provider.label} ${region.name}", it, colors[index % colors.size]) }
            }
            if (lines.any { it.points.size > 1 }) SimpleLineChart(lines, valueFormat = { formatLatency(it) }) else HintText("The graph starts after the second check.")
        }
    }
    val watched = monitor.chosen.filter { it in monitor.stats }.sortedBy { monitor.stats[it]?.averageMs ?: Double.MAX_VALUE }
    cardRows(
        key = "watched",
        rows = watched,
        rowKey = { it.host },
        header = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Since the start", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = monitor::clear) { Icon(Icons.Filled.DeleteSweep, "Clear figures", Modifier.size(20.dp)) }
            }
        },
    ) { region -> monitor.stats[region]?.let { WatchedRow(region, it) } }
}

@Composable
private fun WatchedRow(region: CloudRegion, stats: PingStats) {
    HostRow {
        Column(Modifier.weight(1f)) {
            Text("${region.provider.label} ${region.name}", style = MaterialTheme.typography.titleSmall)
            HintText(statsText(stats))
        }
        Spacer(Modifier.width(8.dp))
        if (stats.lastMs == null) {
            Text("Lost", style = MaterialTheme.typography.labelMedium, color = extendedColors.danger)
        } else {
            Text(formatLatency(stats.lastMs), style = NumberText.Small, color = latencyColor(stats.lastMs))
        }
    }
}

private fun statsText(stats: PingStats): String = listOf(
    "Average ${formatLatency(stats.averageMs)}",
    "min ${formatLatency(stats.minMs)}",
    "max ${formatLatency(stats.maxMs)}",
    "jitter ${formatLatency(stats.jitterMs)}",
    "${formatLoss(stats)} of ${formatCount(stats.sent)} lost",
).joinToString(", ")

@Composable
private fun ChoiceRow(region: CloudRegion, isChosen: Boolean, onToggle: () -> Unit) {
    HostRow(onToggle) {
        Flag(region.flag)
        Spacer(Modifier.width(14.dp))
        RegionName(region, withProvider = true, Modifier.weight(1f))
        Checkbox(isChosen, onCheckedChange = null)
    }
}

// ─── Sharing ────────────────────────────────────────────────────────────────

private fun compareReport(provider: CloudProvider?, regions: List<CloudRegion>, test: CloudTest): String = resultReport(
    "Connection time to ${provider?.label ?: "all providers"}",
    regions.filter { it in test.times }.sortedBy { test.times[it] ?: Double.MAX_VALUE }.map { region ->
        "${region.provider.label} ${region.name}" to (test.times[region]?.let(::formatLatency) ?: "No answer")
    },
)

private fun monitorReport(monitor: CloudMonitor): String = resultReport(
    "Connection time monitor",
    monitor.chosen.mapNotNull { region -> monitor.stats[region]?.let { "${region.provider.label} ${region.name}" to statsText(it) } },
)
