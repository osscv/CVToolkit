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
import cv.toolkit.data.caesarShift
import cv.toolkit.data.rot47
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.PillTabs
import kotlin.math.roundToInt

private enum class RotationCipher(val label: String, val hint: String) {
    ROT13("ROT13", "Moves letters by 13 places. Encoding and decoding are the same step."),
    CAESAR("Caesar", "Moves letters by the number of places you choose."),
    ROT47("ROT47", "Like ROT13, but also changes digits and symbols."),
}

private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"

@Composable
fun CaesarCipherScreen(navController: NavController) {
    var cipher by rememberSaveable { mutableStateOf(RotationCipher.ROT13) }
    var shift by rememberSaveable { mutableIntStateOf(3) }

    fun rotate(text: String, direction: CodecDirection): String = when (cipher) {
        RotationCipher.ROT13 -> caesarShift(text, 13)
        RotationCipher.CAESAR -> caesarShift(text, if (direction == CodecDirection.ENCODE) shift else -shift)
        RotationCipher.ROT47 -> rot47(text)
    }

    CodecScreen(
        title = stringResource(R.string.caesar_cipher_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else "Encoded text" },
        placeholder = { if (it == CodecDirection.ENCODE) "Hello" else rotate("Hello", CodecDirection.ENCODE) },
        settings = listOf(cipher, shift),
        convert = { text, direction -> CodecOutput(rotate(text, direction)) },
        monoInput = { false },
        monoOutput = { false },
        options = {
            PillTabs(RotationCipher.entries, cipher, { cipher = it }, label = { it.label })
            HintText(cipher.hint)
            if (cipher == RotationCipher.CAESAR) {
                AppSlider(
                    label = "Shift",
                    value = shift.toFloat(),
                    onValueChange = { shift = it.roundToInt() },
                    valueText = "$shift",
                    valueRange = 1f..25f,
                    steps = 23,
                )
            }
        },
        extra = { _, _ ->
            InfoRowsCard(
                "Example",
                if (cipher == RotationCipher.ROT47) {
                    listOf("Hello! 123" to rot47("Hello! 123"))
                } else {
                    listOf("Letters" to ALPHABET, "Become" to rotate(ALPHABET, CodecDirection.ENCODE))
                },
                mono = true,
            )
        },
    )
}
