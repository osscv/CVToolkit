package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.HashAlgorithm
import cv.toolkit.data.hashStream
import cv.toolkit.data.textHashes
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HashGeneratorScreen(navController: NavController) {
    var input by rememberTextInput()
    var uppercase by rememberSaveable { mutableStateOf(false) }
    var hashes by remember { mutableStateOf<Map<HashAlgorithm, String>>(emptyMap()) }

    LaunchedEffect(input) {
        hashes = if (input.isEmpty()) emptyMap() else withContext(Dispatchers.Default) { hashStream(input.toByteArray().inputStream(), textHashes) }
    }

    ToolPage(
        title = stringResource(R.string.hash_generator_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(hashes.isNotEmpty()) {
                resultReport("Hashes of ${input.length} characters of text", hashes.map { it.key.label to it.value.inCase(uppercase) })
            }
        },
    ) {
        SectionCard {
            PasteField(
                value = input,
                onValueChange = { input = it },
                label = "Text",
                placeholder = "Hello, world",
                hint = "Spaces and line breaks count too.",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
            SwitchRow("Uppercase", uppercase, { uppercase = it })
        }
        if (hashes.isNotEmpty()) HashCard(hashes, uppercase)
        HintText("A hash works one way: the text can't be worked out from it.", Modifier.padding(horizontal = 4.dp))
    }
}

fun String.inCase(uppercase: Boolean): String = if (uppercase) uppercase() else lowercase()

/** One row per algorithm: name and size, the whole hash, copy. */
@Composable
fun HashCard(hashes: Map<HashAlgorithm, String>, uppercase: Boolean, modifier: Modifier = Modifier) {
    SectionCard(modifier, title = "Hashes") {
        Column {
            hashes.entries.forEachIndexed { index, (algorithm, value) ->
                if (index > 0) RowDivider()
                val text = value.inCase(uppercase)
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Text(algorithm.label, style = MaterialTheme.typography.titleSmall)
                        SelectionContainer { Text(text, style = MonoText.Body) }
                        HintText("${algorithm.bits} bits${if (algorithm.isBroken) ", not safe against tampering" else ""}")
                    }
                    CopyButton(text, description = "Copy ${algorithm.label}")
                }
            }
        }
    }
}
