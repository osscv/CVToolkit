package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.OutputCard
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextCaseConverterScreen(navController: NavController) {
    var text by rememberTextInput()
    var case by rememberSaveable { mutableStateOf(TextCase.TITLE) }
    val result by produceState("", text, case) {
        // Short texts follow every key; long ones wait for a pause in typing.
        if (text.length > 5000) delay(200)
        value = withContext(Dispatchers.Default) { convertCase(text, case) }
    }

    ToolPage(stringResource(R.string.text_case_converter_title), { navController.popBackStack() }) {
        SectionCard {
            PasteField(text, { text = it }, "Text", "Type or paste text here", maxLines = 8)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextCase.entries.forEach { option ->
                    AppFilterChip(selected = option == case, onClick = { case = option }, label = { Text(option.label) })
                }
            }
        }
        if (text.isNotBlank()) OutputCard(result, title = case.label, mono = false)
    }
}
