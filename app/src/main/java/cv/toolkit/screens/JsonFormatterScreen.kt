package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CodecException
import cv.toolkit.data.JsonDocument
import cv.toolkit.data.JsonOutput
import cv.toolkit.data.JsonTokenType
import cv.toolkit.data.parseJson
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class JsonMode(val label: String) { FORMAT("Format"), MINIFY("Minify"), VALIDATE("Validate") }

private const val SAMPLE_JSON =
    """{"name":"CV Toolkit","version":"1.0","features":["network","utility","device"],"settings":{"theme":"dark","language":"en","notifications":true},"stats":{"tools":64,"screens":66,"languages":18}}"""

// Laying out more text than this at once makes the page stutter; copy and share always give all of it.
private const val MAX_SHOWN = 40_000

@Composable
fun JsonFormatterScreen(navController: NavController) {
    var input by rememberTextInput()
    var mode by rememberSaveable { mutableStateOf(JsonMode.FORMAT) }
    var indent by rememberSaveable { mutableIntStateOf(2) }
    var document by remember { mutableStateOf<JsonDocument?>(null) }
    var output by remember { mutableStateOf<JsonOutput?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(input) {
        if (input.isBlank()) {
            document = null
            problem = null
            return@LaunchedEffect
        }
        try {
            document = withContext(Dispatchers.Default) { parseJson(input) }
            problem = null
        } catch (e: CodecException) {
            document = null
            problem = e.message
        }
    }
    LaunchedEffect(document, mode, indent) {
        val current = document
        output = if (current == null || mode == JsonMode.VALIDATE) null else withContext(Dispatchers.Default) {
            if (mode == JsonMode.MINIFY) current.minify() else current.format(indent)
        }
    }

    ToolPage(stringResource(R.string.json_formatter_title), { navController.popBackStack() }) {
        PillTabs(JsonMode.entries, mode, { mode = it }, label = { it.label })
        SectionCard {
            PasteField(
                value = input,
                onValueChange = { input = it },
                label = "JSON",
                placeholder = "{\"name\": \"value\"}",
                mono = true,
                error = problem,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
            if (mode == JsonMode.FORMAT) {
                ChipSelector(listOf(2, 3, 4), indent, { indent = it }, label = { "$it spaces" })
            }
            if (input.isEmpty()) {
                ActionButton("Try an example", { input = SAMPLE_JSON }, Modifier.fillMaxWidth(), tone = ActionTone.SECONDARY)
            }
        }
        document?.let { Validity(it) }
        output?.let { result ->
            JsonOutputCard(result, input.length, onUseAsInput = { input = result.text })
        }
        document?.let { Structure(it) }
    }
}

@Composable
private fun Validity(document: JsonDocument) {
    val repeated = document.duplicateNames
    if (repeated.isEmpty()) {
        VerdictCard(CheckLevel.GOOD, "Valid JSON", summary(document))
    } else {
        VerdictCard(
            CheckLevel.WARNING,
            "Valid, with repeated names",
            "${repeated.take(3).joinToString(", ") { "“$it”" }} ${if (repeated.size == 1) "appears" else "appear"} more than once in the same object. Most programs keep only the last one.",
        )
    }
}

private fun summary(document: JsonDocument): String {
    val stats = document.stats
    val root = when (document.tokens.first().text) {
        "{" -> "An object"
        "[" -> "An array"
        else -> return "A single value."
    }
    // The object or array itself isn't one of its values.
    val values = stats.values - 1
    return "$root with $values ${if (values == 1) "value" else "values"}, ${stats.depth} ${if (stats.depth == 1) "level" else "levels"} deep."
}

@Composable
private fun Structure(document: JsonDocument) {
    val stats = document.stats
    InfoRowsCard(
        "Contents",
        listOf(
            "Objects" to stats.objects,
            "Arrays" to stats.arrays,
            "Names" to stats.names,
            "Strings" to stats.strings,
            "Numbers" to stats.numbers,
            "True or false" to stats.booleans,
            "Null" to stats.nulls,
        ).map { (label, count) -> label to formatNumber(count.toDouble(), 0) },
    )
}

@Composable
private fun JsonOutputCard(output: JsonOutput, inputLength: Int, onUseAsInput: () -> Unit) {
    val colors = jsonColors()
    val shown = remember(output, colors) { highlight(output, colors) }
    val total = output.text.length
    SectionCard(
        title = "Result",
        trailing = {
            IconButton(onClick = onUseAsInput) { Icon(Icons.Filled.SwapVert, "Use as input", Modifier.size(20.dp)) }
            CopyButton(output.text)
            ShareResultAction(true, iconSize = 20.dp) { output.text }
        },
    ) {
        SelectionContainer {
            Text(
                shown,
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                style = MonoText.Body,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        val sizes = "${formatNumber(inputLength.toDouble(), 0)} characters in, ${formatNumber(total.toDouble(), 0)} out"
        HintText(if (total > MAX_SHOWN) "$sizes. The first ${MAX_SHOWN / 1000},000 are shown; copy and share give all of it." else sizes)
    }
}

@Composable
private fun jsonColors(): Map<JsonTokenType, Color> = mapOf(
    JsonTokenType.NAME to MaterialTheme.colorScheme.primary,
    JsonTokenType.STRING to extendedColors.success,
    JsonTokenType.NUMBER to extendedColors.info,
    JsonTokenType.BOOLEAN to extendedColors.warning,
    JsonTokenType.NULL to MaterialTheme.colorScheme.onSurfaceVariant,
)

private fun highlight(output: JsonOutput, colors: Map<JsonTokenType, Color>): AnnotatedString = buildAnnotatedString {
    append(output.text.take(MAX_SHOWN))
    output.spans.asSequence().takeWhile { it.end <= MAX_SHOWN }.forEach { span ->
        colors[span.type]?.let { addStyle(SpanStyle(color = it), span.start, span.end) }
    }
}
