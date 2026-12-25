package cv.toolkit.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.Rgb
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.Swatch
import cv.toolkit.imaging.SwatchRow
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import java.util.Locale
import kotlin.math.roundToInt

private val captionInks = listOf(
    Swatch("White", Color.White),
    Swatch("Yellow", Color(0xFFFFEB3B)),
    Swatch("Red", Color(0xFFF44336)),
    Swatch("Blue", Color(0xFF2196F3)),
    Swatch("Black", Color.Black),
)

/** [size] is the letter height as a share of the photo's width. */
private data class Caption(
    val top: String,
    val bottom: String,
    val size: Float,
    val ink: Int,
    val capitals: Boolean,
)

@Composable
fun MemeGeneratorScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var top by rememberSaveable { mutableStateOf("") }
    var bottom by rememberSaveable { mutableStateOf("") }
    var size by rememberSaveable { mutableFloatStateOf(0.1f) }
    var ink by rememberSaveable { mutableIntStateOf(Color.White.toArgb()) }
    var capitals by rememberSaveable { mutableStateOf(true) }

    ImageToolPage(stringResource(R.string.meme_generator_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Then write the text for the top and bottom")
        source.image?.let { image ->
            val caption = Caption(top.trim(), bottom.trim(), size, ink, capitals)
            val preview = rememberComputed(image, caption) { image.preview.captioned(it) }
            PhotoCard(source, image) { PictureBox(preview.value ?: image.preview, "Meme preview") }
            SectionCard {
                CaptionField("Top text", "When the build passes", top, ImeAction.Next) { top = it }
                CaptionField("Bottom text", "On the first try", bottom, ImeAction.Done) { bottom = it }
                AppSlider(
                    "Text size",
                    size,
                    onValueChange = { size = it },
                    valueText = "${(size * 100).roundToInt()}%",
                    valueRange = 0.04f..0.2f,
                )
                SwatchRow("Color", captionInks, Color(ink), onSelect = { ink = it.toArgb() })
                SwitchRow("Capital letters", capitals, onCheckedChange = { capitals = it })
            }
            preview.problem?.let { ErrorCard(it) }
            val item = remember(image, caption) { captionedItem(image, caption) }
            SaveShareRow(exporter, item)
        }
    }
}

@Composable
private fun CaptionField(label: String, example: String, value: String, imeAction: ImeAction, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    AppTextField(
        value,
        onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(example) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = true,
    )
}

private fun captionedItem(image: LoadedImage, caption: Caption): ExportItem {
    val format = formatForEdited(image.mimeType, image.hasTransparency)
    return ExportItem(outputName(image.name, "meme", format.extension), format.mimeType) { out ->
        val result = image.bitmap.captioned(caption)
        result.encodeTo(out, format)
        result.recycle()
    }
}

private fun Bitmap.captioned(caption: Caption): Bitmap {
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawBitmap(this, 0f, 0f, null)
    canvas.drawCaption(caption.top, caption, width, height, atTop = true)
    canvas.drawCaption(caption.bottom, caption, width, height, atTop = false)
    return result
}

/** Wraps long lines and shrinks the text until it takes less than half of the photo. */
private fun Canvas.drawCaption(text: String, caption: Caption, photoWidth: Int, photoHeight: Int, atTop: Boolean) {
    if (text.isEmpty()) return
    val shown = if (caption.capitals) text.uppercase(Locale.getDefault()) else text
    val margin = photoWidth * 0.03f
    val lineWidth = (photoWidth - 2 * margin).roundToInt().coerceAtLeast(1)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    paint.textSize = photoWidth * caption.size
    var lines = centeredLines(shown, paint, lineWidth)
    while (lines.height > photoHeight * 0.45f && paint.textSize > 4f) {
        paint.textSize *= 0.92f
        lines = centeredLines(shown, paint, lineWidth)
    }

    save()
    translate(margin, if (atTop) margin else photoHeight - margin - lines.height)
    paint.style = Paint.Style.STROKE
    paint.strokeJoin = Paint.Join.ROUND
    paint.strokeWidth = paint.textSize * 0.14f
    paint.color = if (Rgb.fromArgb(caption.ink).isLight) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    lines.draw(this)
    paint.style = Paint.Style.FILL
    paint.color = caption.ink
    lines.draw(this)
    restore()
}

private fun centeredLines(text: String, paint: TextPaint, width: Int): StaticLayout =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .build()
