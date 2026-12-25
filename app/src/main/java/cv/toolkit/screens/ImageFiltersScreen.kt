package cv.toolkit.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.FilterSettings
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoFilter
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.Thumbnail
import cv.toolkit.imaging.blurPixels
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.resizedTo
import cv.toolkit.imaging.signedPercentText
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun ImageFiltersScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var filter by rememberSaveable { mutableStateOf(PhotoFilter.NONE) }
    var brightness by rememberSaveable { mutableFloatStateOf(0f) }
    var contrast by rememberSaveable { mutableFloatStateOf(0f) }
    var saturation by rememberSaveable { mutableFloatStateOf(0f) }
    var blur by rememberSaveable { mutableFloatStateOf(0f) }
    val settings = FilterSettings(filter, brightness, contrast, saturation, blur)

    ImageToolPage(stringResource(R.string.image_filters_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Pick a look, then fine-tune it")
        source.image?.let { image ->
            val preview = rememberComputed(image, settings) { image.preview.filtered(it) }
            PhotoCard(source, image, details = "Hold the photo to see the original") {
                HoldToCompare(image.preview, preview.value)
            }
            SectionCard {
                val samples = rememberComputed(image, Unit) {
                    val small = image.preview.resizedTo(PixelSize(image.preview.width, image.preview.height).fitLongest(200))
                    PhotoFilter.entries.map { small.filtered(FilterSettings(it)) }
                }
                FilterStrip(samples.value, image.preview, filter, onSelect = { filter = it })
            }
            SectionCard(
                title = "Adjust",
                trailing = {
                    IconButton(
                        onClick = {
                            brightness = 0f
                            contrast = 0f
                            saturation = 0f
                            blur = 0f
                        },
                        enabled = settings != FilterSettings(filter),
                    ) { Icon(Icons.Filled.RestartAlt, "Reset adjustments", Modifier.size(20.dp)) }
                },
            ) {
                BalanceSlider("Brightness", brightness) { brightness = it }
                BalanceSlider("Contrast", contrast) { contrast = it }
                BalanceSlider("Saturation", saturation) { saturation = it }
                AppSlider("Blur", blur, onValueChange = { blur = it }, valueText = "${(blur * 100).roundToInt()}%")
            }
            preview.problem?.let { ErrorCard(it) }
            val item = remember(image, settings) { filteredItem(image, settings) }
            SaveShareRow(exporter, item)
        }
    }
}

@Composable
private fun BalanceSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    AppSlider(label, value, onChange, signedPercentText(value), valueRange = -1f..1f)
}

@Composable
private fun HoldToCompare(original: Bitmap, filtered: Bitmap?) {
    var holding by remember { mutableStateOf(false) }
    PictureBox(
        if (holding || filtered == null) original else filtered,
        "Photo with filter",
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    holding = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        holding = false
                    }
                },
            )
        },
        maxHeight = 380.dp,
    )
}

/** Every filter shown on the photo itself. */
@Composable
private fun FilterStrip(samples: List<Bitmap>?, original: Bitmap, selected: PhotoFilter, onSelect: (PhotoFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        PhotoFilter.entries.forEachIndexed { index, filter ->
            val isSelected = filter == selected
            val accent = MaterialTheme.colorScheme.primary
            Column(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(filter) }
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Thumbnail(
                    samples?.get(index) ?: original,
                    null,
                    Modifier
                        .border(2.dp, if (isSelected) accent else Color.Transparent, MaterialTheme.shapes.small)
                        .padding(4.dp),
                    size = 64.dp,
                )
                Text(
                    filter.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun filteredItem(image: LoadedImage, settings: FilterSettings): ExportItem {
    val format = formatForEdited(image.mimeType, image.hasTransparency)
    return ExportItem(outputName(image.name, "filtered", format.extension), format.mimeType) { out ->
        val result = image.bitmap.filtered(settings)
        result.encodeTo(out, format)
        result.recycle()
    }
}

private fun Bitmap.filtered(settings: FilterSettings): Bitmap {
    val source = blurred(settings.blurRadius(maxOf(width, height)))
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    paint.colorFilter = ColorMatrixColorFilter(settings.colorMatrix())
    Canvas(result).drawBitmap(source, null, Rect(0, 0, width, height), paint)
    if (source !== this) source.recycle()
    return result
}

private const val SHARPEST_BLUR = 6f
private const val MOST_BLUR_PIXELS = 4_000_000f

/** Blurs a smaller copy: the lost detail would not survive the blur, and it takes a fraction of the time and memory. */
private fun Bitmap.blurred(radius: Float): Bitmap {
    if (radius < 1f) return this
    val shrink = maxOf(1f, radius / SHARPEST_BLUR, sqrt(width.toFloat() * height / MOST_BLUR_PIXELS))
    val small = resizedTo(PixelSize(width, height).scaledBy(1.0 / shrink))
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    blurPixels(pixels, small.width, small.height, (radius / shrink).roundToInt().coerceAtLeast(1))
    val blurred = Bitmap.createBitmap(pixels, small.width, small.height, Bitmap.Config.ARGB_8888)
    if (small !== this) small.recycle()
    return blurred
}
