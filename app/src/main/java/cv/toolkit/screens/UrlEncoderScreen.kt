package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.urlDecode
import cv.toolkit.data.urlEncode
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SwitchRow

private enum class UrlPart(val label: String, val hint: String) {
    VALUE("Value", "For a query value: encodes everything except letters, digits and - _ . ~"),
    PATH("Path", "For a path: / : and @ stay as they are"),
    WHOLE("Whole URL", "Keeps the structure of the URL and only encodes what isn't allowed in it"),
}

private const val COMMON_CHARACTERS = " &=?/#+@:%"

@Composable
fun UrlEncoderScreen(navController: NavController) {
    var part by rememberSaveable { mutableStateOf(UrlPart.VALUE) }
    var spaceAsPlus by rememberSaveable { mutableStateOf(false) }

    CodecScreen(
        title = stringResource(R.string.url_encoder_title),
        onBack = { navController.popBackStack() },
        inputLabel = { if (it == CodecDirection.ENCODE) "Text or URL" else "Encoded text" },
        placeholder = { if (it == CodecDirection.ENCODE) "coffee & tea" else "coffee%20%26%20tea" },
        settings = listOf(part, spaceAsPlus),
        convert = { text, direction ->
            CodecOutput(
                if (direction == CodecDirection.ENCODE) {
                    urlEncode(
                        text,
                        keep = if (part == UrlPart.PATH) "/:@" else "",
                        wholeUrl = part == UrlPart.WHOLE,
                        spaceAsPlus = spaceAsPlus,
                    )
                } else {
                    urlDecode(text.trim(), plusAsSpace = spaceAsPlus)
                },
            )
        },
        options = { direction ->
            if (direction == CodecDirection.ENCODE) {
                PillTabs(UrlPart.entries, part, { part = it }, label = { it.label })
                HintText(part.hint)
            }
            SwitchRow(
                title = "Space as +",
                checked = spaceAsPlus,
                onCheckedChange = { spaceAsPlus = it },
                subtitle = if (direction == CodecDirection.ENCODE) "Otherwise a space becomes %20" else "Otherwise a + stays a +",
            )
        },
        extra = { _, _ ->
            DataTable(
                title = "Common characters",
                columns = listOf("Character", "Encoded"),
                rows = COMMON_CHARACTERS.map { DataRow(if (it == ' ') "Space" else it.toString(), listOf(urlEncode(it.toString()))) },
                initialRows = COMMON_CHARACTERS.length,
            )
        },
    )
}
