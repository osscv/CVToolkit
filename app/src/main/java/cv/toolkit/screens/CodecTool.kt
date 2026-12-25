package cv.toolkit.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import cv.toolkit.data.CodecException
import cv.toolkit.data.codePoints
import cv.toolkit.ui.components.OutputCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class CodecDirection { ENCODE, DECODE }

/** Output of a conversion. [note] goes under the result, e.g. what had to be left out. */
data class CodecOutput(val text: String, val note: String? = null)

private sealed interface CodecState {
    data object Empty : CodecState
    data class Done(val output: CodecOutput) : CodecState
    data class Failed(val message: String) : CodecState
}

/**
 * The page every text encoder shares: Encode/Decode tabs, one input, the result as you type.
 * [settings] are the values [convert] depends on besides the text; a change runs it again.
 */
@Composable
fun CodecScreen(
    title: String,
    onBack: () -> Unit,
    inputLabel: (CodecDirection) -> String,
    placeholder: (CodecDirection) -> String,
    settings: List<Any?>,
    convert: (String, CodecDirection) -> CodecOutput,
    tabLabel: (CodecDirection) -> String = { if (it == CodecDirection.ENCODE) "Encode" else "Decode" },
    monoInput: (CodecDirection) -> Boolean = { it == CodecDirection.DECODE },
    monoOutput: (CodecDirection) -> Boolean = { it == CodecDirection.ENCODE },
    options: (@Composable ColumnScope.(CodecDirection) -> Unit)? = null,
    extra: @Composable ColumnScope.(direction: CodecDirection, input: String) -> Unit = { _, _ -> },
) {
    var direction by rememberSaveable { mutableStateOf(CodecDirection.ENCODE) }
    var input by rememberTextInput()
    var state by remember { mutableStateOf<CodecState>(CodecState.Empty) }

    LaunchedEffect(input, direction, settings) {
        state = if (input.isEmpty()) {
            CodecState.Empty
        } else {
            withContext(Dispatchers.Default) {
                try {
                    CodecState.Done(convert(input, direction))
                } catch (e: CodecException) {
                    CodecState.Failed(e.message)
                }
            }
        }
    }

    ToolPage(title, onBack) {
        PillTabs(CodecDirection.entries, direction, { direction = it }, label = tabLabel)
        SectionCard {
            PasteField(
                value = input,
                onValueChange = { input = it },
                label = inputLabel(direction),
                placeholder = placeholder(direction),
                mono = monoInput(direction),
                error = (state as? CodecState.Failed)?.message,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = direction == CodecDirection.ENCODE,
                ),
            )
            options?.invoke(this, direction)
        }
        (state as? CodecState.Done)?.output?.takeIf { it.text.isNotEmpty() }?.let { output ->
            OutputCard(
                text = output.text,
                mono = monoOutput(direction),
                actions = {
                    IconButton(
                        onClick = {
                            input = output.text
                            direction = if (direction == CodecDirection.ENCODE) CodecDirection.DECODE else CodecDirection.ENCODE
                        },
                    ) {
                        Icon(Icons.Filled.SwapVert, "Use as input", Modifier.size(20.dp))
                    }
                },
                footer = { HintText(output.note ?: lengthNote(input, output.text)) },
            )
        }
        extra(direction, input)
    }
}

private fun lengthNote(input: String, output: String): String {
    fun count(text: String) = codePoints(text).size.let { "%,d ${if (it == 1) "character" else "characters"}".format(Locale.getDefault(), it) }
    return "${count(input)} in, ${count(output)} out"
}
