package cv.toolkit.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoSource
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.Swatch
import cv.toolkit.imaging.SwatchRow
import cv.toolkit.imaging.Thumbnail
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.resizedTo
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlin.math.hypot
import kotlin.math.roundToInt

private val inks = listOf(
    Swatch("White", Color.White),
    Swatch("Black", Color.Black),
    Swatch("Red", Color.Red),
    Swatch("Blue", Color(0xFF2196F3)),
    Swatch("Yellow", Color.Yellow),
    Swatch("Gray", Color.Gray),
)

private val places = listOf(
    "Top left", "Top center", "Top right",
    "Center left", "Center", "Center right",
    "Bottom left", "Bottom center", "Bottom right",
)

private sealed interface Mark {
    val opacity: Float

    /** [size] is in pixels of a photo 1080 pixels wide, so the mark looks the same on every photo. */
    data class Words(val text: String, val size: Float, val ink: Int, override val opacity: Float) : Mark

    /** [share] is the part of the photo's width it takes. */
    data class Logo(val picture: Bitmap, val share: Float, override val opacity: Float) : Mark
}

private data class Watermark(val mark: Mark, val rotation: Float, val place: Int, val tiled: Boolean)

@Composable
fun ImageWatermarkScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    val logo = rememberPhotoSource(maxPixels = 2_000_000)
    var useLogo by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("Watermark") }
    var textSize by rememberSaveable { mutableFloatStateOf(48f) }
    var textOpacity by rememberSaveable { mutableFloatStateOf(0.5f) }
    var textRotation by rememberSaveable { mutableFloatStateOf(-30f) }
    var ink by rememberSaveable { mutableIntStateOf(Color.White.toArgb()) }
    var logoShare by rememberSaveable { mutableFloatStateOf(0.3f) }
    var logoOpacity by rememberSaveable { mutableFloatStateOf(0.5f) }
    var logoRotation by rememberSaveable { mutableFloatStateOf(0f) }
    var place by rememberSaveable { mutableIntStateOf(4) }
    var tiled by rememberSaveable { mutableStateOf(false) }

    ImageToolPage(stringResource(R.string.image_watermark_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Put a text or a logo over it")
        source.image?.let { image ->
            val mark = if (useLogo) {
                logo.image?.let { Mark.Logo(it.bitmap, logoShare, logoOpacity) }
            } else {
                Mark.Words(text.trim(), textSize, ink, textOpacity).takeIf { it.text.isNotEmpty() }
            }
            val watermark = mark?.let { Watermark(it, if (useLogo) logoRotation else textRotation, place, tiled) }
            val preview = rememberComputed(image, watermark) { it?.let { wanted -> image.preview.marked(wanted) } }
            PhotoCard(source, image) { PictureBox(preview.value ?: image.preview, "Photo with watermark") }

            PillTabs(listOf(false, true), useLogo, onSelect = { useLogo = it }) { if (it) "Logo" else "Text" }
            if (useLogo) {
                PhotoStep(logo, "A PNG with a transparent background works best", title = "Choose a logo")
                logo.image?.let {
                    SectionCard {
                        LogoRow(logo, it)
                        AppSlider(
                            "Size",
                            logoShare,
                            onValueChange = { share -> logoShare = share },
                            valueText = percent(logoShare),
                            valueRange = 0.05f..0.8f,
                        )
                        OpacitySlider(logoOpacity) { opacity -> logoOpacity = opacity }
                        RotationSlider(logoRotation) { rotation -> logoRotation = rotation }
                    }
                }
            } else {
                val focus = LocalFocusManager.current
                SectionCard {
                    AppTextField(
                        text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Watermark text") },
                        placeholder = { Text("© Your name") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        singleLine = true,
                    )
                    SwatchRow("Color", inks, Color(ink), onSelect = { ink = it.toArgb() })
                    AppSlider(
                        "Size",
                        textSize,
                        onValueChange = { textSize = it },
                        valueText = textSize.roundToInt().toString(),
                        valueRange = 16f..128f,
                        steps = 13,
                    )
                    OpacitySlider(textOpacity) { textOpacity = it }
                    RotationSlider(textRotation) { textRotation = it }
                }
            }
            SectionCard {
                SwitchRow("Repeat over the whole photo", tiled, onCheckedChange = { tiled = it })
                if (!tiled) PlaceGrid(place, onSelect = { place = it })
            }
            preview.problem?.let { ErrorCard(it) }
            val item = remember(image, watermark) { watermark?.let { markedItem(image, it) } }
            SaveShareRow(exporter, item)
        }
    }
}

private fun percent(share: Float) = "${(share * 100).roundToInt()}%"

@Composable
private fun OpacitySlider(value: Float, onChange: (Float) -> Unit) {
    AppSlider("Opacity", value, onChange, percent(value), valueRange = 0.1f..1f)
}

@Composable
private fun RotationSlider(value: Float, onChange: (Float) -> Unit) {
    AppSlider(
        "Rotation",
        value,
        onValueChange = { onChange(it.roundToInt().toFloat()) },
        valueText = "${value.roundToInt()}°",
        valueRange = -180f..180f,
    )
}

@Composable
private fun LogoRow(source: PhotoSource, logo: LoadedImage) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(logo.preview, null)
        Text(
            logo.name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        IconButton(onClick = source::pick) { Icon(Icons.Filled.PhotoLibrary, "Choose another logo", Modifier.size(20.dp)) }
    }
}

