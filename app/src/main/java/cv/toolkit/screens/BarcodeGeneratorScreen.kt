package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.BarcodeType
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.checkBarcode
import cv.toolkit.imaging.drawCode
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import java.util.Locale
import kotlin.math.roundToInt

private data class BarcodeOrder(val type: BarcodeType, val content: String?, val width: Int, val height: Int)

@Composable
fun BarcodeGeneratorScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val focus = LocalFocusManager.current
    var type by rememberSaveable { mutableStateOf(BarcodeType.CODE_128) }
    var text by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableFloatStateOf(800f) }
    var height by rememberSaveable { mutableFloatStateOf(300f) }
    var side by rememberSaveable { mutableFloatStateOf(400f) }
    val input = checkBarcode(type, text)

    ImageToolPage(stringResource(R.string.barcode_generator_title), { navController.popBackStack() }, exporter) {
        SectionCard {
            SelectField(
                "Type",
                BarcodeType.entries,
                type,
                onSelect = { type = it },
                modifier = Modifier.fillMaxWidth(),
                optionSupporting = { it.description },
            ) { it.label }
            AppTextField(
                text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (type.isNumber) "Number" else "Text") },
                placeholder = { Text(type.example) },
                trailingIcon = {
                    if (text.isEmpty()) {
                        IconButton(onClick = { text = type.example }) { Icon(Icons.Filled.AutoAwesome, "Use the example", Modifier.size(20.dp)) }
                    } else {
                        IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Clear, "Clear", Modifier.size(20.dp)) }
                    }
                },
                supportingText = (input.problem ?: input.note)?.let { { Text(it) } },
                isError = input.problem != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (type.isNumber) KeyboardType.Number else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                singleLine = true,
            )
        }

        val order = BarcodeOrder(
            type,
            input.content,
            (if (type.isSquare) side else width).roundToInt(),
            (if (type.isSquare) side else height).roundToInt(),
        )
        val code = rememberComputed(Unit, order) { wanted ->
            wanted.content?.let { drawCode(it, wanted.type.format, wanted.width, wanted.height) }
        }
        val picture = code.current
        SectionCard {
            code.value?.let { PictureBox(it, "${type.label} barcode", maxHeight = 280.dp, backdrop = Color.White) }
            if (type.isSquare) {
                PixelSlider("Picture size", side, 200f..800f, steps = 11) { side = it }
            } else {
                PixelSlider("Width", width, 400f..1200f, steps = 7) { width = it }
                PixelSlider("Height", height, 100f..500f, steps = 7) { height = it }
            }
            if (picture != null && picture.width > order.width) {
                Hint("Saved ${picture.width} px wide, because this much text doesn't fit in less.")
            }
        }
        code.problem?.let { ErrorCard(it) }
        val item = remember(picture) {
            picture?.let {
                val name = "barcode_${type.name.lowercase(Locale.ROOT)}.png"
                ExportItem(name, PictureFormat.PNG.mimeType) { out -> it.encodeTo(out, PictureFormat.PNG) }
            }
        }
        SaveShareRow(exporter, item)
    }
}

@Composable
private fun PixelSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    AppSlider(label, value, onChange, "${value.roundToInt()} px", valueRange = range, steps = steps)
}
