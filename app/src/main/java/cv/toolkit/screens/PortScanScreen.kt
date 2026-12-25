package cv.toolkit.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Radar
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.LocalNetworkAccess
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.OpenPort
import cv.toolkit.network.formatCount
import cv.toolkit.network.hostOf
import cv.toolkit.network.ipv4Range
import cv.toolkit.network.ipv4ToLong
import cv.toolkit.network.longToIpv4
import cv.toolkit.network.parsePorts
import cv.toolkit.network.portService
import cv.toolkit.network.readLan
import cv.toolkit.network.resolveHost
import cv.toolkit.network.scanPorts
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.findActivity
import java.net.InetAddress

private const val MAX_ADDRESSES = 256

private enum class ScanTarget(val label: String) {
    HOST("One host"),
    RANGE("IP range"),
    PHONE("This phone"),
}

/** [ports] is null for the preset where they are typed in. */
private enum class PortPreset(val label: String, val ports: List<Int>?, val note: String? = null) {
    WELL_KNOWN("Well known", (1..1024).toList(), "1 to 1024"),
    COMMON("Common", (1..10_000).toList(), "1 to 10000, takes longer"),
    WEB("Web", listOf(80, 443, 8080, 8443)),
    DATABASE("Databases", listOf(1433, 1521, 3306, 5432, 6379, 27017)),
    REMOTE("Remote access", listOf(22, 23, 3389, 5900, 5901)),
    MAIL("Mail", listOf(25, 110, 143, 465, 587, 993, 995)),
    CUSTOM("Custom", null, "Your own ports and ranges"),
}

/** What was scanned; the results belong to this and not to what is in the fields now. */
private data class ScanPlan(val name: String, val hosts: Int, val ports: Int, val startedAt: Long) {
    val total: Int get() = hosts * ports
}

