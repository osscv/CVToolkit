package cv.toolkit.screens

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.LocalNetworkAccess
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.PingStats
import cv.toolkit.network.PingVerdict
import cv.toolkit.network.Quality
import cv.toolkit.network.formatCount
import cv.toolkit.network.formatLatency
import cv.toolkit.network.formatLoss
import cv.toolkit.network.hostOf
import cv.toolkit.network.latencyFigure
import cv.toolkit.network.ping
import cv.toolkit.network.pingVerdict
import cv.toolkit.network.replyMs
import cv.toolkit.network.resolveHost
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChartLegend
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.theme.extendedColors
import cv.toolkit.ui.theme.findActivity
import java.net.InetAddress
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private const val MAX_HOSTS = 8

/** Pings kept for the graph, which shows one minute at the normal interval. */
private const val WINDOW = 60

private val quickTargets = listOf("google.com", "cloudflare.com", "amazon.com", "microsoft.com", "1.1.1.1", "8.8.8.8")
private val knownNames = mapOf("1.1.1.1" to "Cloudflare DNS", "8.8.8.8" to "Google DNS")

private enum class PingInterval(val label: String, val ms: Long) {
    FAST("0.5 s", 500),
    NORMAL("1 s", 1000),
    SLOW("2 s", 2000),
    SLOWEST("5 s", 5000),
}

/** [slot] picks the colour and stays with the host when others are removed. */
@Stable
private class PingedHost(val id: Int, val host: String, val slot: Int) {
    var stats by mutableStateOf(PingStats())
    var samples by mutableStateOf<List<PingSample>>(emptyList())
    var notFound by mutableStateOf(false)
    private var address: InetAddress? = null

    val name: String get() = knownNames[host] ?: host

