package cv.toolkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cv.toolkit.data.UpdateChecker
import cv.toolkit.data.UpdateInfo

@Composable
fun UpdateDialog(updateInfo: UpdateInfo, onDismiss: () -> Unit, onUpdate: () -> Unit) {
    val context = LocalContext.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = { if (!updateInfo.mandatory) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(updateInfo.title.ifBlank { "Update available" }, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOf("Version ${updateInfo.version}", updateInfo.fileSize).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = quiet,
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                if (updateInfo.description.isNotBlank()) Text(updateInfo.description, style = MaterialTheme.typography.bodyMedium)
                if (updateInfo.changelog.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("What's new", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        updateInfo.changelog.forEach { item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("•", style = MaterialTheme.typography.bodyMedium)
                                Text(item, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Column {
                    Text(
                        "If Android reports a conflict with the installed version, uninstall this app first, then open the downloaded file again. Uninstalling removes your saved history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = quiet,
                    )
                    TextButton(onClick = { UpdateChecker.openAppDetailsSettings(context) }, Modifier.padding(top = 2.dp)) { Text("Open app info") }
                }
            }
        },
        confirmButton = { Button(onClick = onUpdate) { Text("Download") } },
        dismissButton = if (updateInfo.mandatory) null else {
            { TextButton(onClick = onDismiss) { Text("Later") } }
        },
    )
}
