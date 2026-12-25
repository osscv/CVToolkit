package cv.toolkit.screens

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.SizeChangeCard
import cv.toolkit.imaging.decodePreview
import cv.toolkit.imaging.encodedAs
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import kotlin.math.roundToInt

private val outputFormats = PictureFormat.entries.filter { it.isAvailable }

private fun describe(format: PictureFormat) = when (format) {
    PictureFormat.JPEG -> "Small files for photos, opens everywhere"
    PictureFormat.PNG -> "Exact copy, good for screenshots and logos"
    PictureFormat.WEBP -> "Smaller than JPEG at the same quality"
    PictureFormat.WEBP_LOSSLESS -> "Exact copy, smaller than PNG"
    PictureFormat.BMP -> "Uncompressed, for old software"
}

private data class ConvertSettings(val format: PictureFormat, val quality: Int)

private class Converted(val bytes: Long, val preview: Bitmap?, val item: ExportItem)

@Composable
fun ImageFormatConverterScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var format by rememberSaveable { mutableStateOf(PictureFormat.PNG) }
    var quality by rememberSaveable { mutableFloatStateOf(90f) }

    ImageToolPage(stringResource(R.string.image_format_converter_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Change it to JPEG, PNG, WebP or BMP")
        source.image?.let { image ->
            val settings = ConvertSettings(format, if (format.hasQuality) quality.roundToInt() else 100)
            val result = rememberComputed(image, settings, settleMs = 80) { convert(image, it) }
            PhotoCard(source, image, details = "${image.formatName} · ${image.details}") {
                PictureBox(result.value?.preview ?: image.preview, "Converted photo")
            }
            SectionCard {
                SelectField(
                    "New format",
                    outputFormats,
                    format,
                    onSelect = { format = it },
                    optionSupporting = ::describe,
                ) { it.label }
                if (format.hasQuality) {
                    AppSlider(
                        "Quality",
                        quality,
                        onValueChange = { quality = it },
                        valueText = "${quality.roundToInt()}%",
                        valueRange = 10f..100f,
                        steps = 17,
                    )
                }
                if (image.hasTransparency && !format.keepsTransparency) {
                    Hint("${format.label} has no transparency, so clear areas turn white.")
                }
            }
            result.problem?.let { ErrorCard(it) }
            SizeChangeCard(
                before = image.fileSize,
                after = result.value?.bytes,
                beforeLabel = image.formatName,
                afterLabel = format.label,
                busy = !result.upToDate,
            )
            SaveShareRow(exporter, result.current?.item)
        }
    }
}

private fun convert(image: LoadedImage, settings: ConvertSettings): Converted {
    val file = image.bitmap.encodedAs(settings.format, settings.quality)
    val name = outputName(image.name, "", settings.format.extension)
    return Converted(
        file.size.toLong(),
        decodePreview(file, image.size),
        ExportItem(name, settings.format.mimeType, file),
    )
}
