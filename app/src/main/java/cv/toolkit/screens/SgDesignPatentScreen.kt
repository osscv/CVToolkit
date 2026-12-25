package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DesignServices
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import cv.toolkit.R
import cv.toolkit.data.IpApplication
import cv.toolkit.data.readIpApplications
import cv.toolkit.data.singaporeLive
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import java.util.Locale

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"
private const val DAY_MILLIS = 86_400_000L

/** The office stopped adding applications to these feeds; [lastDay] is the last one with any. */
private enum class Right(val label: String, val path: String, val one: String, val lastDay: Long) {
    DESIGNS("Designs", "designs", "design application", epochDay(Ymd(2020, 9, 2))),
    PATENTS("Patents", "patents", "patent application", epochDay(Ymd(2020, 9, 1))),
}

private fun isoDay(day: Long): String = dateOf(day).let { String.format(Locale.US, "%04d-%02d-%02d", it.year, it.month, it.day) }

private fun countText(count: Int, right: Right) = "$count ${right.one}${if (count == 1) "" else "s"}"

@Composable
fun SgDesignPatentScreen(navController: NavController) {
    val title = stringResource(R.string.sg_design_patent_title)
    var right by rememberSaveable { mutableStateOf(Right.DESIGNS) }
    var day by rememberSaveable { mutableLongStateOf(right.lastDay) }
    val loader = rememberLoader(right, day) { refresh ->
        val url = "https://api.data.gov.sg/v1/technology/ipos/${right.path}?lodgement_date=${isoDay(day)}"
        readIpApplications(singaporeLive(url, API_KEY, refresh))
    }
    var opened by remember(right, day) { mutableStateOf<IpApplication?>(null) }

    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Intellectual Property Office of Singapore, via data.gov.sg",
        actions = {
            loader.data?.takeIf { it.list.isNotEmpty() }?.let { found ->
                ShareReport("$title, ${right.label.lowercase()}", "Lodged on ${dateText(day)}") {
                    found.list.map { listOfNotNull(it.title, it.applicants.joinToString().ifEmpty { null }, it.number, it.status).joinToString(" · ") }
                }
            }
        },
        filters = {
            PillTabs(
                Right.entries, right,
                { chosen ->
                    if (day == right.lastDay) day = chosen.lastDay
                    right = chosen
                },
                Modifier.fillMaxWidth(),
            ) { it.label }
            DayStepper(day) { day = it }
        },
    ) { found ->
        if (found.list.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    Icons.Filled.EventBusy,
                    "No ${right.label.lowercase()} lodged that day",
                    message = if (day > right.lastDay) "This feed ends on ${dateText(right.lastDay)}. Later applications are on the office's own site, IPOS Digital Hub."
                    else "Try another day. Few applications are lodged at weekends.",
                    action = if (day <= right.lastDay) null else {
                        { ActionButton("Go to last day", { day = right.lastDay }, tone = ActionTone.SECONDARY) }
                    },
                )
            }
            return@DataPage
        }
        item(key = "list") {
            LongList(
                title = countText(found.count, right),
                items = found.list,
                hint = "Search titles, applicants or numbers",
                matches = { item, words -> (listOfNotNull(item.title, item.number) + item.applicants).any { it.contains(words, ignoreCase = true) } },
            ) { application -> ApplicationRow(application, pictures = right == Right.DESIGNS) { opened = application } }
        }
        item(key = "note") { InfoNote("The office added applications to this feed until ${dateText(right.lastDay)}. Newer ones are on its own site, IPOS Digital Hub.") }
    }

    opened?.let { ApplicationSheet(it) { opened = null } }
}

/** One day back, the calendar, one day on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayStepper(day: Long, onChange: (Long) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(day - 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Day before") }
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = "Choose a date", role = Role.Button) { picking = true }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Lodged on", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(dateText(day, "EEE, d MMM yyyy"), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            }
            IconButton(onClick = { onChange(day + 1) }, enabled = day < epochDayToday()) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Day after") }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * DAY_MILLIS)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Math.floorDiv(it, DAY_MILLIS)) }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun statusTone(status: String): Color = when {
    status.startsWith("Registered", ignoreCase = true) || status.startsWith("Approved", ignoreCase = true) ||
        status.contains("in force", ignoreCase = true) -> extendedColors.success
    status.startsWith("Pending", ignoreCase = true) -> extendedColors.warning
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** "Pending (Not Published)" → "Pending"; the sheet shows it in full. */
private fun shortStatus(status: String) = status.substringBefore(" (")

@Composable
private fun ApplicationRow(application: IpApplication, pictures: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pictures) {
            Box(
                Modifier.size(52.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                // Seen while the drawing loads, and for designs registered abroad, which come without one.
                Icon(Icons.Filled.DesignServices, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                AsyncImage(application.image, null, Modifier.size(52.dp), contentScale = ContentScale.Crop)
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(application.title ?: application.number, style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(application.applicants.firstOrNull(), application.number.takeIf { application.title != null }).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        application.status?.let {
            Spacer(Modifier.width(8.dp))
            StatusBadge(shortStatus(it), statusTone(it))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApplicationSheet(application: IpApplication, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(application.title ?: "Application ${application.number}", style = MaterialTheme.typography.titleLarge)
            application.image?.let {
                AsyncImage(
                    it, "Drawing of the design",
                    // Drawings are black on white, so the paper stays white in the dark theme.
                    Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(MaterialTheme.shapes.medium).background(Color.White),
                    contentScale = ContentScale.Fit,
                )
            }
            val facts = listOfNotNull(
                "Application" to application.number,
                application.status?.let { "Status" to it },
                application.applicants.joinToString("\n").ifEmpty { null }?.let { "Applicant" to it },
                application.filed?.let { "Filed" to it },
                application.classes?.let { "Class" to it },
                application.approved?.let { "Approved" to it },
                application.expires?.let { "Expires" to it },
            )
            Column {
                facts.forEachIndexed { i, (label, value) ->
                    if (i > 0) RowDivider()
                    InfoRow(label, value)
                }
            }
            application.novelty?.let {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Statement of novelty", style = MaterialTheme.typography.titleSmall)
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
