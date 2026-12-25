package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.copyText
import kotlinx.coroutines.launch

private val defaultSampleMarkdown = """
# Markdown Preview

## Features

This editor supports **bold**, *italic*, and `inline code` formatting.

### Links and Lists

Visit [Compose Docs](https://developer.android.com/jetpack/compose) for more info.

- First bullet item
- Second bullet item
- Third bullet item

1. Numbered item one
2. Numbered item two
3. Numbered item three

> This is a blockquote.
> It can span multiple lines.

### Code Block

```
fun main() {
    println("Hello, Markdown!")
}
```

---

That's a horizontal rule above. Enjoy writing Markdown!
""".trimIndent()

@Composable
fun MarkdownPreviewScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val view = remember { EditorView() }
    var field by rememberSaveable(stateSaver = LongTextFieldSaver) { mutableStateOf(TextFieldValue(defaultSampleMarkdown)) }
    // The text that was copied last, or the sample. Anything else would be lost by leaving.
    var kept by rememberTextInput(defaultSampleMarkdown)
    var pane by rememberSaveable { mutableStateOf(MarkdownPane.SPLIT) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val changed = field.text.isNotBlank() && field.text != kept

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun leave() {
        if (changed) leaving = true else navController.popBackStack()
    }

    BackHandler(enabled = changed) { leaving = true }

    ToolScaffold(
        stringResource(R.string.markdown_preview_title),
        ::leave,
        actions = {
            IconButton(
                onClick = {
                    handOver(field.text, ::notify) {
                        context.copyText(it)
                        kept = it
                    }
                },
                enabled = field.text.isNotEmpty(),
            ) { Icon(Icons.Filled.ContentCopy, "Copy Markdown") }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PillTabs(MarkdownPane.entries, pane, { pane = it }) { it.label }
            if (pane != MarkdownPane.PREVIEW) {
                AppCard(Modifier.weight(1f).fillMaxWidth()) {
                    EditorField(field, { field = continued(field, it, lists = true) }, view, "Type or paste Markdown here", Modifier.weight(1f))
                }
            }
            if (pane != MarkdownPane.EDITOR) MarkdownCard(field.text, Modifier.weight(1f).fillMaxWidth())
        }
    }

    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Leave without your text?") },
            text = { Text("This page doesn't keep what you wrote. Copy it first if you still need it.") },
            confirmButton = {
                TextButton(onClick = {
                    leaving = false
                    navController.popBackStack()
                }) { Text("Leave") }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text("Keep writing") } },
        )
    }
}
