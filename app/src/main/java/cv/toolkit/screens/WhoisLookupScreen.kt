package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CodecException
import cv.toolkit.data.WhoisDate
import cv.toolkit.data.WhoisRecord
import cv.toolkit.data.lookUpWhois
import cv.toolkit.data.parseHostPort
import cv.toolkit.data.whoisStatusText
import cv.toolkit.navigation.Screen
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.rememberHostInput
import java.io.IOException
import java.util.concurrent.TimeUnit

@Composable
fun WhoisLookupScreen(navController: NavController) {
    val context = LocalContext.current
    val run = rememberToolRun()
    val host = rememberHostInput()
    var fieldError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var record by remember { mutableStateOf<WhoisRecord?>(null) }

    fun start() {
        val target = parseHostPort(host.text)?.first?.takeIf { '.' in it || ':' in it }
        if (target == null) {
            fieldError = "Enter a domain such as example.com, or an IP address."
            return
        }
        HostHistory.get(context).add(target)
        record = null
        problem = null
        run.start {
            try {
                record = lookUpWhois(target)
            } catch (e: CodecException) {
                problem = e.message
            } catch (_: IOException) {
                problem = "The registry didn't answer. Try again in a moment. Some networks block WHOIS (port 43)."
            }
        }
    }
    LaunchedEffect(Unit) { if (host.startNow) start() }

    ToolPage(
        title = stringResource(R.string.whois_lookup_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(record != null) {
                record?.let { resultReport("WHOIS of ${it.query}", recordRows(it) + ("Name servers" to it.nameServers.joinToString(", "))) }.orEmpty()
            }
        },
    ) {
        SectionCard {
            HostField(
                value = host.text,
                onValueChange = {
                    host.text = it
                    fieldError = null
                },
                onGo = ::start,
                label = "Domain or IP address",
                suggestions = listOf("google.com", "github.com", "8.8.8.8"),
                error = fieldError,
            )
            RunButton("Look up", run.isRunning, ::start, run::stop)
        }
        problem?.let { ErrorCard(it) }
        record?.let { Record(it) }
    }
}

@Composable
private fun Record(record: WhoisRecord) {
    val (level, title, message) = verdict(record)
    VerdictCard(level, title, message)
    if (record.isFound) {
        InfoRowsCard(if (record.isAddress) "Network" else "Registration", recordRows(record))
        if (!record.isAddress) InfoRowsCard("Status", record.statuses.map { whoisStatusText(it) to it })
        if (record.nameServers.isNotEmpty()) NameServers(record.nameServers)
    }
    RawTextCard("Full record", record.raw)
}

@Composable
private fun NameServers(servers: List<String>) {
    var opened by remember { mutableStateOf<String?>(null) }
    SectionTitle("Name servers")
    AppCard {
        servers.forEach { server -> ListRow(server, onClick = { opened = server }) }
    }
    opened?.let { HostActionsSheet(it, onDismiss = { opened = null }, current = Screen.WhoisLookup) }
}

private fun verdict(record: WhoisRecord): Triple<CheckLevel, String, String> {
    if (record.isAddress) {
        return if (record.isFound) {
            Triple(CheckLevel.INFO, record.organization ?: record.networkName ?: "Registered network", "${record.query} belongs to this network.")
        } else {
            Triple(CheckLevel.INFO, "No record", "The registry has nothing on ${record.query}. It may be a private address.")
        }
    }
    if (!record.isFound) return Triple(CheckLevel.INFO, "Not registered", "Nobody has ${record.query} at the moment, so it may be free to register.")
    val expires = record.expires?.time ?: return Triple(CheckLevel.GOOD, "Registered", "${record.query} is taken. The registry doesn't say until when.")
    val days = TimeUnit.MILLISECONDS.toDays(expires - System.currentTimeMillis())
    return when {
        days < 0 -> Triple(CheckLevel.BAD, "Registration ended", "${record.query} ran out on ${dayText(expires)}.")
        days < 30 -> Triple(CheckLevel.WARNING, "Registered, ends soon", "${record.query} has to be renewed by ${dayText(expires)}, in $days days.")
        else -> Triple(CheckLevel.GOOD, "Registered", "${record.query} is taken until ${dayText(expires)}.")
    }
}

private fun WhoisDate.shown(): String = time?.let(::dayText) ?: text

private fun recordRows(record: WhoisRecord): List<Pair<String, String?>> = if (record.isAddress) {
    listOf(
        "Organization" to record.organization,
        "Network name" to record.networkName,
        "Address range" to record.network,
        "Country" to record.country,
        "AS number" to record.origin,
        "Registered" to record.created?.shown(),
        "Updated" to record.updated?.shown(),
        "Abuse contact" to record.abuseContact,
    )
} else {
    listOf(
        "Domain" to record.query,
        "Registrar" to record.registrar,
        "Registered" to record.created?.shown(),
        "Expires" to record.expires?.shown(),
        "Updated" to record.updated?.shown(),
        "Organization" to record.organization,
        "Country" to record.country,
        "Abuse contact" to record.abuseContact,
    )
}
