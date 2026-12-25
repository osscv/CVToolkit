package cv.toolkit.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.LocalNetworkAccess
import cv.toolkit.navigation.Screen
import cv.toolkit.network.PingStats
import cv.toolkit.network.currentDnsServer
import cv.toolkit.network.formatLatency
import cv.toolkit.network.timeDnsServer
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.latencyColor
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText
import java.net.InetAddress
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private data class DnsProvider(val name: String, val description: String, val address: String, val secondAddress: String? = null)

private data class DnsScore(val provider: DnsProvider, val stats: PingStats = PingStats())

private val dnsProviders = listOf(
    DnsProvider("Cloudflare", "Fast and private", "1.1.1.1", "1.0.0.1"),
    DnsProvider("Google", "The most used public DNS", "8.8.8.8", "8.8.4.4"),
    DnsProvider("Quad9", "Private, blocks known malware", "9.9.9.9", "149.112.112.112"),
    DnsProvider("OpenDNS", "Cisco Umbrella, content filtering", "208.67.222.222", "208.67.220.220"),
    DnsProvider("AdGuard", "Blocks ads and trackers", "94.140.14.14", "94.140.15.15"),
    DnsProvider("CleanBrowsing", "Family-safe filtering", "185.228.168.9", "185.228.169.9"),
    DnsProvider("Comodo", "Blocks malware", "8.26.56.26", "8.20.247.20"),
    DnsProvider("UltraDNS", "Run by Neustar, before that by Verisign", "64.6.64.6", "64.6.65.6"),
    DnsProvider("Level3", "Old servers of a large carrier", "4.2.2.1", "4.2.2.2"),
)

private val testDomains = listOf("google.com", "amazon.com", "cloudflare.com", "github.com", "microsoft.com")

private enum class DnsOrder(val label: String) {
    FASTEST("Fastest"),
    RELIABLE("Reliable"),
    NAME("Name"),
}

