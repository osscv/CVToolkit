package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CertificateDetails
import cv.toolkit.data.TlsResult
import cv.toolkit.data.describeWebError
import cv.toolkit.data.inspectTls
import cv.toolkit.data.parseHostPort
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.rememberHostInput
import java.io.IOException
import java.util.concurrent.TimeUnit

private val popularSites = listOf("google.com", "github.com", "amazon.com", "cloudflare.com", "microsoft.com")
private const val MAX_NAMES = 30

@Composable
fun SSLCheckerScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    val host = rememberHostInput()
    var port by rememberSaveable { mutableStateOf("443") }
    var hostError by remember { mutableStateOf<String?>(null) }
    var portError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<TlsResult?>(null) }

    fun start() {
        val target = parseHostPort(host.text)
        val number = target?.second ?: port.toIntOrNull()?.takeIf { it in 1..65535 }
        hostError = if (target == null) "Enter a host such as example.com." else null
        portError = if (number == null) "Use a number from 1 to 65535." else null
        if (target == null || number == null) return
        port = number.toString()
        HostHistory.get(context).add(target.first)
        gate(target.first) { granted ->
            result = null
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    result = inspectTls(target.first, number)
                } catch (e: IOException) {
                    problem = describeWebError(e)
                } catch (_: SecurityException) {
                    problem = "Android didn't allow this connection."
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (host.startNow) start() }

    ToolPage(
        title = stringResource(R.string.ssl_checker_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(result != null) { result?.let(::tlsReport).orEmpty() } },
    ) {
        SectionCard {
            HostField(
                value = host.text,
                onValueChange = {
                    host.text = it
                    hostError = null
                },
                onGo = ::start,
                label = "Website or host",
                suggestions = popularSites,
                error = hostError,
            )
            AppTextField(
                value = port,
                onValueChange = { text ->
                    port = text.filter(Char::isDigit).take(5)
                    portError = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Port") },
                supportingText = portError?.let { { Text(it) } },
                isError = portError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { start() }),
            )
            ChipSelector(
                options = listOf("443", "8443", "993", "853"),
                selected = port,
                onSelect = {
                    port = it
                    portError = null
                },
            )
            RunButton("Check certificate", run.isRunning, ::start, run::stop)
        }
        problem?.let { ErrorCard(it) }
        result?.let { TlsReport(it) }
    }
}

