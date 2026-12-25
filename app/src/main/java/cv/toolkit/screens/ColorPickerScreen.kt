package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ColorCodes
import cv.toolkit.imaging.ColorRow
import cv.toolkit.imaging.ColorSample
import cv.toolkit.imaging.ColorTapPicture
import cv.toolkit.imaging.CopyShareActions
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.Rgb
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.toHsl
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard

@Composable
fun ColorPickerScreen(navController: NavController) {
    val source = rememberPhotoSource()
    val image = source.image
    // ARGB, newest first.
    var picked by remember(image) { mutableStateOf(emptyList<Int>()) }
    var current by remember(image) { mutableStateOf<Int?>(null) }
    val summary = picked.reversed().joinToString("\n") { argb ->
        Rgb.fromArgb(argb).let { "${it.hex}  ${it.css}  ${it.toHsl().css}" }
    }

    ImageToolPage(
        stringResource(R.string.color_picker_title),
        { navController.popBackStack() },
        actions = {
            if (picked.isNotEmpty()) CopyShareActions(summary)
        },
    ) {
        PhotoStep(source, "Tap anywhere on it to read the color")
        if (image != null) {
            PhotoCard(source, image, details = "Tap the photo to read a color") {
                ColorTapPicture(image) { argb ->
                    current = argb
                    picked = listOf(argb) + (picked - argb)
                }
            }
        }
        current?.let { argb ->
            SectionCard {
                ColorSample(Color(argb))
                ColorCodes(Rgb.fromArgb(argb), alpha = argb ushr 24)
            }
        }
        if (picked.size > 1) {
            SectionCard(
                title = "${picked.size} colors",
                trailing = {
                    IconButton(
                        onClick = {
                            picked = emptyList()
                            current = null
                        },
                    ) { Icon(Icons.Filled.Delete, "Remove all colors", Modifier.size(20.dp)) }
                },
            ) {
                Column {
                    picked.forEachIndexed { index, argb ->
                        if (index > 0) RowDivider(Modifier.padding(start = 56.dp))
                        val color = Rgb.fromArgb(argb)
                        ColorRow(color, color.hex, color.css, "Show") { current = argb }
                    }
                }
            }
        }
    }
}
