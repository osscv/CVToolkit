package cv.toolkit.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ColorDot
import cv.toolkit.imaging.ColorTapPicture
import cv.toolkit.imaging.ComparePictures
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.Rgb
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.clearColor
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import kotlin.math.roundToInt

private data class Removal(val color: Rgb, val tolerance: Int, val softness: Int)

@Composable
fun ImageBackgroundRemoverScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    val image = source.image
    var color by remember(image) { mutableStateOf<Rgb?>(null) }
    var tolerance by rememberSaveable { mutableFloatStateOf(30f) }
    var softness by rememberSaveable { mutableFloatStateOf(5f) }

    ImageToolPage(stringResource(R.string.image_bg_remover_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Works best with an even background")
        if (image == null) return@ImageToolPage
        val background = color
        if (background == null) {
            PhotoCard(source, image, details = "Tap the background you want to remove") {
                ColorTapPicture(image) { color = Rgb.fromArgb(it) }
            }
            return@ImageToolPage
        }
        val removal = Removal(background, tolerance.roundToInt(), softness.roundToInt())
        val preview = rememberComputed(image, removal) { withoutColor(image.preview, it) }
        PhotoCard(source, image) {
            ComparePictures(image.preview, preview.value, "Result") {
                ColorTapPicture(image) { color = Rgb.fromArgb(it) }
            }
        }
        SectionCard {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                ColorDot(Color(background.argb), Modifier.size(42.dp))
                Column {
                    Text("Removed color ${background.hex}", style = MaterialTheme.typography.titleSmall)
                    Hint("Tap the photo under Original to change it")
                }
            }
            AppSlider(
                "Similar colors",
                tolerance,
                onValueChange = { tolerance = it },
                valueText = removal.tolerance.toString(),
                valueRange = 0f..100f,
            )
            AppSlider(
                "Soft edge",
                softness,
                onValueChange = { softness = it },
                valueText = removal.softness.toString(),
                valueRange = 0f..20f,
                steps = 19,
            )
        }
        preview.problem?.let { ErrorCard(it) }
        val item = remember(image, removal) {
            ExportItem(outputName(image.name, "no_background", "png"), PictureFormat.PNG.mimeType) { out ->
                val result = withoutColor(image.bitmap, removal)
                result.encodeTo(out, PictureFormat.PNG)
                result.recycle()
            }
        }
        SaveShareRow(exporter, item)
    }
}

private fun withoutColor(bitmap: Bitmap, removal: Removal): Bitmap {
    val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
        clearColor(row, removal.color, removal.tolerance.toFloat(), removal.softness * 10f)
        result.setPixels(row, 0, row.size, 0, y, row.size, 1)
    }
    return result
}
