package cv.toolkit.screens

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.PingResult
import cv.toolkit.network.PingStats
import cv.toolkit.network.formatCount
import cv.toolkit.network.formatLatency
import cv.toolkit.network.formatLoss
import cv.toolkit.network.hostOf
import cv.toolkit.network.ping
import cv.toolkit.network.pingVerdict
import cv.toolkit.network.replyMs
import cv.toolkit.network.resolveHost
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.latencyColor
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.delay

private const val UNLIMITED = 0
private const val CUSTOM = -1
private const val DEFAULT_SIZE = 56
private const val KEPT_ROWS = 100

private val counts = listOf(4, 10, 20, UNLIMITED, CUSTOM)
private val sizes = listOf(32, DEFAULT_SIZE, 128, 512, 1024, 1472, CUSTOM)
private val popularTargets =
    listOf("google.com", "facebook.com", "youtube.com", "bing.com", "amazon.com", "apple.com", "huawei.com")

/** What was sent. A null [count] keeps going until stopped. */
private data class PingPlan(val host: String, val count: Int?, val size: Int, val startedAt: Long)

/** [reason] says why there was no reply, when that is known. */
private data class PingRow(val number: Int, val latencyMs: Double?, val reason: String?)

@Composable
fun PingTestScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gate = rememberLocalNetworkGate()
    val runner = rememberRunner()
    val listState = rememberLazyListState()

    val input = rememberHostInput()
    var count by rememberSaveable { mutableIntStateOf(4) }
    var customCount by rememberSaveable { mutableStateOf("50") }
    var size by rememberSaveable { mutableIntStateOf(DEFAULT_SIZE) }
    var customSize by rememberSaveable { mutableStateOf("256") }
    var checked by remember { mutableStateOf(false) }

    var editing by remember { mutableStateOf(true) }
    var plan by remember { mutableStateOf<PingPlan?>(null) }
    var address by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf(PingStats()) }
    var rows by remember { mutableStateOf<List<PingRow>>(emptyList()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var runs by remember { mutableIntStateOf(0) }
    var sheetHost by remember { mutableStateOf<String?>(null) }

    val host = hostOf(input.text)
    val hostError = if (host.isEmpty()) "Enter a host or IP address" else null
    val chosenCount = if (count == CUSTOM) customCount.toIntOrNull() else count
    val countError = if (count == CUSTOM && chosenCount !in 1..1000) "Enter 1 to 1000" else null
    val chosenSize = if (size == CUSTOM) customSize.toIntOrNull() else size
    val sizeError = if (size == CUSTOM && chosenSize !in 1..65500) "Enter 1 to 65500" else null

    fun send() {
        checked = true
        if (hostError != null || countError != null || sizeError != null || chosenCount == null || chosenSize == null) {
            editing = true
            return
        }
        focus.clearFocus()
        val next = PingPlan(host, chosenCount.takeIf { it != UNLIMITED }, chosenSize, System.currentTimeMillis())
        gate(host) { granted ->
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (!granted) return@gate
            HostHistory.get(context).add(host)
            plan = next
            address = null
            stats = PingStats()
            rows = emptyList()
            editing = false
            runs++
            val activity = context.findActivity()
            runner.start(onEnd = { activity?.let { AdMobManager.trackPingUsage(it) } }) {
                val target = resolveHost(next.host)
                if (target == null) {
                    problem = "Can't find “${next.host}”. Check the spelling and your connection."
                    editing = true
                    return@start
                }
                address = target.hostAddress
                var number = 0
                while (next.count == null || number < next.count) {
                    val start = SystemClock.elapsedRealtime()
                    val result = ping(target, packetSize = next.size)
                    number++
                    stats = stats.record(result.replyMs)
                    rows = (listOf(PingRow(number, result.replyMs, lossReason(result))) + rows).take(KEPT_ROWS)
                    if (number != next.count) delay((1000 - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (input.startNow) send() }
    LaunchedEffect(runs) { if (runs > 0) listState.scrollToItem(0) }

    // Read here and not inside the list, whose items can still be drawn once after a reset.
    val shownPlan = plan
    val shownStats = stats
    val shownRows = rows
    val ip = address
    ListPage(
        title = stringResource(R.string.ping_test_title),
        onBack = { navController.popBackStack() },
        state = listState,
        actions = {
            ShareResultAction(enabled = shownStats.sent > 0) { report(shownPlan, ip, shownStats, shownRows) }
        },
    ) {
        section("input") {
            SectionCard(Modifier.animateContentSize()) {
                if (editing || shownPlan == null) {
                    HostField(
                        value = input.text,
                        onValueChange = {
                            input.text = it
                            problem = null
                        },
                        onGo = ::send,
                        suggestions = popularTargets,
                        error = hostError?.takeIf { checked },
                    )
                    SelectField("Packets", counts, count, { count = it }, Modifier.fillMaxWidth(), optionLabel = ::countLabel)
                    if (count == CUSTOM) {
                        NumberField(
                            label = "Number of packets",
                            value = customCount,
                            onValueChange = { customCount = it },
                            onGo = ::send,
                            hint = "1 to 1000",
                            error = countError?.takeIf { checked },
                        )
                    }
                    SelectField(
                        label = "Packet size",
                        options = sizes,
                        selected = size,
                        onSelect = { size = it },
                        modifier = Modifier.fillMaxWidth(),
                        optionLabel = { if (it == CUSTOM) "Custom" else "${formatCount(it)} bytes" },
                    )
                    if (size == CUSTOM) {
                        NumberField(
                            label = "Bytes per packet",
                            value = customSize,
                            onValueChange = { customSize = it },
                            onGo = ::send,
                            hint = "1 to 65500. Above 1472 a packet is split up on most networks.",
                            error = sizeError?.takeIf { checked },
                        )
                    }
                } else {
                    RunSummary(
                        title = shownPlan.host,
                        detail = describePlan(shownPlan, shownStats.sent, runner.running),
                        onEdit = if (runner.running) null else ({ editing = true }),
                    )
                }
                RunButton(
                    text = if (editing || shownPlan == null) "Ping" else "Ping again",
                    running = runner.running,
                    onRun = ::send,
                    onStop = runner::stop,
                    icon = Icons.Filled.PlayArrow,
                )
            }
        }
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        if (ip != null) {
            section("figures") {
                SectionCard(title = "Whole run", trailing = { VerdictBadge(pingVerdict(shownStats)) }) {
                    PingFigures(shownStats)
                    RowDivider()
                    AddressRow("Address", ip, { sheetHost = ip })
                }
            }
        }
        if (shownStats.sent > 1) {
            section("graph") {
                SectionCard(title = "Latency") {
                    val samples = shownRows.asReversed().map { PingSample(it.number.toFloat(), it.latencyMs) }
                    PingGraph(
                        lines = listOf(PingLine("Latency", samples, extendedColors.chart[0])),
                        fromX = samples.first().x,
                        toX = samples.last().x,
                        startLabel = "Packet ${formatCount(shownRows.last().number)}",
                        endLabel = formatCount(shownRows.first().number),
                        lostColor = extendedColors.danger,
                    )
                    HintText(if (shownStats.lost > 0) "Milliseconds per packet. A cross is a lost packet." else "Milliseconds per packet.")
                }
            }
        }
        if (shownRows.isNotEmpty()) {
            val slowest = shownRows.maxOf { it.latencyMs ?: 0.0 }.coerceAtLeast(1.0)
            cardRows(
                key = "replies",
                rows = shownRows,
                rowKey = { it.number },
                header = {
                    Text("Packets", style = MaterialTheme.typography.titleMedium)
                    if (shownStats.sent > KEPT_ROWS) HintText("The last $KEPT_ROWS. The figures above cover all ${formatCount(shownStats.sent)}.")
                },
            ) { PacketRow(it, slowest) }
        }
    }

    sheetHost?.let { HostActionsSheet(it, { sheetHost = null }, name = plan?.host, current = Screen.PingTest) }
}

@Composable
private fun PacketRow(row: PingRow, slowest: Double) {
    HostRow {
        Text(
            formatCount(row.number),
            Modifier.widthIn(min = 40.dp),
            style = NumberText.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        if (row.latencyMs == null) {
            Text(
                row.reason.orEmpty(),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ProgressBar((row.latencyMs / slowest).toFloat(), Modifier.weight(1f), latencyColor(row.latencyMs), 6.dp)
        }
        Text(
            row.latencyMs?.let(::formatLatency) ?: "Lost",
            Modifier.widthIn(min = 84.dp),
            style = NumberText.Small,
            textAlign = TextAlign.End,
        )
    }
}

private fun countLabel(count: Int): String = when (count) {
    UNLIMITED -> "Until stopped"
    CUSTOM -> "Custom"
    else -> "$count packets"
}

private fun lossReason(result: PingResult): String? = when (result) {
    is PingResult.Reply -> null
    is PingResult.Unreachable -> result.from?.let { "Unreachable, says $it" } ?: "Not reachable from this network"
    is PingResult.TtlExceeded -> "Too many hops, says ${result.from}"
    PingResult.Timeout -> "No reply in 3 seconds"
    PingResult.UnknownHost -> "Host not found"
}

private fun describePlan(plan: PingPlan, sent: Int, running: Boolean): String {
    val packets = when {
        plan.count == null && running -> "Until stopped"
        running -> "${formatCount(sent)} of ${countOf(plan.count ?: 0, "packet")}"
        else -> countOf(sent, "packet") + " sent"
    }
    return "$packets · ${formatCount(plan.size)} bytes each"
}

private fun report(plan: PingPlan?, address: String?, stats: PingStats, rows: List<PingRow>): String {
    if (plan == null) return ""
    val figures = resultReport(
        heading = "Ping ${plan.host}",
        rows = listOf(
            "Address" to address,
            "Packet size" to "${formatCount(plan.size)} bytes",
            "Sent" to formatCount(stats.sent),
            "Received" to formatCount(stats.received),
            "Lost" to "${formatCount(stats.lost)} (${formatLoss(stats)})",
            "Average" to formatLatency(stats.averageMs),
            "Minimum" to formatLatency(stats.minMs),
            "Maximum" to formatLatency(stats.maxMs),
            "Jitter" to formatLatency(stats.jitterMs),
        ),
        time = plan.startedAt,
    )
    val packets = rows.asReversed().joinToString("\n") { "${it.number}: ${it.latencyMs?.let(::formatLatency) ?: "lost"}" }
    return "$figures\n\n$packets"
}
