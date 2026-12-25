package cv.toolkit.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.Hop
import cv.toolkit.network.MAX_HOPS
import cv.toolkit.network.PingStats
import cv.toolkit.network.TraceEnd
import cv.toolkit.network.allAddresses
import cv.toolkit.network.formatLatency
import cv.toolkit.network.formatLoss
import cv.toolkit.network.hostOf
import cv.toolkit.network.largestJump
import cv.toolkit.network.latencyFigure
import cv.toolkit.network.reverseName
import cv.toolkit.network.traceRoute
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectSheet
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.latencyColor
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import cv.toolkit.ui.theme.findActivity
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.launch

private val traceTargets = listOf("google.com", "baidu.com", "apple.com", "facebook.com", "youtube.com")

/** The way to one address. [end] is null while it is being traced, or when it was stopped. */
private data class TracedRoute(val target: String, val hops: List<Hop> = emptyList(), val end: TraceEnd? = null)

private class AddressChoice(val label: String, val note: String?, val addresses: List<InetAddress>)

@Composable
fun TracerouteScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gate = rememberLocalNetworkGate()
    val runner = rememberRunner()
    val listState = rememberLazyListState()

    val input = rememberHostInput()
    var checked by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<AddressChoice>>(emptyList()) }
    var editing by remember { mutableStateOf(true) }
    var tracedHost by remember { mutableStateOf("") }
    var startedAt by remember { mutableStateOf(0L) }
    val routes = remember { mutableStateListOf<TracedRoute>() }
    val names = remember { mutableStateMapOf<String, String>() }
    var runs by remember { mutableIntStateOf(0) }
    var sheetHost by remember { mutableStateOf<String?>(null) }

    val host = hostOf(input.text)
    val hostError = if (host.isEmpty()) "Enter a host or IP address" else null

    fun trace(target: String, addresses: List<InetAddress>) {
        routes.clear()
        tracedHost = target
        startedAt = System.currentTimeMillis()
        editing = false
        runs++
        val activity = context.findActivity()
        runner.start(onEnd = { activity?.let { AdMobManager.trackTracerouteUsage(it) } }) {
            for (address in addresses) {
                val index = routes.size
                routes += TracedRoute(address.hostAddress.orEmpty())
                val end = traceRoute(address) { hop ->
                    routes[index] = routes[index].copy(hops = routes[index].hops + hop)
                    val ip = hop.address
                    if (ip != null && ip !in names) launch { reverseName(ip)?.let { names[ip] = it } }
                }
                routes[index] = routes[index].copy(end = end)
            }
        }
    }

    fun find() {
        checked = true
        if (hostError != null) return
        focus.clearFocus()
        gate(host) { granted ->
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) {
                HostHistory.get(context).add(host)
                runner.start {
                    val addresses = allAddresses(host)
                    when (addresses.size) {
                        0 -> problem = "Can't find “$host”. Check the spelling and your connection."
                        1 -> trace(host, addresses)
                        else -> choices = choicesFor(addresses)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (input.startNow) find() }
    LaunchedEffect(runs) { if (runs > 0) listState.scrollToItem(0) }

    val shownRoutes = routes.toList()
    val running = runner.running
    ListPage(
        title = stringResource(R.string.traceroute_title),
        onBack = { navController.popBackStack() },
        state = listState,
        actions = {
            ShareResultAction(enabled = shownRoutes.any { it.hops.isNotEmpty() }) {
                report(tracedHost, shownRoutes, names, startedAt)
            }
        },
    ) {
        section("input") {
            SectionCard(Modifier.animateContentSize()) {
                if (editing || shownRoutes.isEmpty()) {
                    HostField(
                        value = input.text,
                        onValueChange = {
                            input.text = it
                            problem = null
                        },
                        onGo = ::find,
                        suggestions = traceTargets,
                        enabled = !running,
                        error = hostError?.takeIf { checked },
                    )
                } else {
                    RunSummary(
                        title = tracedHost,
                        detail = progressText(shownRoutes, running),
                        onEdit = if (running) null else ({ editing = true }),
                    )
                }
                RunButton(
                    text = if (editing || shownRoutes.isEmpty()) "Trace route" else "Trace again",
                    running = running,
                    onRun = ::find,
                    onStop = runner::stop,
                    icon = Icons.Filled.PlayArrow,
                )
            }
        }
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        shownRoutes.forEachIndexed { i, route ->
            if (route.hops.isNotEmpty()) {
                val live = running && i == shownRoutes.lastIndex
                val slowest = route.hops.maxOf { it.stats.maxMs ?: 0.0 }.coerceAtLeast(1.0)
                cardRows(
                    key = "route-$i",
                    rows = route.hops,
                    rowKey = { it.number },
                    header = { RouteHeader(route, live, slowest) },
                ) { hop ->
                    Column {
                        if (hop.number > 1) RowDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                        HopRow(hop, names[hop.address], slowest) { sheetHost = hop.address }
                    }
                }
            }
        }
    }

    if (choices.isNotEmpty()) {
        SelectSheet(
            title = "Which address?",
            options = choices,
            selected = null,
            onSelect = { trace(host, it.addresses) },
            onDismiss = { choices = emptyList() },
            optionSupporting = { it.note },
            optionLabel = { it.label },
        )
    }
    sheetHost?.let { HostActionsSheet(it, { sheetHost = null }, name = names[it], current = Screen.Traceroute) }
}

private fun choicesFor(addresses: List<InetAddress>): List<AddressChoice> =
    addresses.map { AddressChoice(it.hostAddress.orEmpty(), if (it is Inet6Address) "IPv6" else "IPv4", listOf(it)) } +
        AddressChoice("All ${addresses.size} addresses", "One after the other", addresses)

@Composable
private fun RouteHeader(route: TracedRoute, live: Boolean, slowest: Double) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "To ${route.target}",
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        val (word, color) = verdictOf(route, live)
        StatusBadge(word, color)
    }
    val last = route.hops.last()
    val reached = route.end == TraceEnd.REACHED
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Metric("Hops", if (reached) "${last.number}" else "–", Modifier.weight(1f))
        val total = last.stats.averageMs.takeIf { reached }
        Metric("To the target", latencyFigure(total), Modifier.weight(1f), unit = total?.let { "ms" })
        Metric("Silent hops", "${route.hops.count { it.address == null }}", Modifier.weight(1f))
    }
    val jump = largestJump(route.hops)?.let { (hop, ms) -> "Hop $hop adds the most time, ${formatLatency(ms)}. " }.orEmpty()
    HintText("${jump}Bars run from 0 to ${formatLatency(slowest)}, with a mark at the average.")
}

