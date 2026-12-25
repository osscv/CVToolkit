package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.HexStyle
import cv.toolkit.data.decodeUtf8
import cv.toolkit.data.hexDecode
import cv.toolkit.data.hexEncode
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.SwitchRow

@Composable
fun HexEncoderScreen(navController: NavController) {
    var style by rememberSaveable { mutableStateOf(HexStyle.SPACED) }
    var uppercase by rememberSaveable { mutableStateOf(true) }

    CodecScreen(
        title = stringResource(R.string.hex_encoder_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else "Hex" },
        placeholder = { if (it == CodecDirection.ENCODE) "Hello" else "48 65 6C 6C 6F" },
        settings = listOf(style, uppercase),
        convert = { text, direction ->
            if (direction == CodecDirection.ENCODE) {
                val bytes = text.toByteArray()
                CodecOutput(hexEncode(bytes, style, uppercase), byteNote(bytes))
            } else {
                val bytes = hexDecode(text)
                CodecOutput(decodeUtf8(bytes), byteNote(bytes))
            }
        },
        options = { direction ->
            if (direction == CodecDirection.ENCODE) {
                ChipSelector(HexStyle.entries, style, { style = it }, label = { it.label })
                SwitchRow("Uppercase", uppercase, { uppercase = it })
            } else {
                HintText("Reads plain hex and bytes separated by spaces, colons, commas, 0x or \\x.")
            }
        },
        extra = { _, _ ->
            DataTable(
                title = "Common characters",
                columns = listOf("Character", "Hex"),
                rows = listOf("A" to "A", "Z" to "Z", "a" to "a", "z" to "z", "0" to "0", "9" to "9", "Space" to " ", "Newline" to "\n")
                    .map { (name, text) -> DataRow(name, listOf(hexEncode(text.toByteArray()))) },
            )
        },
    )
}

private fun byteNote(bytes: ByteArray) = "${bytes.size} ${if (bytes.size == 1) "byte" else "bytes"} in UTF-8"