@Composable
private fun TlsReport(result: TlsResult) {
    val leaf = result.chain.first()
    val verdict = tlsVerdict(result)
    VerdictCard(verdict.level, verdict.title, verdict.detail)
    SectionCard(title = "Checks") {
        Column {
            tlsChecks(result).forEachIndexed { index, check ->
                if (index > 0) RowDivider()
                CheckRow(check.level, check.title, check.detail, check.status)
            }
        }
    }
    InfoRowsCard(
        "Connection",
        listOf(
            "Host" to "${result.host}:${result.port}",
            "IP address" to result.address,
            "Protocol" to protocolName(result.protocol),
            "Cipher" to result.cipher,
            "Handshake" to "${result.millis} ms",
        ),
    )
    result.chain.forEachIndexed { index, certificate -> InfoRowsCard(certificateRole(index, certificate), certificateRows(certificate)) }
    if (leaf.names.isNotEmpty()) {
        SectionCard(
            title = if (leaf.names.size == 1) "Valid for 1 name" else "Valid for ${leaf.names.size} names",
            trailing = { CopyButton(leaf.names.joinToString("\n"), description = "Copy names") },
        ) {
            Text(leaf.names.take(MAX_NAMES).joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
            if (leaf.names.size > MAX_NAMES) HintText("And ${leaf.names.size - MAX_NAMES} more. Copy gives the whole list.")
        }
    }
}

private class TlsFinding(val level: CheckLevel, val title: String, val detail: String, val status: String = "")

private fun daysText(days: Long) = if (days == 1L) "1 day" else "$days days"

private fun tlsVerdict(result: TlsResult): TlsFinding {
    val leaf = result.chain.first()
    val now = System.currentTimeMillis()
    val daysLeft = TimeUnit.MILLISECONDS.toDays(leaf.validUntil - now)
    return when {
        leaf.validUntil < now ->
            TlsFinding(CheckLevel.BAD, "Certificate expired", "It ended on ${dayText(leaf.validUntil)}. Browsers will show a warning.")
        leaf.validFrom > now ->
            TlsFinding(CheckLevel.BAD, "Not valid yet", "It starts on ${dayText(leaf.validFrom)}. Check the date of this phone too.")
        !result.isNameValid ->
            TlsFinding(CheckLevel.BAD, "Wrong certificate", "It is for ${leaf.names.firstOrNull() ?: leaf.name}, not for ${result.host}.")
        !result.isTrusted && leaf.isSelfSigned ->
            TlsFinding(CheckLevel.BAD, "Self-signed", "The server vouches for itself, so nobody else has confirmed who it is.")
        !result.isTrusted ->
            TlsFinding(CheckLevel.BAD, "Not trusted", "This phone doesn't know the issuer, or the server left out part of the chain.")
        daysLeft < 14 ->
            TlsFinding(CheckLevel.WARNING, "Expires in ${daysText(daysLeft)}", "The connection is secure, but the certificate has to be renewed soon.")
        else -> TlsFinding(CheckLevel.GOOD, "Secure", "The certificate is trusted and valid for another ${daysText(daysLeft)}.")
    }
}

private fun tlsChecks(result: TlsResult): List<TlsFinding> {
    val leaf = result.chain.first()
    val now = System.currentTimeMillis()
    val inDate = now in leaf.validFrom..leaf.validUntil
    val modern = result.protocol == "TLSv1.3" || result.protocol == "TLSv1.2"
    fun finding(passed: Boolean, title: String, detail: String, good: String, bad: String, failed: CheckLevel = CheckLevel.BAD) =
        TlsFinding(if (passed) CheckLevel.GOOD else failed, title, detail, if (passed) good else bad)
    return listOf(
        finding(result.isTrusted, "Issuer", leaf.issuer, "Trusted", "Not trusted"),
        finding(result.isNameValid, "Host name", result.host, "Matches", "No match"),
        finding(inDate, "Dates", "Until ${dayText(leaf.validUntil)}", "Valid", "Not valid"),
        finding(modern, "Protocol", protocolName(result.protocol), "Current", "Outdated", CheckLevel.WARNING),
        finding(!leaf.hasWeakKey, "Key", keyText(leaf), "Strong", "Weak", CheckLevel.WARNING),
        finding(!leaf.hasWeakSignature, "Signature", leaf.signatureAlgorithm, "Strong", "Weak", CheckLevel.WARNING),
    )
}

private fun protocolName(protocol: String) = protocol.replace("TLSv", "TLS ").replace("SSLv", "SSL ")

private fun keyText(certificate: CertificateDetails) = listOfNotNull(certificate.keyType, certificate.keyBits?.let { "$it bits" }).joinToString(", ")

private fun certificateRole(index: Int, certificate: CertificateDetails) = when {
    index == 0 -> "Server certificate"
    certificate.isSelfSigned -> "Root certificate"
    else -> "Intermediate certificate"
}

private fun certificateRows(certificate: CertificateDetails): List<Pair<String, String?>> = listOf(
    "Name" to certificate.name,
    "Organization" to certificate.organization,
    "Issued by" to certificate.issuer,
    "Valid from" to dayText(certificate.validFrom),
    "Valid until" to dayText(certificate.validUntil),
    "Key" to keyText(certificate),
    "Signature" to certificate.signatureAlgorithm,
    "Version" to "${certificate.version}",
    "Serial number" to certificate.serial,
    "SHA-256" to certificate.sha256,
    "SHA-1" to certificate.sha1,
)

private fun tlsReport(result: TlsResult): String {
    val verdict = tlsVerdict(result)
    val rows = listOf(
        "Verdict" to "${verdict.title}. ${verdict.detail}",
        "Protocol" to protocolName(result.protocol),
        "Cipher" to result.cipher,
    ) + result.chain.flatMapIndexed { index, certificate -> listOf("" to "\n${certificateRole(index, certificate)}") + certificateRows(certificate) }
    return resultReport("Certificate of ${result.host}:${result.port}", rows)
}
