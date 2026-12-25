package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The size of the edited text is the reader's choice, so it is the one place that sets its own. */
private enum class EditorTextSize(val label: String, val style: TextStyle) {
    SMALL("small", MonoText.Label),
    MEDIUM("medium", MonoText.Body.copy(fontSize = 14.sp, lineHeight = 21.sp)),
    LARGE("large", MonoText.Body.copy(fontSize = 18.sp, lineHeight = 27.sp)),
}

@Composable
fun TextEditorScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val document = rememberTextDocument("text")
    val files = rememberDocumentFiles(document, snackbar, "text/plain", "untitled.txt") { navController.popBackStack() }
    val view = remember(document.openings) { EditorView() }
    val search = document.search
    var wrap by rememberSaveable { mutableStateOf(true) }
    var size by rememberSaveable { mutableStateOf(EditorTextSize.MEDIUM) }
    var pickingLine by rememberSaveable { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    BackHandler(enabled = search.open || document.modified) {
        if (search.open) {
            search.open = false
        } else {
            files.leave()
        }
    }

    ToolScaffold(
        stringResource(R.string.text_editor_title),
        files.leave,
        actions = {
            EditorActions(files, document) { close ->
                DropdownMenuItem(
                    text = { Text("Insert date and time") },
                    onClick = {
                        close()
                        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                        document.edit(document.value.withInserted(now), single = true)
                    },
                )
                DropdownMenuItem(
                    text = { Text("Go to line") },
                    onClick = {
                        close()
                        pickingLine = true
                    },
                )
                DropdownMenuItem(
                    text = { Text("Share text") },
                    enabled = document.text.isNotEmpty(),
                    onClick = {
                        close()
                        handOver(document.text, ::notify) { context.shareText(it) }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (search.open) FindCard(document, view, ::notify) else DocumentLine(document)
            AppCard(Modifier.weight(1f).fillMaxWidth()) {
                EditorField(
                    value = document.value,
                    onValueChange = { document.edit(continued(document.value, it)) },
                    view = view,
                    placeholder = "Start typing, or open a file from the menu",
                    modifier = Modifier.weight(1f),
                    style = size.style,
                    wrap = wrap,
                    lineNumbers = true,
                    matches = search.matches.takeIf { search.open },
                )
                if (!search.open) {
                    RowDivider(Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        EditorBasics(document)
                        EditorTool(
                            Icons.AutoMirrored.Filled.WrapText,
                            if (wrap) "Turn line wrap off" else "Turn line wrap on",
                            { wrap = !wrap },
                            tint = if (wrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EditorTool(Icons.Filled.FormatSize, "Text size: ${size.label}", {
                            size = EditorTextSize.entries[(size.ordinal + 1) % EditorTextSize.entries.size]
                        })
                    }
                    EditorCounts(document, view, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        }
    }

    if (pickingLine) {
        LineDialog(lineStarts(document.text), { pickingLine = false }) { start ->
            document.select(TextRange(start))
            view.reveal(start)
        }
    }
}

@Composable
private fun LineDialog(starts: IntArray, onDismiss: () -> Unit, onPick: (start: Int) -> Unit) {
    var line by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }

    fun go() {
        val index = (line.toIntOrNull() ?: 0) - 1
        wrong = index !in starts.indices
        if (wrong) return
        onDismiss()
        onPick(starts[index])
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to line") },
        text = {
            AppTextField(
                value = line,
                onValueChange = { typed ->
                    line = typed.filter { it.isDigit() }
                    wrong = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Line number") },
                supportingText = { Text("From 1 to ${starts.size}") },
                isError = wrong,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = ::go) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
