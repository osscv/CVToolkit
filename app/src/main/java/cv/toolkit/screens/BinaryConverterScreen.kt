package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.baseToText
import cv.toolkit.data.textToBase
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SwitchRow

private val baseNames = linkedMapOf(
    2 to "Binary", 3 to "Ternary", 4 to "Quaternary", 5 to "Quinary", 6 to "Senary", 7 to "Septenary", 8 to "Octal",
    9 to "Nonary", 10 to "Decimal", 11 to "Undecimal", 12 to "Duodecimal", 13 to "Tridecimal", 14 to "Tetradecimal",
    15 to "Pentadecimal", 16 to "Hexadecimal", 17 to "Heptadecimal", 18 to "Octodecimal", 19 to "Enneadecimal",
    20 to "Vigesimal", 24 to "Tetravigesimal", 26 to "Hexavigesimal", 32 to "Duotrigesimal", 36 to "Hexatrigesimal",
)
private val commonBases = listOf(2, 8, 10, 16)

private fun baseName(radix: Int) = "${baseNames[radix]} (base $radix)"

@Composable
fun BinaryConverterScreen(navController: NavController) {
    var radix by rememberSaveable { mutableIntStateOf(2) }
    var spaced by rememberSaveable { mutableStateOf(true) }

    CodecScreen(
        title = stringResource(R.string.binary_converter_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else baseName(radix) },
        placeholder = { if (it == CodecDirection.ENCODE) "Hi" else textToBase("Hi", radix) },
        settings = listOf(radix, spaced),
        convert = { text, direction ->
            CodecOutput(if (direction == CodecDirection.ENCODE) textToBase(text, radix, spaced) else baseToText(text, radix))
        },
        tabLabel = { if (it == CodecDirection.ENCODE) "From text" else "To text" },
        options = { direction ->
            ChipSelector(commonBases, radix, { radix = it }, label = { baseNames.getValue(it) })
            SelectField(
                label = "Any base from 2 to 36",
                options = baseNames.keys.toList(),
                selected = radix,
                onSelect = { radix = it },
                optionLabel = ::baseName,
            )
            if (direction == CodecDirection.ENCODE) {
                SwitchRow("Space between bytes", spaced, { spaced = it })
            } else {
                HintText("Numbers may be separated by spaces or commas, or run together with ${textToBase("A", radix).length} digits each.")
            }
        },
        extra = { _, _ ->
            DataTable(
                title = "The letter A",
                columns = listOf("Base", "Value"),
                rows = (commonBases + listOf(32, 36)).map { DataRow(baseName(it), listOf(textToBase("A", it))) },
            )
        },
    )
}
