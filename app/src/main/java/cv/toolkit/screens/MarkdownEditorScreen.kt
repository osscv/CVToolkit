package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.components.shareText
import kotlinx.coroutines.launch

private val sampleTable = """
| Header 1 | Header 2 | Header 3 |
| -------- | -------- | -------- |
| Cell 1   | Cell 2   | Cell 3   |
| Cell 4   | Cell 5   | Cell 6   |
""".trim()

@Composable
fun MarkdownEditorScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val document = rememberTextDocument("markdown")
    val files = rememberDocumentFiles(document, snackbar, "text/markdown", "document.md") { navController.popBackStack() }
    val view = remember(document.openings) { EditorView() }
    val search = document.search
    var pane by rememberSaveable { mutableStateOf(MarkdownPane.EDITOR) }
    val title = fileStem(document.name ?: "document.md")

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { target ->
        if (target != null) {
            val source = document.text
            document.export(context, target, { markdownPage(source, title) }) { problem -> notify(problem ?: "Exported") }
        }
    }

    BackHandler(enabled = search.open || document.modified) {
        if (search.open) {
            search.open = false
        } else {
            files.leave()
        }
    }

    ToolScaffold(
        stringResource(R.string.markdown_editor_title),
        files.leave,
        actions = {
            EditorActions(files, document) { close ->
                val filled = document.text.isNotBlank()
                DropdownMenuItem(
                    text = { Text("Export as HTML") },
                    enabled = filled,
                    onClick = {
                        close()
                        exporter.launch("$title.html")
                    },
                )
                DropdownMenuItem(
                    text = { Text("Copy as HTML") },
                    enabled = filled,
                    onClick = {
                        close()
                        handOver(document.text, ::notify) { source -> handOver(markdownHtml(source), ::notify) { context.copyText(it) } }
                    },
                )
                DropdownMenuItem(
                    text = { Text("Share text") },
                    enabled = filled,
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
            if (search.open) {
                FindCard(document, view, ::notify)
            } else {
                DocumentLine(document)
                PillTabs(MarkdownPane.entries, pane, { pane = it }) { it.label }
            }
            if (pane != MarkdownPane.PREVIEW) {
                AppCard(Modifier.weight(1f).fillMaxWidth()) {
                    EditorField(
                        value = document.value,
                        onValueChange = { document.edit(continued(document.value, it, lists = true)) },
                        view = view,
                        placeholder = "Start writing, or open a file from the menu",
                        modifier = Modifier.weight(1f),
                        matches = search.matches.takeIf { search.open },
                    )
                    if (!search.open) {
                        RowDivider(Modifier.padding(horizontal = 16.dp))
                        FormatTools(document)
                        EditorCounts(document, view, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                    }
                }
            }
            if (pane != MarkdownPane.EDITOR && !search.open) MarkdownCard(document.text, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun FormatTools(document: TextDocument) {
    var choosingLevel by remember { mutableStateOf(false) }

    fun change(edit: TextFieldValue.() -> TextFieldValue) = document.edit(document.value.edit(), single = true)

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
        EditorBasics(document)
        EditorTool(Icons.Filled.FormatBold, "Bold", { change { withMark("**") } })
        EditorTool(Icons.Filled.FormatItalic, "Italic", { change { withMark("*") } })
        EditorTool(Icons.Filled.StrikethroughS, "Strikethrough", { change { withMark("~~") } })
        Column {
            EditorTool(Icons.Filled.Title, "Heading", { choosingLevel = true })
            DropdownMenu(expanded = choosingLevel, onDismissRequest = { choosingLevel = false }) {
                for (level in 1..3) {
                    DropdownMenuItem(
                        text = { Text("Heading $level") },
                        onClick = {
                            choosingLevel = false
                            change { withHeading(level) }
                        },
                    )
                }
            }
        }
        EditorTool(Icons.AutoMirrored.Filled.FormatListBulleted, "Bullet list", { change { withLineMark(LineMark.BULLET) } })
        EditorTool(Icons.Filled.FormatListNumbered, "Numbered list", { change { withLineMark(LineMark.NUMBER) } })
        EditorTool(Icons.Filled.FormatQuote, "Quote", { change { withLineMark(LineMark.QUOTE) } })
        EditorTool(Icons.Filled.Link, "Link", { change { withAddress(picture = false) } })
        EditorTool(Icons.Filled.Image, "Picture", { change { withAddress(picture = true) } })
        EditorTool(Icons.Filled.Code, "Code", { change { withMark("`") } })
        EditorTool(Icons.Filled.DataObject, "Code block", { change { withCodeBlock() } })
        EditorTool(Icons.Filled.TableChart, "Table", { change { withBlock(sampleTable) } })
        EditorTool(Icons.Filled.HorizontalRule, "Divider line", { change { withBlock("---") } })
    }
}
