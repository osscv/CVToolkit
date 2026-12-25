package cv.toolkit.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.google.gson.JsonParseException
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.LocalNetworkAccess
import cv.toolkit.data.OpenData
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.DnsAnswer
import cv.toolkit.network.DnsRecord
import cv.toolkit.network.addressScope
import cv.toolkit.network.allAddresses
import cv.toolkit.network.hostOf
import cv.toolkit.network.parseIpAddress
import cv.toolkit.network.queryDns
import cv.toolkit.network.reverseDnsName
import cv.toolkit.network.reverseName
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.rememberHostInput
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.findActivity
import java.io.IOException
import java.net.Inet6Address
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** The order in which records are asked for and shown, with a heading that explains the type. */
private val recordTitles = mapOf(
    "PTR" to "Host names (PTR)",
    "A" to "IPv4 addresses (A)",
    "AAAA" to "IPv6 addresses (AAAA)",
    "CNAME" to "Aliases (CNAME)",
    "MX" to "Mail servers (MX)",
    "NS" to "Name servers (NS)",
    "TXT" to "Text records (TXT)",
    "SOA" to "Zone details (SOA)",
)

/** [missing] are the record types nobody answered for. */
private data class DnsFindings(
    val question: String,
    val isAddress: Boolean,
    val records: List<DnsRecord>,
    val exists: Boolean,
    val missing: List<String>,
    val time: Long = System.currentTimeMillis(),
)

