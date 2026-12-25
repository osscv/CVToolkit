package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ColorField
import cv.toolkit.imaging.ColorRow
import cv.toolkit.imaging.CopyShareActions
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.NamedColor
import cv.toolkit.imaging.PaletteType
import cv.toolkit.imaging.Rgb
import cv.toolkit.imaging.paletteOf
import cv.toolkit.imaging.parseColor
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.copyText
import kotlin.random.Random

@Composable
fun ColorPaletteScreen(navController: NavController) {
    val context = LocalContext.current
    var argb by rememberSaveable { mutableIntStateOf(Rgb(0xFF, 0x57, 0x22).argb) }
    var text by rememberSaveable { mutableStateOf("#FF5722") }
    var type by rememberSaveable { mutableStateOf(PaletteType.COMPLEMENTARY) }
    val palette = remember(argb, type) { paletteOf(Rgb.fromArgb(argb), type) }
    val summary = palette.joinToString("\n") { "${it.name}: ${it.color.hex}  ${it.color.css}" }

    ImageToolPage(
        stringResource(R.string.color_palette_title),
        { navController.popBackStack() },
        actions = { CopyShareActions(summary) },
    ) {
        SectionCard {
            ColorField(
                text,
                onTextChange = { typed ->
                    text = typed
                    parseColor(typed)?.let { argb = it.argb }
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val color = Rgb.fromArgb(Random.nextInt())
                            argb = color.argb
                            text = color.hex
                        },
                    ) { Icon(Icons.Filled.Shuffle, "Random color", Modifier.size(20.dp)) }
                },
            )
            ChipSelector(PaletteType.entries, type, onSelect = { type = it }) { it.label }
        }
        SectionCard {
            PaletteBar(palette)
            Column {
                palette.forEachIndexed { index, entry ->
                    if (index > 0) RowDivider(Modifier.padding(start = 56.dp))
                    ColorRow(entry.color, entry.name, "${entry.color.hex}  ${entry.color.css}", "Copy") {
                        context.copyText(entry.color.hex, entry.name)
                    }
                }
            }
            Hint("Tap a color to copy its HEX code.")
        }
    }
}

/** The colors next to each other, the way they will be used. */
@Composable
private fun PaletteBar(palette: List<NamedColor>) {
    val shape = MaterialTheme.shapes.medium
    Row(Modifier.fillMaxWidth().height(96.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape)) {
        palette.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(Color(it.color.argb))) }
    }
}