@Composable
private fun verdictOf(route: TracedRoute, live: Boolean): Pair<String, Color> = when {
    route.end == TraceEnd.REACHED -> "Reached" to extendedColors.success
    route.end == TraceEnd.UNREACHABLE -> "Unreachable" to extendedColors.danger
    route.end == TraceEnd.TOO_FAR -> "Not reached" to extendedColors.warning
    live -> "Tracing" to MaterialTheme.colorScheme.primary
    else -> "Stopped" to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun HopRow(hop: Hop, name: String?, slowest: Double, onClick: () -> Unit) {
    HostRow(onClick.takeIf { hop.address != null }) {
        Text(
            "${hop.number}",
            Modifier.widthIn(min = 24.dp),
            style = NumberText.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        if (hop.address == null) {
            Text("No reply", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@HostRow
        }
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    name ?: hop.address,
                    Modifier.weight(1f).alignByBaseline(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(formatLatency(hop.stats.averageMs), Modifier.alignByBaseline(), style = NumberText.Small)
            }
            Row {
                Text(
                    if (name != null) hop.address else "",
                    Modifier.weight(1f).alignByBaseline(),
                    style = MonoText.Label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${formatLoss(hop.stats)} lost",
                    Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (hop.stats.received > 0) RangeBar(hop.stats, slowest, Modifier.padding(top = 6.dp, bottom = 2.dp))
        }
    }
}

/** Fastest to slowest reply on a scale all hops share, with a mark at the average. */
@Composable
private fun RangeBar(stats: PingStats, slowest: Double, modifier: Modifier = Modifier) {
    val average = stats.averageMs ?: return
    val track = MaterialTheme.colorScheme.surfaceVariant
    val range = latencyColor(average)
    val mark = MaterialTheme.colorScheme.onSurface
    val summary = "From ${formatLatency(stats.minMs)} to ${formatLatency(stats.maxMs)}"
    Canvas(modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = summary }) {
        val thickness = 4.dp.toPx()
        val start = thickness / 2
        val middle = size.height / 2
        fun xOf(ms: Double) = start + (size.width - thickness) * (ms / slowest).toFloat().coerceIn(0f, 1f)
        drawLine(track, Offset(start, middle), Offset(size.width - start, middle), thickness, StrokeCap.Round)
        drawLine(
            range,
            Offset(xOf(stats.minMs ?: average), middle),
            Offset(xOf(stats.maxMs ?: average), middle),
            thickness,
            StrokeCap.Round,
        )
        drawLine(mark, Offset(xOf(average), 0f), Offset(xOf(average), size.height), 2.dp.toPx(), StrokeCap.Round)
    }
}

private fun progressText(routes: List<TracedRoute>, running: Boolean): String {
    val hop = routes.last().hops.size
    val which = if (routes.size > 1) "Address ${routes.size}, " else ""
    return when {
        running && hop == 0 -> "${which}first hop"
        running -> "${which}hop $hop of at most $MAX_HOPS"
        routes.size > 1 -> countOf(routes.size, "address", "addresses") + " traced"
        else -> countOf(hop, "hop") + " traced"
    }
}

private fun report(host: String, routes: List<TracedRoute>, names: Map<String, String>, startedAt: Long): String =
    routes.joinToString("\n\n") { route ->
        val rows = route.hops.map { hop ->
            val address = hop.address
            val text = if (address == null) {
                "no reply"
            } else {
                val name = names[address]?.let { "$it ($address)" } ?: address
                "$name, average ${formatLatency(hop.stats.averageMs)}, minimum ${formatLatency(hop.stats.minMs)}, " +
                    "maximum ${formatLatency(hop.stats.maxMs)}, ${formatLoss(hop.stats)} lost"
            }
            "${hop.number}" to text
        }
        resultReport("Traceroute to $host (${route.target})", rows, startedAt)
    }