@Composable
fun DnsBenchmarkScreen(navController: NavController) {
    val context = LocalContext.current
    val runner = rememberRunner()

    var rounds by rememberSaveable { mutableIntStateOf(5) }
    var order by rememberSaveable { mutableStateOf(DnsOrder.FASTEST) }
    var round by remember { mutableIntStateOf(0) }
    var scores by remember { mutableStateOf<List<DnsScore>>(emptyList()) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var sheetProvider by remember { mutableStateOf<DnsProvider?>(null) }

    fun test() {
        startedAt = System.currentTimeMillis()
        round = 0
        // Android 17 hides a router's DNS server until the user allows local network access.
        val own = currentDnsServer(context)?.hostAddress
            ?.takeIf { !LocalNetworkAccess.isLocalTarget(it) || LocalNetworkAccess.isGranted(context) }
            ?.takeIf { ip -> dnsProviders.none { ip == it.address || ip == it.secondAddress } }
            ?.let { DnsProvider("Your network", "What this phone uses now", it) }
        scores = (listOfNotNull(own) + dnsProviders).map { DnsScore(it) }
        runner.start {
            // The first round wakes up the radio and fills the servers' caches, so it does not count.
            for (number in 0..rounds) {
                val domain = testDomains[number % testDomains.size]
                val times = coroutineScope {
                    scores.map { async { timeDnsServer(InetAddress.getByName(it.provider.address), domain) } }.awaitAll()
                }
                if (number > 0) scores = scores.zip(times) { score, time -> score.copy(stats = score.stats.record(time)) }
                round = number
            }
        }
    }

    val running = runner.running
    val measured = scores.filter { it.stats.sent > 0 }
    val ranking = measured.sortedBy { it.stats.averageMs ?: Double.MAX_VALUE }
    ListPage(
        title = stringResource(R.string.dns_benchmark_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(enabled = measured.isNotEmpty()) { report(ranking, startedAt) } },
    ) {
        section("input") {
            SectionCard {
                if (running) {
                    RunSummary(
                        title = if (round == 0) "Warming up" else "Round $round of $rounds",
                        detail = "Asking ${countOf(scores.size, "server")} at the same time",
                        onEdit = null,
                    )
                    ProgressBar(round.toFloat() / rounds)
                } else {
                    AppSlider(
                        label = "Questions per server",
                        value = rounds.toFloat(),
                        onValueChange = { rounds = it.roundToInt() },
                        valueText = "$rounds",
                        valueRange = 3f..20f,
                        steps = 16,
                    )
                    HintText("Asks each server for well-known domains and times the answers.")
                }
                RunButton(if (measured.isEmpty()) "Start test" else "Test again", running, ::test, runner::stop, icon = Icons.Filled.PlayArrow)
            }
        }
        if (measured.isNotEmpty() && !running) section("verdict") { DnsVerdict(ranking) }
        if (measured.isNotEmpty()) {
            val slowest = measured.maxOf { it.stats.averageMs ?: 0.0 }.coerceAtLeast(1.0)
            val sorted = when (order) {
                DnsOrder.FASTEST -> ranking
                DnsOrder.RELIABLE -> ranking.sortedBy { it.stats.lossPercent }
                DnsOrder.NAME -> ranking.sortedBy { it.provider.name.lowercase() }
            }
            cardRows(
                key = "servers",
                rows = sorted,
                rowKey = { it.provider.address },
                header = {
                    Text("Average answer time", style = MaterialTheme.typography.titleMedium)
                    PillTabs(DnsOrder.entries, order, { order = it }, Modifier.fillMaxWidth()) { it.label }
                },
            ) { score ->
                Column {
                    if (score != sorted.first()) RowDivider(Modifier.padding(horizontal = 16.dp))
                    ServerRow(score, slowest) { sheetProvider = score.provider }
                }
            }
        }
    }

    sheetProvider?.let {
        HostActionsSheet(it.address, { sheetProvider = null }, name = it.name, current = Screen.DnsBenchmark)
    }
}

@Composable
private fun DnsVerdict(ranking: List<DnsScore>) {
    val best = ranking.first()
    val average = best.stats.averageMs
    if (average == null) {
        VerdictCard(CheckLevel.BAD, "No server answered", "Check your connection. Some networks and VPNs block other DNS servers.")
        return
    }
    val own = ranking.firstOrNull { it.provider.secondAddress == null }
    val gain = own?.stats?.averageMs?.minus(average)
    val comparison = when {
        own == best -> "The one your phone uses now is already the fastest here."
        gain == null -> "Tap it to copy the address."
        gain < 5 -> "The one your phone uses now is about as fast."
        else -> "That is ${formatLatency(gain)} faster than the one your phone uses now."
    }
    VerdictCard(CheckLevel.GOOD, "${best.provider.name} is fastest", "${formatLatency(average)} on average. $comparison")
}

@Composable
private fun ServerRow(score: DnsScore, slowest: Double, onClick: () -> Unit) {
    val stats = score.stats
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        Row {
            Text(score.provider.name, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(8.dp))
            Text(stats.averageMs?.let(::formatLatency) ?: "No answer", Modifier.alignByBaseline(), style = NumberText.Small)
        }
        ProgressBar(((stats.averageMs ?: 0.0) / slowest).toFloat(), color = latencyColor(stats.averageMs), thickness = 6.dp)
        HintText(score.provider.description)
        Text(
            listOfNotNull(score.provider.address, score.provider.secondAddress).joinToString("  "),
            style = MonoText.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HintText(spreadText(stats))
    }
}

private fun spreadText(stats: PingStats): String {
    val answered = if (stats.lost == 0) "all ${stats.sent} answered" else "${stats.received} of ${stats.sent} answered"
    if (stats.received == 0) return answered.replaceFirstChar(Char::uppercase)
    return "${formatLatency(stats.minMs)} to ${formatLatency(stats.maxMs)}, $answered"
}

private fun report(ranking: List<DnsScore>, startedAt: Long): String {
    val rows = ranking.map { (provider, stats) ->
        "${provider.name} (${provider.address})" to "average ${formatLatency(stats.averageMs)}, ${spreadText(stats)}"
    }
    return resultReport("DNS benchmark", rows, startedAt)
}