    suspend fun keepPinging(monitor: PingMonitor) {
        while (true) {
            val start = SystemClock.elapsedRealtime()
            val target = address ?: resolveHost(host)?.also { address = it }
            notFound = target == null
            val latency = target?.let { ping(it, timeoutSeconds = 2) }?.replyMs
            stats = stats.record(latency)
            samples = (samples + PingSample(monitor.elapsedMs() / 1000f, latency)).takeLast(WINDOW * 4)
            delay((monitor.interval.ms - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
        }
    }

    fun clear() {
        stats = PingStats()
        samples = emptyList()
    }
}

@Stable
private class PingMonitor(hosts: List<String> = emptyList(), interval: PingInterval = PingInterval.NORMAL) {
    val hosts = mutableStateListOf<PingedHost>()
    var interval by mutableStateOf(interval)
    var running by mutableStateOf(false)
        private set
    private var nextId = 0
    private var earlierMs = 0L
    private var startedAt = 0L

    init {
        hosts.forEach(::add)
    }

    /** Time spent pinging. It stands still between stopping and going on. */
    fun elapsedMs(): Long = earlierMs + if (running) SystemClock.elapsedRealtime() - startedAt else 0

    fun add(host: String) {
        if (hosts.size >= MAX_HOSTS || hosts.any { it.host.equals(host, ignoreCase = true) }) return
        val slot = (0 until MAX_HOSTS).first { free -> hosts.none { it.slot == free } }
        hosts += PingedHost(nextId++, host, slot)
    }

    fun start() {
        startedAt = SystemClock.elapsedRealtime()
        running = true
    }

    fun stop() {
        earlierMs = elapsedMs()
        running = false
    }

    fun clear() {
        hosts.forEach { it.clear() }
        earlierMs = 0
    }

    companion object {
        val Saver = listSaver<PingMonitor, String>(
            save = { monitor -> listOf(monitor.interval.name) + monitor.hosts.map { it.host } },
            restore = { saved -> PingMonitor(saved.drop(1), PingInterval.valueOf(saved.first())) },
        )
    }
}

@Composable
fun ContinuousPingScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gate = rememberLocalNetworkGate()
    val listState = rememberLazyListState()
    val monitor = rememberSaveable(saver = PingMonitor.Saver) { PingMonitor() }
    val input = rememberHostInput()

    var editing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sheetHost by remember { mutableStateOf<PingedHost?>(null) }

    /** Moves the typed host to the list. False when there is something wrong with it. */
    fun addTyped(): Boolean {
        val host = hostOf(input.text)
        error = when {
            host.isEmpty() -> "Enter a host or IP address"
            monitor.hosts.size >= MAX_HOSTS -> "$MAX_HOSTS hosts is the most. Remove one first."
            monitor.hosts.any { it.host.equals(host, ignoreCase = true) } -> "$host is already in the list"
            else -> null
        }
        if (error != null) return false
        monitor.add(host)
        HostHistory.get(context).add(host)
        input.text = ""
        return true
    }

    fun begin(allowed: Boolean) {
        problem = if (allowed) null else LOCAL_NETWORK_DENIED
        if (!allowed) return
        editing = false
        monitor.start()
    }

    fun start() {
        // A host left in the field is meant to be pinged too.
        if ((input.text.isNotEmpty() || monitor.hosts.isEmpty()) && !addTyped()) return
        focus.clearFocus()
        val local = monitor.hosts.firstOrNull { LocalNetworkAccess.isLocalTarget(it.host) }
        if (local == null) begin(true) else gate(local.host, ::begin)
    }

    LaunchedEffect(Unit) { if (input.startNow) start() }
    LaunchedEffect(monitor.running) {
        if (!monitor.running) return@LaunchedEffect
        listState.scrollToItem(0)
        try {
            awaitCancellation()
        } finally {
            context.findActivity()?.let { AdMobManager.trackPingUsage(it) }
        }
    }
    if (monitor.running) {
        monitor.hosts.forEach { host -> key(host.id) { LaunchedEffect(Unit) { host.keepPinging(monitor) } } }
    }

    val hosts = monitor.hosts.toList()
    val measured = hosts.filter { it.stats.sent > 0 }
    ListPage(
        title = stringResource(R.string.continuous_ping_title),
        onBack = { navController.popBackStack() },
        state = listState,
        actions = {
            if (measured.isNotEmpty() && !monitor.running) {
                IconButton(onClick = monitor::clear) { Icon(Icons.Filled.ClearAll, "Clear results") }
            }
            ShareResultAction(enabled = measured.isNotEmpty()) { report(measured, monitor.elapsedMs()) }
        },
    ) {
        section("input") {
            SectionCard(Modifier.animateContentSize()) {
                if (editing || hosts.isEmpty()) {
                    HostField(
                        value = input.text,
                        onValueChange = {
                            input.text = it
                            error = null
                        },
                        onGo = { addTyped() },
                        suggestions = quickTargets,
                        enabled = hosts.size < MAX_HOSTS,
                        error = error,
                    )
                    if (hosts.isNotEmpty()) HostList(hosts) { monitor.hosts.remove(it) }
                } else {
                    RunSummary(
                        title = hosts.singleOrNull()?.name ?: countOf(hosts.size, "host"),
                        detail = if (monitor.running) "Every ${monitor.interval.label}, until you stop it"
                        else "Pinged for ${clockText(monitor.elapsedMs() / 1000)}",
                        onEdit = if (monitor.running) null else ({ editing = true }),
                    )
                }
                if (!monitor.running) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ping every", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PillTabs(PingInterval.entries, monitor.interval, { monitor.interval = it }, Modifier.fillMaxWidth()) { it.label }
                    }
                }
                val startText = if (measured.isEmpty()) "Start" else "Continue"
                when {
                    monitor.running ->
                        ActionButton("Stop", monitor::stop, Modifier.fillMaxWidth(), ActionTone.DANGER, Icons.Filled.Stop)
                    editing && hosts.size < MAX_HOSTS -> ActionRow {
                        ActionButton("Add host", { addTyped() }, Modifier.weight(1f), ActionTone.SECONDARY)
                        ActionButton(startText, ::start, Modifier.weight(1f), icon = Icons.Filled.PlayArrow)
                    }
                    else -> ActionButton(startText, ::start, Modifier.fillMaxWidth(), icon = Icons.Filled.PlayArrow)
                }
            }
        }
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        if (hosts.size == 1 && measured.isNotEmpty()) {
            section("figures") {
                val host = hosts.first()
                SectionCard(title = "Whole run", trailing = { VerdictBadge(statusOf(host, monitor.running)) }) {
                    PingFigures(host.stats)
                    RowDivider()
                    AddressRow("Host", host.host, { sheetHost = host })
                }
            }
        } else if (measured.isNotEmpty()) {
            cardRows(
                key = "hosts",
                rows = hosts,
                rowKey = { it.id },
                header = { Text("Whole run", style = MaterialTheme.typography.titleMedium) },
            ) { host ->
                Column {
                    if (host !== hosts.first()) RowDivider(Modifier.padding(horizontal = 16.dp))
                    HostFigures(host, monitor.running) { sheetHost = host }
                }
            }
        }
        if (measured.any { it.samples.size > 1 }) {
            section("graph") { GraphCard(measured, monitor.interval) }
        }
    }

    sheetHost?.let { host ->
        HostActionsSheet(host.host, { sheetHost = null }, name = host.name, current = Screen.ContinuousPing)
    }
}

