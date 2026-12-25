package cv.toolkit.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ColorCodes
import cv.toolkit.imaging.ColorDot
import cv.toolkit.imaging.ColorField
import cv.toolkit.imaging.ColorSample
import cv.toolkit.imaging.ColorTapPicture
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.Rgb
import cv.toolkit.imaging.parseColor
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.SectionCard
import kotlin.math.roundToInt

private enum class PresetColors(val label: String, val colors: List<Int>) {
    POPULAR(
        "Popular",
        listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0xFF00FF, 0x00FFFF, 0xFF8800, 0x8800FF, 0x000000, 0xFFFFFF),
    ),
    RED(
        "Reds",
        listOf(0xFFEBEE, 0xFFCDD2, 0xEF9A9A, 0xE57373, 0xEF5350, 0xF44336, 0xE53935, 0xD32F2F, 0xC62828, 0xB71C1C),
    ),
    GREEN(
        "Greens",
        listOf(0xE8F5E9, 0xC8E6C9, 0xA5D6A7, 0x81C784, 0x66BB6A, 0x4CAF50, 0x43A047, 0x388E3C, 0x2E7D32, 0x1B5E20),
    ),
    BLUE(
        "Blues",
        listOf(0xE3F2FD, 0xBBDEFB, 0x90CAF9, 0x64B5F6, 0x42A5F5, 0x2196F3, 0x1E88E5, 0x1976D2, 0x1565C0, 0x0D47A1),
    ),
    GRAY(
        "Grays",
        listOf(
            0xFFFFFF, 0xFAFAFA, 0xF5F5F5, 0xEEEEEE, 0xE0E0E0, 0xBDBDBD,
            0x9E9E9E, 0x757575, 0x616161, 0x424242, 0x212121, 0x000000,
        ),
    ),
}

@Composable
fun ColorConverterScreen(navController: NavController) {
    val source = rememberPhotoSource()
    var argb by rememberSaveable { mutableIntStateOf(Rgb(128, 128, 128).argb) }
    var text by rememberSaveable { mutableStateOf("#808080") }
    var preset by rememberSaveable { mutableStateOf(PresetColors.POPULAR) }
    val color = Rgb.fromArgb(argb)
    fun choose(chosen: Rgb) {
        argb = chosen.argb
        text = chosen.hex
    }

    ImageToolPage(stringResource(R.string.color_converter_title), { navController.popBackStack() }) {
        SectionCard {
            ColorSample(Color(argb))
            ColorField(
                text,
                onTextChange = { typed ->
                    text = typed
                    parseColor(typed)?.let { argb = it.argb }
                },
            )
            ColorCodes(color)
        }
        SectionCard {
            Channel("Red", color.red) { choose(color.copy(red = it)) }
            Channel("Green", color.green) { choose(color.copy(green = it)) }
            Channel("Blue", color.blue) { choose(color.copy(blue = it)) }
        }
        SectionCard(title = "Ready-made colors") {
            ChipSelector(PresetColors.entries, preset, onSelect = { preset = it }) { it.label }
            FlowRow {
                preset.colors.forEach { value ->
                    val sample = Rgb.fromArgb(value)
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { choose(sample) }
                            .semantics { contentDescription = sample.hex },
                        contentAlignment = Alignment.Center,
                    ) { ColorDot(Color(sample.argb), Modifier.size(38.dp)) }
                }
            }
        }
        PhotoStep(source, "Tap it to read the color", title = "Pick from a photo")
        source.image?.let { image ->
            PhotoCard(source, image, details = "Tap the photo to read a color") {
                ColorTapPicture(image) { choose(Rgb.fromArgb(it)) }
            }
        }
    }
}

@Composable
private fun Channel(name: String, value: Int, onChange: (Int) -> Unit) {
    AppSlider(
        name,
        value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueText = value.toString(),
        valueRange = 0f..255f,
    )
}
