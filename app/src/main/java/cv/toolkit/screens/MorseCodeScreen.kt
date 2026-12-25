package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CodecException
import cv.toolkit.data.MorseResult
import cv.toolkit.data.morseTable
import cv.toolkit.data.morseToText
import cv.toolkit.data.textToMorse
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.SwitchRow

private fun String.typographic(on: Boolean) = if (on) replace('.', '·').replace('-', '−') else this

@Composable
fun MorseCodeScreen(navController: NavController) {
    var roundDots by rememberSaveable { mutableStateOf(false) }

    CodecScreen(
        title = stringResource(R.string.morse_code_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else "Morse code" },
        placeholder = { if (it == CodecDirection.ENCODE) "SOS help" else "... --- ... / .... . .-.. .--." },
        settings = listOf(roundDots),
        convert = { text, direction ->
            if (direction == CodecDirection.ENCODE) {
                textToMorse(text).toOutput("has no Morse code", "have no Morse code") { it.typographic(roundDots) }
            } else {
                morseToText(text).toOutput("isn't a Morse letter", "aren't Morse letters") { it }
            }
        },
        tabLabel = { if (it == CodecDirection.ENCODE) "Text to Morse" else "Morse to text" },
        options = { direction ->
            if (direction == CodecDirection.ENCODE) {
                SwitchRow("Round dots", roundDots, { roundDots = it }, subtitle = "Writes · and − in place of . and -")
            } else {
                HintText("Put a space between letters and / between words.")
            }
        },
        extra = { _, _ ->
            DataTable(
                title = "Alphabet",
                columns = listOf("Character", "Morse"),
                rows = morseTable.map { (char, code) -> DataRow(char.toString(), listOf(code.typographic(roundDots))) },
                initialRows = 10,
            )
        },
    )
}

/** Names what couldn't be converted; with nothing left to show it is an error instead of a note. */
private fun MorseResult.toOutput(one: String, many: String, style: (String) -> String): CodecOutput {
    val note = when (skipped.size) {
        0 -> null
        1 -> "“${skipped[0]}” $one, so it was left out."
        else -> "${skipped.take(8).joinToString(" ") { "“$it”" }} $many, so they were left out."
    }
    if (text.isEmpty() && note != null) throw CodecException(note)
    return CodecOutput(style(text), note)
}