/** The newest ping says how a host is doing now; the whole run is judged once it has stopped. */
private fun statusOf(host: PingedHost, running: Boolean): PingVerdict? = when {
    host.stats.sent == 0 -> null
    host.notFound -> PingVerdict("Host not found", Quality.POOR)
    running && host.stats.lastMs == null -> PingVerdict("Timed out", Quality.POOR)
    else -> pingVerdict(host.stats)
}

@Composable
private fun HostList(hosts: List<PingedHost>, onRemove: (PingedHost) -> Unit) {
    Column {
        hosts.forEachIndexed { i, host ->
            if (i > 0) RowDivider(Modifier.padding(start = 26.dp))
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Swatch(host)
                Text(
                    host.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                IconButton(onClick = { onRemove(host) }) { Icon(Icons.Filled.Close, "Remove ${host.name}", Modifier.size(20.dp)) }
            }
        }
    }
}

/** The host's line in the graph: its colour, and two pieces when it is dashed. */
@Composable
private fun Swatch(host: PingedHost) {
    Row(Modifier.width(26.dp), Arrangement.spacedBy(2.dp)) {
        repeat(if (isDashed(host)) 2 else 1) {
            Box(Modifier.size(if (isDashed(host)) 7.dp else 16.dp, 4.dp).clip(CircleShape).background(lineColor(host)))
        }
    }
}

@Composable
private fun HostFigures(host: PingedHost, running: Boolean, onClick: () -> Unit) {
    val stats = host.stats
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Swatch(host)
            Text(
                host.name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Spacer(Modifier.width(8.dp))
            VerdictBadge(statusOf(host, running))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Average", latencyFigure(stats.averageMs), Modifier.weight(1f), unit = stats.averageMs?.let { "ms" })
            Metric("Minimum", latencyFigure(stats.minMs), Modifier.weight(1f), unit = stats.minMs?.let { "ms" })
            Metric("Maximum", latencyFigure(stats.maxMs), Modifier.weight(1f), unit = stats.maxMs?.let { "ms" })
        }
        HintText(
            "${formatCount(stats.sent)} sent · ${formatCount(stats.received)} received · " +
                "${formatCount(stats.lost)} lost (${formatLoss(stats)}) · jitter ${formatLatency(stats.jitterMs)}",
        )
    }
}

@Composable
private fun GraphCard(hosts: List<PingedHost>, interval: PingInterval) {
    val window = WINDOW * interval.ms / 1000f
    val end = maxOf(hosts.maxOf { it.samples.lastOrNull()?.x ?: 0f }, window)
    SectionCard(title = "Latency") {
        PingGraph(
            lines = hosts.map { PingLine(it.name, it.samples, lineColor(it), isDashed(it)) },
            fromX = end - window,
            toX = end,
            startLabel = clockText((end - window).toLong()),
            endLabel = clockText(end.toLong()),
            lostColor = if (hosts.size == 1) extendedColors.danger else null,
        )
        if (hosts.size > 1) {
            ChartLegend(hosts.map { (if (isDashed(it)) "${it.name} (dashed)" else it.name) to lineColor(it) })
        }
        HintText("Milliseconds over time. A cross is a lost packet.")
    }
}

@Composable
private fun lineColor(host: PingedHost): Color = extendedColors.chart.let { it[host.slot % it.size] }

/** There are fewer colours than hosts, so the last ones share a colour and get a dashed line. */
@Composable
private fun isDashed(host: PingedHost): Boolean = host.slot >= extendedColors.chart.size

private fun report(hosts: List<PingedHost>, elapsedMs: Long): String = resultReport(
    heading = "Continuous ping, ${clockText(elapsedMs / 1000)}",
    rows = hosts.map { host ->
        val stats = host.stats
        host.host to "average ${formatLatency(stats.averageMs)}, minimum ${formatLatency(stats.minMs)}, " +
            "maximum ${formatLatency(stats.maxMs)}, jitter ${formatLatency(stats.jitterMs)}, " +
            "${formatCount(stats.sent)} sent, ${formatCount(stats.received)} received, ${formatCount(stats.lost)} lost (${formatLoss(stats)})"
    },
)