@Composable
fun PortScanScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gate = rememberLocalNetworkGate()
    val runner = rememberRunner()

    var target by rememberSaveable { mutableStateOf(ScanTarget.HOST) }
    val input = rememberHostInput()
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }
    var preset by rememberSaveable { mutableStateOf(PortPreset.WELL_KNOWN) }
    var customPorts by rememberSaveable { mutableStateOf("") }
    var pressed by remember { mutableStateOf(false) }

    var editing by remember { mutableStateOf(true) }
    var plan by remember { mutableStateOf<ScanPlan?>(null) }
    var checked by remember { mutableIntStateOf(0) }
    var openPorts by remember { mutableStateOf<List<OpenPort>>(emptyList()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sheetHost by remember { mutableStateOf<String?>(null) }

    val host = hostOf(input.text)
    val range = ipv4Range(from, to)
    val ports = preset.ports ?: parsePorts(customPorts)
    val hostError = if (target == ScanTarget.HOST && host.isEmpty()) "Enter a host or IP address" else null
    val fromError = if (target == ScanTarget.RANGE && ipv4ToLong(from) == null) "Enter an IPv4 address" else null
    val toError = when {
        target != ScanTarget.RANGE || fromError != null -> null
        range == null -> "Enter an address after the first one"
        range.last - range.first >= MAX_ADDRESSES -> "At most $MAX_ADDRESSES addresses at a time"
        else -> null
    }
    val portsError = if (ports == null) "Enter ports from 1 to 65535, like 22, 80, 8000-8100" else null

    fun scan(name: String, ports: List<Int>, find: suspend () -> List<InetAddress>) {
        editing = false
        plan = ScanPlan(name, 1, ports.size, System.currentTimeMillis())
        checked = 0
        openPorts = emptyList()
        val activity = context.findActivity()
        runner.start(onEnd = { activity?.let { AdMobManager.trackPortScanUsage(it) } }) {
            val addresses = find()
            if (addresses.isEmpty()) {
                problem = "Can't find “$name”. Check the spelling and your connection."
                plan = null
                editing = true
                return@start
            }
            plan = plan?.copy(hosts = addresses.size)
            // Devices nearby answer at once. A server far away needs time for the round trip.
            val near = addresses.all { it.isLoopbackAddress || LocalNetworkAccess.isLocalTarget(it.hostAddress.orEmpty()) }
            scanPorts(addresses, ports, if (near) 300 else 1_000) { count, found ->
                checked = count
                openPorts = found
            }
        }
    }

    fun start() {
        pressed = true
        if (hostError != null || fromError != null || toError != null || ports == null) {
            editing = true
            return
        }
        focus.clearFocus()
        problem = null
        if (target == ScanTarget.PHONE) {
            scan("This phone", ports) { listOf(InetAddress.getByName(readLan(context)?.ip ?: "127.0.0.1")) }
            return
        }
        gate(if (target == ScanTarget.HOST) host else from) { granted ->
            when {
                !granted -> problem = LOCAL_NETWORK_DENIED
                target == ScanTarget.HOST -> {
                    HostHistory.get(context).add(host)
                    scan(host, ports) { listOfNotNull(resolveHost(host)) }
                }
                range != null -> scan("${longToIpv4(range.first)} to ${longToIpv4(range.last)}", ports) {
                    range.map { InetAddress.getByName(longToIpv4(it)) }
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (input.startNow) start() }

    val shownPlan = plan
    val shownOpen = openPorts
    val running = runner.running
    ListPage(
        title = stringResource(R.string.port_scan_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(enabled = shownPlan != null && checked > 0) { report(shownPlan, checked, shownOpen) }
        },
    ) {
        section("input") {
            SectionCard(Modifier.animateContentSize()) {
                if (editing || shownPlan == null) {
                    PillTabs(ScanTarget.entries, target, { target = it }, Modifier.fillMaxWidth()) { it.label }
                    when (target) {
                        ScanTarget.HOST -> HostField(
                            value = input.text,
                            onValueChange = {
                                input.text = it
                                problem = null
                            },
                            onGo = ::start,
                            error = hostError?.takeIf { pressed },
                        )
                        ScanTarget.RANGE -> {
                            AddressField("First address", from, { from = it }, "192.168.1.1", null, fromError?.takeIf { pressed }, ::start)
                            AddressField(
                                label = "Last address",
                                value = to,
                                onValueChange = { to = it },
                                placeholder = "192.168.1.254",
                                hint = "The last number alone is enough",
                                error = toError?.takeIf { pressed },
                                onGo = ::start,
                            )
                        }
                        ScanTarget.PHONE -> HintText("Shows which ports other devices on your network can reach on this phone.")
                    }
                    SelectField(
                        label = "Ports",
                        options = PortPreset.entries,
                        selected = preset,
                        onSelect = { preset = it },
                        modifier = Modifier.fillMaxWidth(),
                        optionSupporting = { it.note ?: it.ports?.joinToString() },
                        optionLabel = { it.label },
                    )
                    if (preset == PortPreset.CUSTOM) {
                        AppTextField(
                            value = customPorts,
                            onValueChange = { customPorts = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Port numbers") },
                            placeholder = { Text("22, 80, 8000-8100") },
                            supportingText = portsError?.takeIf { pressed }?.let { { Text(it) } },
                            isError = pressed && portsError != null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { start() }),
                        )
                    }
                } else {
                    RunSummary(
                        title = shownPlan.name,
                        detail = when {
                            running -> "${formatCount(checked)} of ${countOf(shownPlan.total, "port")} checked, ${shownOpen.size} open"
                            else -> countOf(checked, "port") + " checked"
                        },
                        onEdit = if (running) null else ({ editing = true }),
                    )
                    if (running) ProgressBar(checked.toFloat() / shownPlan.total)
                }
                RunButton(
                    text = if (editing || shownPlan == null) "Scan ports" else "Scan again",
                    running = running,
                    onRun = ::start,
                    onStop = runner::stop,
                    icon = Icons.Filled.Radar,
                )
            }
        }
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        if (shownPlan != null && !running && checked > 0) {
            section("verdict") { ScanVerdict(shownPlan, checked, shownOpen) }
        }
        shownOpen.groupBy { it.ip }.toList().sortedBy { (ip, _) -> ipv4ToLong(ip) }.forEach { (ip, found) ->
            val sorted = found.sortedBy { it.port }
            cardRows(
                key = "open-$ip",
                rows = sorted,
                rowKey = { it.port },
                header = {
                    Text(countOf(found.size, "open port"), style = MaterialTheme.typography.titleMedium)
                    AddressRow("Address", ip, { sheetHost = ip })
                    RowDivider()
                },
            ) { port ->
                Column {
                    if (port != sorted.first()) RowDivider(Modifier.padding(start = 84.dp, end = 16.dp))
                    PortRow(port.port)
                }
            }
        }
    }

    sheetHost?.let { HostActionsSheet(it, { sheetHost = null }, current = Screen.PortScan) }
}

@Composable
private fun ScanVerdict(plan: ScanPlan, checked: Int, open: List<OpenPort>) {
    val where = if (plan.hosts > 1) " on ${countOf(plan.hosts, "address", "addresses")}" else ""
    val stopped = if (checked < plan.total) " Stopped before the end." else ""
    if (open.isEmpty()) {
        VerdictCard(
            level = CheckLevel.INFO,
            title = "No open ports",
            message = "None of ${countOf(checked, "port")}$where answered. They are closed, or a firewall hides them.$stopped",
        )
    } else {
        VerdictCard(
            level = CheckLevel.INFO,
            title = "${formatCount(open.size)} open of ${formatCount(checked)}",
            message = "The other ports$where are closed, or a firewall hides them.$stopped",
        )
    }
}

@Composable
private fun PortRow(port: Int) {
    val service = portService(port)
    HostRow {
        Text("$port", Modifier.widthIn(min = 52.dp), style = NumberText.Small)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(service?.name ?: "Unknown service", style = MaterialTheme.typography.titleSmall)
            HintText(service?.description ?: "Not a port with a well-known use")
        }
    }
}

@Composable
private fun AddressField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    hint: String?,
    error: String?,
    onGo: () -> Unit,
) {
    AppTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.replace(',', '.').filter { it in '0'..'9' || it == '.' }) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        supportingText = (error ?: hint)?.let { { Text(it) } },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
    )
}

private fun report(plan: ScanPlan?, checked: Int, open: List<OpenPort>): String {
    if (plan == null) return ""
    val rows = open.sortedWith(compareBy({ ipv4ToLong(it.ip) ?: 0L }, { it.port })).map { (ip, port) ->
        val service = portService(port)?.let { "${it.name}, ${it.description}" } ?: "unknown service"
        (if (plan.hosts > 1) "$ip port $port" else "Port $port") to service
    }
    val count = "Open" to "${formatCount(open.size)} of ${formatCount(checked)} checked"
    return resultReport("Port scan of ${plan.name}", listOf(count) + rows, plan.startedAt)
}
