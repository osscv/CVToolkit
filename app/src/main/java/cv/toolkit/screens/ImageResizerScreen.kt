package cv.toolkit.screens

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.FitMode
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.SizeChangeCard
import cv.toolkit.imaging.SizeFields
import cv.toolkit.imaging.decodePreview
import cv.toolkit.imaging.encodedAs
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.parseOutputSize
import cv.toolkit.imaging.placedIn
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import kotlin.math.abs

private class SizePreset(val name: String, width: Int, height: Int) {
    val size = PixelSize(width, height)
}

private val socialPresets = listOf(
    SizePreset("Instagram post", 1080, 1080),
    SizePreset("Instagram story", 1080, 1920),
    SizePreset("Facebook cover", 820, 312),
    SizePreset("Facebook post", 1200, 630),
    SizePreset("X (Twitter) header", 1500, 500),
    SizePreset("X (Twitter) post", 1200, 675),
    SizePreset("YouTube thumbnail", 1280, 720),
    SizePreset("LinkedIn cover", 1584, 396),
    SizePreset("LinkedIn post", 1200, 627),
    SizePreset("WhatsApp profile photo", 500, 500),
    SizePreset("TikTok video", 1080, 1920),
    SizePreset("Pinterest pin", 1000, 1500),
)

private val commonPresets = listOf(
    SizePreset("HD", 1280, 720),
    SizePreset("Full HD", 1920, 1080),
    SizePreset("2K", 2560, 1440),
    SizePreset("4K", 3840, 2160),
    SizePreset("Square 512", 512, 512),
    SizePreset("Square 1024", 1024, 1024),
    SizePreset("Icon 256", 256, 256),
    SizePreset("Passport photo", 600, 600),
    SizePreset("A4 at 150 dpi", 1240, 1754),
    SizePreset("A4 at 300 dpi", 2480, 3508),
)

private enum class SizeTab(val label: String) { CUSTOM("Custom"), SOCIAL("Social media"), COMMON("Common") }

private data class ResizeSettings(val size: PixelSize?, val fit: FitMode)

private class Resized(val size: PixelSize, val bytes: Long, val preview: Bitmap?, val item: ExportItem)

@Composable
fun ImageResizerScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var tab by rememberSaveable { mutableStateOf(SizeTab.CUSTOM) }
    var width by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    var keepShape by rememberSaveable { mutableStateOf(true) }
    var fit by rememberSaveable { mutableStateOf(FitMode.CROP) }

    val image = source.image
    LaunchedEffect(image) {
        if (image != null && tab == SizeTab.CUSTOM) {
            width = image.original.width.toString()
            height = image.original.height.toString()
        }
    }

    ImageToolPage(stringResource(R.string.image_resizer_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Type a size or take one made for social media")
        if (image != null) {
            val size = parseOutputSize(width, height)
            val result = rememberComputed(image, ResizeSettings(size, fit), settleMs = 250) { resize(image, it) }
            PhotoCard(source, image) { PictureBox(result.value?.preview ?: image.preview, "Resized photo") }
            SectionCard {
                PillTabs(SizeTab.entries, tab, onSelect = { tab = it }) { it.label }
                if (tab == SizeTab.CUSTOM) {
                    SizeFields(
                        width,
                        height,
                        image.original,
                        keepShape,
                        onSizeChange = { newWidth, newHeight ->
                            width = newWidth
                            height = newHeight
                        },
                        onKeepShapeChange = { keepShape = it },
                    )
                } else {
                    val presets = if (tab == SizeTab.SOCIAL) socialPresets else commonPresets
                    SelectField(
                        "Size",
                        presets,
                        presets.firstOrNull { it.size == size },
                        onSelect = {
                            width = it.size.width.toString()
                            height = it.size.height.toString()
                            keepShape = false
                        },
                        placeholder = "Choose a size",
                        optionSupporting = { it.size.label },
                    ) { it.name }
                }
                if (size != null && !sameShape(image.original, size)) {
                    PillTabs(FitMode.entries, fit, onSelect = { fit = it }) { it.label }
                    Hint(
                        when (fit) {
                            FitMode.CROP -> "Fills the new size and cuts off what sticks out."
                            FitMode.PAD -> "Shows the whole photo with white bars."
                            FitMode.STRETCH -> "Pulls the photo into the new shape."
                        },
                    )
                }
            }
            result.problem?.let { ErrorCard(it) }
            SizeChangeCard(
                before = image.fileSize,
                after = result.value?.bytes,
                beforeLabel = image.original.label,
                afterLabel = result.value?.size?.label ?: "New size",
                busy = !result.upToDate,
            )
            SaveShareRow(exporter, result.current?.item)
        }
    }
}

/** Rounding to whole pixels may bend the shape by a pixel, which nobody needs to be asked about. */
private fun sameShape(original: PixelSize, target: PixelSize): Boolean =
    abs(original.heightFor(target.width) - target.height) <= 1 || abs(original.widthFor(target.height) - target.width) <= 1

private fun resize(image: LoadedImage, settings: ResizeSettings): Resized? {
    val size = settings.size ?: return null
    val fit = if (sameShape(image.original, size)) FitMode.STRETCH else settings.fit
    val bitmap = image.bitmap.placedIn(size, fit, Color.WHITE)
    val format = when {
        fit == FitMode.PAD -> PictureFormat.JPEG
        else -> formatForEdited(image.mimeType, image.hasTransparency)
    }
    val file = bitmap.encodedAs(format)
    if (bitmap !== image.bitmap) bitmap.recycle()
    val item = ExportItem(outputName(image.name, "resized", format.extension), format.mimeType, file)
    return Resized(size, file.size.toLong(), decodePreview(file, size), item)
}
