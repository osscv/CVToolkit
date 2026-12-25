package cv.toolkit.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.OutputCard
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.theme.MonoText

fun statusLevel(code: Int): CheckLevel = when (code) {
    in 200..299 -> CheckLevel.GOOD
    in 100..399 -> CheckLevel.INFO
    in 400..499 -> CheckLevel.WARNING
    else -> CheckLevel.BAD
}

/** Name and value stacked, because header values are often long. Tapping one copies its value. */
@Composable
fun HeadersCard(title: String, headers: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SectionCard(
        modifier,
        title = title,
        trailing = { CopyButton(headers.joinToString("\n") { "${it.first}: ${it.second}" }, description = "Copy all") },
    ) {
        Column {
            headers.forEachIndexed { index, (name, value) ->
                if (index > 0) RowDivider()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Copy value") { context.copyText(value) }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 8.dp),
                    Arrangement.spacedBy(4.dp),
                ) {
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value.ifEmpty { "–" }, style = MonoText.Body)
                }
            }
        }
        HintText("Tap a header to copy its value.")
    }
}

/** Raw text comes last and stays closed until asked for. */
@Composable
fun RawTextCard(title: String, text: String, maxShown: Int = 40_000) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) {
        OutputCard(
            text = if (text.length > maxShown) text.take(maxShown) else text,
            title = title,
            footer = if (text.length > maxShown) {
                { HintText("Only the first ${maxShown / 1000},000 characters are shown.") }
            } else {
                null
            },
        )
    }
    ActionButton(
        text = if (open) "Hide ${title.lowercase()}" else "Show ${title.lowercase()}",
        onClick = { open = !open },
        modifier = Modifier.fillMaxWidth(),
        tone = ActionTone.SECONDARY,
    )
}