/** The nine places as a small map of the photo. */
@Composable
private fun PlaceGrid(selected: Int, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in 0..2) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (index in row * 3..row * 3 + 2) {
                    val isSelected = index == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(if (isSelected) scheme.primaryContainer else scheme.surfaceVariant)
                            .selectable(isSelected, role = Role.RadioButton) { onSelect(index) }
                            .semantics { contentDescription = places[index] },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(if (isSelected) 14.dp else 8.dp)
                                .background(if (isSelected) scheme.primary else scheme.outline, CircleShape),
                        )
                    }
                }
            }
        }
    }
}

private fun markedItem(image: LoadedImage, watermark: Watermark): ExportItem {
    val format = formatForEdited(image.mimeType, image.hasTransparency)
    return ExportItem(outputName(image.name, "watermarked", format.extension), format.mimeType) { out ->
        val result = image.bitmap.marked(watermark)
        result.encodeTo(out, format)
        result.recycle()
    }
}

/** A mark ready to draw with its top left corner at 0, 0. [gapX] and [gapY] apply when it repeats. */
private class Stamp(val width: Float, val height: Float, val gapX: Float, val gapY: Float, val draw: (Canvas) -> Unit)

private fun Mark.stampFor(photoWidth: Int): Stamp {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    return when (this) {
        is Mark.Words -> {
            paint.color = ink
            paint.textSize = size * photoWidth / 1080f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.alpha = (opacity * 255).roundToInt()
            val metrics = paint.fontMetrics
            val height = metrics.descent - metrics.ascent
            Stamp(paint.measureText(text), height, paint.textSize, height * 1.4f) { it.drawText(text, 0f, -metrics.ascent, paint) }
        }
        is Mark.Logo -> {
            paint.alpha = (opacity * 255).roundToInt()
            val size = PixelSize(picture.width, picture.height).scaledBy(photoWidth * share / picture.width.toDouble())
            val scaled = picture.resizedTo(size)
            Stamp(size.width.toFloat(), size.height.toFloat(), size.width / 2f, size.height / 2f) {
                it.drawBitmap(scaled, 0f, 0f, paint)
            }
        }
    }
}

private fun Bitmap.marked(watermark: Watermark): Bitmap {
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawBitmap(this, 0f, 0f, null)
    val stamp = watermark.mark.stampFor(width)

    fun drawAt(x: Float, y: Float, rotation: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rotation, stamp.width / 2, stamp.height / 2)
        stamp.draw(canvas)
        canvas.restore()
    }

    if (watermark.tiled) {
        // The turned pattern has to reach every corner, so it covers a square as wide as the diagonal.
        val reach = hypot(width.toFloat(), height.toFloat()) / 2
        val stepX = maxOf(stamp.width + stamp.gapX, 8f)
        val stepY = maxOf(stamp.height + stamp.gapY, 8f)
        canvas.rotate(watermark.rotation, width / 2f, height / 2f)
        var y = height / 2f - reach
        while (y < height / 2f + reach) {
            var x = width / 2f - reach
            while (x < width / 2f + reach) {
                drawAt(x, y, 0f)
                x += stepX
            }
            y += stepY
        }
    } else {
        val margin = width * 0.05f
        fun position(third: Int, room: Float, length: Float) = when (third) {
            0 -> margin
            1 -> (room - length) / 2
            else -> room - length - margin
        }
        drawAt(
            position(watermark.place % 3, width.toFloat(), stamp.width),
            position(watermark.place / 3, height.toFloat(), stamp.height),
            watermark.rotation,
        )
    }
    return result
}
