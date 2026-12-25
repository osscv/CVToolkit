package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.base64Decode
import cv.toolkit.data.base64Encode
import cv.toolkit.data.decodeUtf8
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SwitchRow

@Composable
fun Base64Screen(navController: NavController) {
    var urlSafe by rememberSaveable { mutableStateOf(false) }
    var padding by rememberSaveable { mutableStateOf(true) }

    CodecScreen(
        title = stringResource(R.string.base64_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text" else "Base64" },
        placeholder = { if (it == CodecDirection.ENCODE) "Hello, world" else "SGVsbG8sIHdvcmxk" },
        settings = listOf(urlSafe, padding),
        convert = { text, direction ->
            CodecOutput(
                if (direction == CodecDirection.ENCODE) base64Encode(text.toByteArray(), urlSafe, padding) else decodeUtf8(base64Decode(text)),
            )
        },
        options = { direction ->
            if (direction == CodecDirection.ENCODE) {
                Column {
                    SwitchRow("URL safe", urlSafe, { urlSafe = it }, subtitle = "Writes - and _ in place of + and /")
                    RowDivider()
                    SwitchRow("Padding", padding, { padding = it }, subtitle = "Ends with = to fill the last group")
                }
            } else {
                HintText("Reads standard and URL-safe Base64, with or without padding.")
            }
        },
    )
}
