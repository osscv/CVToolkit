package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

private class DiffResult(val rows: List<DiffRow>) {
    val changes = rows.filter { it.kind != DiffKind.SAME }
    val added = rows.count { it.kind == DiffKind.ADDED }
    val removed = changes.size - added
    val same = rows.size - changes.size
}

@Composable
fun TextDiffScreen(navController: NavController) {
    val focus = LocalFocusManager.current
    var original by rememberTextInput()
    var modified by rememberTextInput()
    var ignoreCase by rememberSaveable { mutableStateOf(false) }
    var ignoreSpaces by rememberSaveable { mutableStateOf(false) }
    var onlyChanges by rememberSaveable { mutableStateOf(false) }
    var comparison by remember { mutableStateOf<DiffResult?>(null) }
    val run = rememberToolRun()

    // Any change to the input makes the shown comparison wrong, so it goes away.
    LaunchedEffect(original, modified, ignoreCase, ignoreSpaces) {
        run.stop()
        comparison = null
    }

    fun compare() {
        focus.clearFocus()
        run.start {
            val old = linesOf(original)
            val new = linesOf(modified)
            comparison = withContext(Dispatchers.Default) {
                DiffResult(diffLines(old, new, ignoreCase, ignoreSpaces) { ensureActive() })
            }
        }
    }

    ListPage(
        stringResource(R.string.text_diff_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(comparison?.changes?.isNotEmpty() == true) {
                resultReport("Text diff", listOf("" to comparison?.rows.orEmpty().joinToString("\n") { "${it.kind.sign} ${it.text}" }))
            }
        },
    ) {
        section("input") {
            SectionCard {
                PasteField(original, { original = it }, "Original", "Type or paste the first text", mono = true, maxLines = 6)
                PasteField(modified, { modified = it }, "Modified", "Type or paste the second text", mono = true, maxLines = 6)
                Column {
                    SwitchRow("Ignore case", ignoreCase, { ignoreCase = it })
                    SwitchRow("Ignore spaces", ignoreSpaces, { ignoreSpaces = it })
                }
                RunButton("Compare", run.isRunning, onRun = ::compare, onStop = { run.stop() })
            }
        }
        val result = comparison ?: return@ListPage
        if (result.changes.isEmpty()) {
            section("same") {
                SectionCard {
                    EmptyState(
                        Icons.Filled.Check,
                        "No differences",
                        message = if (result.same == 0) "Both texts are empty." else "All ${countOf(result.same, "line")} match.",
                    )
                }
            }
            return@ListPage
        }
        section("counts") {
            StatGrid(
                listOf(Stat("Removed", number(result.removed)), Stat("Added", number(result.added)), Stat("Same", number(result.same))),
                columns = 3,
            )
        }
        cardRows("line", (if (onlyChanges) result.changes else result.rows).withIndex().toList(), { it.index }, header = {
            PillTabs(listOf(false, true), onlyChanges, { onlyChanges = it }) { if (it) "Only changes" else "All lines" }
        }) { (_, row) -> DiffLine(row) }
    }
}

private fun number(value: Int) = String.format(Locale.US, "%,d", value)

internal fun linesOf(text: String): List<String> = if (text.isEmpty()) emptyList() else text.lines()

private val DiffKind.sign: String
    get() = when (this) {
        DiffKind.SAME -> " "
        DiffKind.REMOVED -> "-"
        DiffKind.ADDED -> "+"
    }

@Composable
private fun DiffLine(row: DiffRow) {
    val tone = when (row.kind) {
        DiffKind.SAME -> Color.Transparent
        DiffKind.REMOVED -> extendedColors.danger
        DiffKind.ADDED -> extendedColors.success
    }
    val spoken = when (row.kind) {
        DiffKind.SAME -> "Same"
        DiffKind.REMOVED -> "Removed"
        DiffKind.ADDED -> "Added"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (row.kind == DiffKind.SAME) Color.Transparent else tone.copy(alpha = 0.12f))
            .padding(end = 16.dp, top = 3.dp, bottom = 3.dp)
            .clearAndSetSemantics { contentDescription = "$spoken, line ${row.newLine ?: row.oldLine}: ${row.text}" },
    ) {
        Text(
            "${row.newLine ?: row.oldLine}",
            Modifier.width(52.dp),
            style = MonoText.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
        Text(row.kind.sign, Modifier.width(24.dp), style = MonoText.Body, color = tone, textAlign = TextAlign.Center)
        Text(row.text, Modifier.weight(1f), style = MonoText.Body)
    }
}
