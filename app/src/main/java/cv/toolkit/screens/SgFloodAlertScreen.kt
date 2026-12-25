package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.FloodAlert
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.readFloods
import cv.toolkit.data.severityConcern
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.MapPreview
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

@Composable
fun SgFloodAlertScreen(navController: NavController) {
    val title = stringResource(R.string.sg_flood_alert_title)
    val loader = rememberLiveLoader { refresh -> readFloods(singaporeLive("weather/flood-alerts", API_KEY, refresh)) }
    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "PUB, Singapore's National Water Agency, via data.gov.sg",
        actions = {
            loader.data?.let { floods ->
                ShareReport(title, dateAndTime(floods.time)) {
                    if (floods.active.isEmpty()) listOf("No flood alerts in Singapore") else floods.active.map(::alertLine)
                }
            }
        },
    ) { floods ->
        val checked = singaporeTime(floods.time)
        if (floods.active.isEmpty()) {
            item(key = "clear") {
                EmptyState(
                    Icons.Filled.CheckCircle,
                    "No flood alerts",
                    message = listOfNotNull("Nothing is reported anywhere in Singapore.", checked?.let { "Checked at $it." }).joinToString(" "),
                )
            }
            return@DataPage
        }
        item(key = "count") {
            HeroStat(if (floods.active.size == 1) "Flood alert now" else "Flood alerts now", "${floods.active.size}", period = checked) {
                Text("Stay away from the places below and do not drive or walk through flood water.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(floods.active.size) { AlertCard(floods.active[it]) }
    }
}

private fun alertLine(alert: FloodAlert): String =
    listOfNotNull(alert.headline, alert.area, alert.severity, dateAndTime(alert.issued)).joinToString(" · ")

@Composable
private fun AlertCard(alert: FloodAlert) {
    SectionCard(title = alert.area ?: alert.headline, trailing = alert.severity?.let { severity ->
        {
            Spacer(Modifier.width(8.dp))
            StatusBadge(severity, severityConcern(severity).tone)
        }
    }) {
        if (alert.area != null) Text(alert.headline, style = MaterialTheme.typography.bodyMedium)
        alert.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        alert.place?.let { MapPreview(it.latitude, it.longitude, Modifier.clip(MaterialTheme.shapes.medium), zoom = 14) }
        alert.instruction?.let {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("What to do", style = MaterialTheme.typography.titleSmall)
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column {
            val facts = listOfNotNull(
                dateAndTime(alert.issued)?.let { "Issued" to it },
                alert.urgency?.let { "Urgency" to it },
                alert.certainty?.let { "Certainty" to it },
                alert.sender?.let { "Sent by" to it },
            )
            facts.forEachIndexed { i, (label, value) ->
                if (i > 0) RowDivider()
                InfoRow(label, value)
            }
        }
    }
}
