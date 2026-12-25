package cv.toolkit.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A tool that is one scrolling column of cards. Pages with long lists use ToolScaffold and a LazyColumn. */
@Composable
fun ToolPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ToolScaffold(title, onBack, actions = actions) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

// Android refuses to save a page's state above about 500 KB and closes the app instead.
private const val MAX_SAVED_TEXT = 60_000

private val textSaver = Saver<String, String>(save = { if (it.length <= MAX_SAVED_TEXT) it else "" }, restore = { it })

/** Text input that survives leaving the app, unless something huge was pasted. */
@Composable
fun rememberTextInput(initial: String = ""): MutableState<String> =
    rememberSaveable(stateSaver = textSaver) { mutableStateOf(initial) }

fun Context.clipboardText(): String? {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    return clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
}

/** Multi-line input. Empty it offers paste, filled it offers clear, in the same corner. */
@Composable
fun PasteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    minLines: Int = 4,
    maxLines: Int = 10,
    singleLine: Boolean = false,
    error: String? = null,
    hint: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val context = LocalContext.current
    val note = error ?: hint
    AppTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = if (mono) MonoText.Body else LocalTextStyle.current,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        trailingIcon = {
            if (value.isEmpty()) {
                IconButton(onClick = { context.clipboardText()?.let(onValueChange) }) {
                    Icon(Icons.Filled.ContentPaste, "Paste", Modifier.size(20.dp))
                }
            } else {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp))
                }
            }
        },
        supportingText = note?.let { { Text(it) } },
        isError = error != null,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        maxLines = if (singleLine) 1 else maxLines,
    )
}

/** The page's main button; while the work runs the same spot stops it. */
@Composable
fun RunButton(
    text: String,
    running: Boolean,
    onRun: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    ActionButton(
        text = if (running) "Stop" else text,
        onClick = if (running) onStop else onRun,
        modifier = modifier.fillMaxWidth(),
        tone = if (running) ActionTone.DANGER else ActionTone.PRIMARY,
        icon = if (running) Icons.Filled.Stop else icon,
    )
}

/** One run of a tool at a time: starting again replaces the old run, leaving the page stops it. */
class ToolRun(private val scope: CoroutineScope) {
    var isRunning by mutableStateOf(false)
        private set

    /** True once a run has ended, whether it was completed or stopped. */
    var hasFinished by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun start(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        isRunning = true
        job = scope.launch {
            val self = coroutineContext[Job]
            try {
                block()
            } finally {
                // A replaced run must not end the one that took its place.
                if (job === self) {
                    isRunning = false
                    hasFinished = true
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        if (isRunning) hasFinished = true
        isRunning = false
    }
}

@Composable
fun rememberToolRun(): ToolRun {
    val scope = rememberCoroutineScope()
    return remember { ToolRun(scope) }
}

/** Label/value rows with dividers between them. Rows without a value are left out. */
@Composable
fun InfoRows(rows: List<Pair<String, String?>>, modifier: Modifier = Modifier, mono: Boolean = false) {
    Column(modifier) {
        rows.filter { !it.second.isNullOrBlank() }.forEachIndexed { index, (label, value) ->
            if (index > 0) RowDivider()
            InfoRow(label, value.orEmpty(), mono = mono)
        }
    }
}

@Composable
fun InfoRowsCard(title: String, rows: List<Pair<String, String?>>, modifier: Modifier = Modifier, mono: Boolean = false) {
    if (rows.none { !it.second.isNullOrBlank() }) return
    SectionCard(modifier, title = title) { InfoRows(rows, mono = mono) }
}

/** One line of help under a control or a card. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Top bar action that shares a result as plain text. [report] is only built when tapped. */
@Composable
fun ShareResultAction(enabled: Boolean, iconSize: Dp = 24.dp, report: () -> String) {
    val context = LocalContext.current
    IconButton(onClick = { context.shareText(report()) }, enabled = enabled) {
        Icon(Icons.Filled.Share, "Share result", Modifier.size(iconSize))
    }
}

/** A result as plain text: what it is, when it ran, then the rows that have a value. */
fun resultReport(heading: String, rows: List<Pair<String, String?>>, time: Long = System.currentTimeMillis()): String = buildString {
    appendLine(heading)
    appendLine(dayTimeText(time))
    appendLine()
    rows.filter { !it.second.isNullOrBlank() }.forEach { (label, value) -> appendLine(if (label.isEmpty()) value else "$label: $value") }
}.trimEnd()

fun dayText(time: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(time))

fun dayTimeText(time: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(time))

/** Bytes in the units Android settings show: 1 KB = 1,000 bytes. */
fun formatByteSize(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    var size = bytes.toDouble()
    var unit = -1
    while (size >= 999.95 && unit < 4) {
        size /= 1000
        unit++
    }
    return String.format(Locale.getDefault(), if (size < 100) "%.1f %s" else "%.0f %s", size, listOf("KB", "MB", "GB", "TB", "PB")[unit])
}
