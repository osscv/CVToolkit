package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.codeInBase
import cv.toolkit.data.codePoints
import cv.toolkit.data.codesToText
import cv.toolkit.data.symbolOrName
import cv.toolkit.data.textToCodes
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.PillTabs

private enum class CodeFormat(val label: String, val radix: Int) {
    DECIMAL("Decimal", 10),
    BINARY("Binary", 2),
    OCTAL("Octal", 8),
    HEX("Hex", 16),
}

// Binary is too wide for a column of its own; it goes under the character.
private val tableFormats = listOf(CodeFormat.DECIMAL, CodeFormat.OCTAL, CodeFormat.HEX)

// A table of more rows than this tells nobody anything, and slows typing down.
private const val MAX_TABLE_ROWS = 200

@Composable
fun AsciiConverterScreen(navController: NavController) {
    var format by rememberSaveable { mutableStateOf(CodeFormat.DECIMAL) }

    CodecScreen(
        title = stringResource(R.string.ascii_converter_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else "${format.label} values" },
        placeholder = { if (it == CodecDirection.ENCODE) "Hello" else textToCodes("Hello", format.radix) },
        settings = listOf(format),
        convert = { text, direction ->
            CodecOutput(if (direction == CodecDirection.ENCODE) textToCodes(text, format.radix) else codesToText(text, format.radix))
        },
        tabLabel = { if (it == CodecDirection.ENCODE) "Text to ASCII" else "ASCII to text" },
        options = { direction ->
            PillTabs(CodeFormat.entries, format, { format = it }, label = { it.label })
            if (direction == CodecDirection.DECODE) HintText("Separate the values with spaces or commas.")
        },
        extra = { direction, input ->
            if (direction == CodecDirection.ENCODE && input.isNotEmpty()) {
                CharacterTable(input)
            } else {
                InfoRowsCard(
                    "Common values",
                    listOf("A–Z" to "65–90", "a–z" to "97–122", "0–9" to "48–57", "Space" to "32", "Newline" to "10", "Tab" to "9"),
                )
            }
        },
    )
}

@Composable
private fun CharacterTable(input: String) {
    val rows = remember(input) {
        // Two UTF-16 units per character at most, so this is enough text for the rows shown.
        codePoints(input.take(MAX_TABLE_ROWS * 2)).distinct().take(MAX_TABLE_ROWS)
            .map { code -> DataRow(symbolOrName(code), tableFormats.map { codeInBase(code, it.radix) }, note = codeInBase(code, 2)) }
    }
    DataTable("Characters", listOf("Character") + tableFormats.map { it.label }, rows)
}