@Composable
fun DnsLookupScreen(navController: NavController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gate = rememberLocalNetworkGate()
    val runner = rememberRunner()

    val input = rememberHostInput()
    var pressed by remember { mutableStateOf(false) }
    var lookup by remember { mutableStateOf<DnsFindings?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sheetHost by remember { mutableStateOf<String?>(null) }

    val host = hostOf(input.text)
    val hostError = if (host.isEmpty()) "Enter a domain or an IP address" else null

    fun lookUp() {
        pressed = true
        if (hostError != null) return
        focus.clearFocus()
        gate(host) { granted ->
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) {
                HostHistory.get(context).add(host)
                lookup = null
                val activity = context.findActivity()
                runner.start(onEnd = { activity?.let { AdMobManager.trackDnsUsage(it) } }) {
                    try {
                        lookup = if (parseIpAddress(host) != null) reverseLookup(host) else forwardLookup(host)
                    } catch (e: IOException) {
                        problem = OpenData.describe(e)
                    } catch (e: JsonParseException) {
                        problem = OpenData.describe(e)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (input.startNow) lookUp() }

    val shown = lookup
    ListPage(
        title = stringResource(R.string.dns_lookup_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(enabled = shown != null) { shown?.let(::report).orEmpty() } },
    ) {
        section("input") {
            SectionCard {
                HostField(
                    value = input.text,
                    onValueChange = {
                        input.text = it
                        problem = null
                    },
                    onGo = ::lookUp,
                    label = "Domain or IP address",
                    suggestions = listOf("google.com", "cloudflare.com", "8.8.8.8"),
                    error = hostError?.takeIf { pressed },
                )
                ActionButton("Look up", ::lookUp, Modifier.fillMaxWidth(), loading = runner.running)
            }
        }
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        if (shown == null) return@ListPage
        section("verdict") { LookupVerdict(shown) }
        recordTitles.forEach { (type, title) ->
            val records = shown.records.filter { it.type == type }
            if (records.isNotEmpty()) {
                section(type) {
                    if (type == "SOA") InfoRowsCard(title, zoneRows(records.first().value))
                    else RecordCard(title, records) { sheetHost = it }
                }
            }
        }
        if (shown.isAddress) {
            section("address") {
                InfoRowsCard(
                    title = "Address",
                    rows = listOf(
                        "Type" to if (':' in shown.question) "IPv6" else "IPv4",
                        "Use" to addressScope(shown.question),
                        "Reverse name" to reverseDnsName(shown.question),
                    ),
                )
            }
        }
    }

    sheetHost?.let { HostActionsSheet(it, { sheetHost = null }, current = Screen.DnsLookup) }
}

@Composable
private fun LookupVerdict(lookup: DnsFindings) {
    val gaps = if (lookup.missing.isEmpty()) "" else " No answer about ${lookup.missing.joinToString()}, so try again for those."
    when {
        lookup.records.isNotEmpty() -> VerdictCard(
            level = if (lookup.missing.isEmpty()) CheckLevel.GOOD else CheckLevel.WARNING,
            title = countOf(lookup.records.size, "record") + " found",
            message = "For ${lookup.question}.$gaps",
        )
        lookup.isAddress -> VerdictCard(
            level = CheckLevel.INFO,
            title = "No name",
            message = "Nobody has registered a host name for ${lookup.question}. That is common and not a fault.",
        )
        !lookup.exists -> VerdictCard(
            level = CheckLevel.BAD,
            title = "Domain not found",
            message = "${lookup.question} is not registered, or it is misspelled.",
        )
        else -> VerdictCard(
            level = CheckLevel.WARNING,
            title = "No records",
            message = "${lookup.question} exists but has no records of the usual types.$gaps",
        )
    }
}

@Composable
private fun RecordCard(title: String, records: List<DnsRecord>, onHost: (String) -> Unit) {
    SectionCard(title = title) {
        Column {
            records.forEachIndexed { i, record ->
                if (i > 0) RowDivider()
                val value = recordValue(record)
                val isText = record.type == "TXT"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (isText) Modifier else Modifier.clickable { onHost(value) })
                        .heightIn(min = 48.dp)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        val style = if (record.type == "A" || record.type == "AAAA") MonoText.Body else MaterialTheme.typography.bodyMedium
                        if (isText) SelectionContainer { Text(value, style = style) } else Text(value, style = style)
                        recordNote(record)?.let { HintText(it) }
                    }
                    CopyButton(value)
                }
            }
        }
    }
}

// ─── Lookup ─────────────────────────────────────────────────────────────────

private val forwardTypes = recordTitles.keys - "PTR"

private suspend fun forwardLookup(host: String): DnsFindings {
    if (LocalNetworkAccess.isLocalTarget(host)) {
        // Public DNS knows nothing about names on the local network.
        val records = allAddresses(host).map { DnsRecord(if (it is Inet6Address) "AAAA" else "A", it.hostAddress.orEmpty()) }
        return DnsFindings(host, false, records, exists = records.isNotEmpty(), missing = emptyList())
    }
    val answers = coroutineScope {
        forwardTypes.map { type -> async { type to attempt { queryDns(host, type) } } }.awaitAll()
    }
    val good = answers.mapNotNull { (_, result) -> result.getOrNull() }
    if (good.isEmpty()) throw answers.firstNotNullOf { (_, result) -> result.exceptionOrNull() }
    return DnsFindings(
        question = host,
        isAddress = false,
        records = good.flatMap(DnsAnswer::records).distinctBy { it.type to it.value },
        exists = good.any { it.nameExists },
        missing = answers.filter { (_, result) -> result.isFailure }.map { (type, _) -> type },
    )
}

private suspend fun reverseLookup(ip: String): DnsFindings {
    val records = if (addressScope(ip) == "Public") {
        queryDns(reverseDnsName(ip).orEmpty(), "PTR").records.filter { it.type == "PTR" }
    } else {
        listOfNotNull(reverseName(ip)?.let { DnsRecord("PTR", it) })
    }
    return DnsFindings(ip, true, records, exists = true, missing = emptyList())
}

/** Lets one record type fail without losing the others. Being cancelled is not a failure. */
private suspend fun attempt(query: suspend () -> DnsAnswer): Result<DnsAnswer> = try {
    Result.success(query())
} catch (e: IOException) {
    Result.failure(e)
} catch (e: JsonParseException) {
    Result.failure(e)
}

// ─── Records ────────────────────────────────────────────────────────────────

/** The part people look for: the server without its priority, names without the final dot. */
internal fun recordValue(record: DnsRecord): String = when (record.type) {
    "MX" -> record.value.substringAfter(' ').trimEnd('.')
    "TXT" -> record.value.replace("\" \"", "")
    else -> record.value.trimEnd('.')
}

internal fun recordNote(record: DnsRecord): String? {
    val priority = if (record.type == "MX") "Priority ${record.value.substringBefore(' ')}" else null
    val kept = record.ttlSeconds?.let { "kept for ${durationText(it)}" }
    return listOfNotNull(priority, kept).joinToString(" · ").replaceFirstChar(Char::uppercase).ifEmpty { null }
}

internal fun durationText(seconds: Long): String = when {
    seconds < 60 -> countOf(seconds.toInt(), "second")
    seconds < 3600 -> "${seconds / 60} min"
    seconds < 86_400 -> "${seconds / 3600} h"
    else -> countOf((seconds / 86_400).toInt(), "day")
}

/** Splits "ns1.example.com. admin.example.com. 2024 7200 900 1209600 300" into its parts. */
internal fun zoneRows(value: String): List<Pair<String, String?>> {
    val parts = value.split(' ')
    if (parts.size < 7) return listOf("Record" to value)
    fun time(index: Int) = parts[index].toLongOrNull()?.let(::durationText)
    return listOf(
        "Main server" to parts[0].trimEnd('.'),
        // The first dot stands for the @ in the mail address.
        "Contact" to parts[1].trimEnd('.').replaceFirst(".", "@"),
        "Serial" to parts[2],
        "Refresh" to time(3),
        "Retry" to time(4),
        "Expires" to time(5),
        "Not found kept for" to time(6),
    )
}

private fun report(lookup: DnsFindings): String {
    val records = recordTitles.keys.flatMap { type -> lookup.records.filter { it.type == type } }
        .map { it.type to if (it.type == "MX") it.value.trimEnd('.') else recordValue(it) }
    val rows = records.ifEmpty { listOf("" to "No records found") }
    return resultReport("DNS lookup of ${lookup.question}", rows, lookup.time)
}
