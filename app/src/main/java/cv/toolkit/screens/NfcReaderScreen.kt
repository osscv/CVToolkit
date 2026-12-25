package cv.toolkit.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.ScannedTag
import cv.toolkit.device.TagRecord
import cv.toolkit.device.readOrNull
import cv.toolkit.device.readTag
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel

@Composable
fun NfcReaderScreen(navController: NavController) {
    val context = LocalContext.current
    val adapter = remember { readOrNull { (context.getSystemService(Context.NFC_SERVICE) as? NfcManager)?.defaultAdapter } }
    val tags = remember { mutableStateListOf<ScannedTag>() }
    var isOn by remember { mutableStateOf(readOrNull { adapter?.isEnabled } == true) }
    var isReading by rememberSaveable { mutableStateOf(true) }

    if (adapter != null) {
        WhileVisible(adapter) { watchNfcState(context) { isOn = readOrNull { adapter.isEnabled } == true } }
        val activity = context.findActivity()
        if (isOn && isReading && activity != null) WhileVisible(adapter, activity) { readTags(adapter, activity) { tags.add(0, it) } }
    }

    ListPage(
        title = stringResource(R.string.nfc_reader_title),
        onBack = { navController.popBackStack() },
        actions = {
            if (tags.isNotEmpty()) {
                IconButton(onClick = tags::clear) { Icon(Icons.Filled.DeleteSweep, "Clear tags") }
                ShareResultAction(true) { tags.joinToString("\n\n", transform = ::tagReport) }
            }
        },
    ) {
        when {
            adapter == null -> section("none") { EmptyState(Icons.Filled.Nfc, "No NFC", message = "This device can't read NFC tags.") }
            !isOn -> section("off") {
                EmptyState(Icons.Filled.Nfc, "NFC is off", message = "Turn it on in the settings to read tags.") {
                    ActionButton("Open NFC settings", { context.openSettingsPage(Settings.ACTION_NFC_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS) }, tone = ActionTone.SECONDARY)
                }
            }
            else -> section("read") {
                SectionCard {
                    if (isReading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Hold a tag against the back of the phone.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Text("Reads what is on NFC tags, cards and stickers.", style = MaterialTheme.typography.bodyMedium)
                    }
                    RunButton("Start reading", isReading, onRun = { isReading = true }, onStop = { isReading = false }, icon = Icons.Filled.Nfc)
                }
            }
        }
        tags.forEachIndexed { index, tag -> section("tag-${tags.size - index}") { TagCard(tag) } }
    }
}

/** Calls [onChange] now and whenever NFC is turned on or off. */
private suspend fun watchNfcState(context: Context, onChange: () -> Unit) {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = onChange()
    }
    onChange()
    // The sender is Android's NFC service, which counts as another app.
    ContextCompat.registerReceiver(context, receiver, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
    try {
        awaitCancellation()
    } finally {
        context.unregisterReceiver(receiver)
    }
}

private const val ALL_TAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
    NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NFC_BARCODE

/** Tags arrive on a thread of the NFC service and are handed over to the caller's. */
private suspend fun readTags(adapter: NfcAdapter, activity: Activity, onTag: (ScannedTag) -> Unit) {
    val found = Channel<ScannedTag>(Channel.UNLIMITED)
    val options = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250) }
    try {
        readOrNull { adapter.enableReaderMode(activity, { tag -> found.trySend(readTag(tag)) }, ALL_TAGS, options) }
        for (tag in found) onTag(tag)
    } finally {
        readOrNull { adapter.disableReaderMode(activity) }
    }
}

@Composable
private fun TagCard(tag: ScannedTag) {
    SectionCard(title = tag.kind, trailing = { CopyButton(tagReport(tag), description = "Copy tag") }) {
        InfoRows(tagRows(tag))
        tag.records.forEach { record ->
            RowDivider()
            RecordRow(record)
        }
        if (tag.records.isEmpty()) HintText("The tag holds no readable records.")
    }
}

@Composable
private fun RecordRow(record: TagRecord) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(record.title, style = MaterialTheme.typography.titleSmall)
            SelectionContainer { Text(record.content, style = MaterialTheme.typography.bodyMedium) }
            val details = record.details.mapNotNull { it.second }.joinToString(" · ")
            if (details.isNotEmpty()) HintText(details)
        }
        if (record.link != null) {
            IconButton(onClick = { context.openTagLink(record.link) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open", Modifier.size(20.dp)) }
        }
    }
}

private fun Context.openTagLink(link: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    } catch (_: RuntimeException) {
        // No app for it, or an address Android doesn't let apps open.
        Toast.makeText(this, "No app can open this address", Toast.LENGTH_SHORT).show()
    }
}

private fun tagRows(tag: ScannedTag): List<Pair<String, String?>> =
    listOf("Tag ID" to tag.id, "Read" to dayTimeText(tag.time), "Technologies" to tag.technologies.joinToString(", ")) + tag.facts

private fun tagReport(tag: ScannedTag): String = resultReport(
    tag.kind,
    tagRows(tag).filter { it.first != "Read" } + tag.records.map { it.title to it.content },
    time = tag.time,
)
