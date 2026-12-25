package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.SecurityAudit
import cv.toolkit.device.SecurityFinding
import cv.toolkit.device.auditSecurity
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.Gauge
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.NumberText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SecurityAuditScreen(navController: NavController) {
    val context = LocalContext.current
    var audit by remember { mutableStateOf<SecurityAudit?>(null) }
    // Runs again on return from the settings, so a fixed problem disappears.
    WhileVisible { audit = withContext(Dispatchers.IO) { auditSecurity(context) } }

    ToolPage(
        title = stringResource(R.string.security_audit_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(audit != null) { audit?.let(::auditReport).orEmpty() } },
    ) {
        val result = audit
        if (result == null) {
            LoadingState(message = "Checking your phone")
            return@ToolPage
        }
        ScoreCard(result)
        FindingsCard("Needs attention", result.findings.filter { it.level == CheckLevel.BAD } + result.findings.filter { it.level == CheckLevel.WARNING })
        FindingsCard("Check yourself", result.findings.filter { it.level == CheckLevel.INFO })
        FindingsCard("All good", result.findings.filter { it.level == CheckLevel.GOOD })
    }
}

private fun auditLevel(audit: SecurityAudit): CheckLevel = when {
    audit.problems > 0 -> CheckLevel.BAD
    audit.warnings > 0 -> CheckLevel.WARNING
    else -> CheckLevel.GOOD
}

private fun auditVerdict(audit: SecurityAudit): Pair<String, String> = when (auditLevel(audit)) {
    CheckLevel.BAD -> "Your phone is at risk" to "Found ${countOf(audit.problems, "problem")}. Tap one to open its setting."
    CheckLevel.WARNING -> "Could be safer" to "Nothing serious, but ${countOf(audit.warnings, "setting")} could be better."
    else -> "Well protected" to "Every check passed."
}

@Composable
private fun ScoreCard(audit: SecurityAudit) {
    val (title, message) = auditVerdict(audit)
    SectionCard {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Gauge(audit.passed.toFloat() / audit.judged.coerceAtLeast(1), diameter = 200.dp, color = checkColor(auditLevel(audit))) {
                Text("${audit.passed}/${audit.judged}", style = NumberText.Hero)
                Text("Checks passed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun FindingsCard(title: String, findings: List<SecurityFinding>) {
    if (findings.isEmpty()) return
    val context = LocalContext.current
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(bottom = 8.dp)) {
            Text(title, Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleMedium)
            findings.forEachIndexed { index, finding ->
                if (index > 0) RowDivider(Modifier.padding(start = 50.dp, end = 16.dp))
                val open: () -> Unit = { context.openSettingsPage(*finding.settings.toTypedArray()) }
                HostRow(open.takeIf { finding.settings.isNotEmpty() }) {
                    CheckContent(finding.level, finding.name, finding.detail, finding.status)
                }
            }
        }
    }
}

private fun auditReport(audit: SecurityAudit): String {
    val (title, message) = auditVerdict(audit)
    return resultReport("Security check", listOf("" to "$title. $message") + audit.findings.map { it.name to "${it.status}. ${it.detail}" })
}
