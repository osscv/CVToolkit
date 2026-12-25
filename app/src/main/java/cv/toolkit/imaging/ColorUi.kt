package cv.toolkit.imaging

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.theme.MonoText
import java.util.Locale

/** Wide sample of a color. The hairline keeps white visible on a white card. */
@Composable
fun ColorSample(color: Color, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(shape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
    )
}

/** Takes any notation [parseColor] knows. */
@Composable
fun ColorField(
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val isError = text.isNotBlank() && parseColor(text) == null
    AppTextField(
        text,
        onTextChange,
        modifier.fillMaxWidth(),
        label = { Text("Color code") },
        placeholder = { Text("#FF5722") },
        trailingIcon = trailingIcon,
        supportingText = { Text(if (isError) "Try #FF5722 or rgb(255, 87, 34)" else "HEX, RGB, HSL, HSV or CMYK") },
        isError = isError,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = true,
    )
}

/** The color in every notation; tapping a line copies it. */
@Composable
fun ColorCodes(color: Rgb, alpha: Int = 255) {
    val codes = buildList {
        add("HEX" to color.hex)
        add("RGB" to color.css)
        if (alpha < 255) {
            add("RGBA" to String.format(Locale.US, "rgba(%d, %d, %d, %.2f)", color.red, color.green, color.blue, alpha / 255.0))
        }
        add("HSL" to color.toHsl().css)
        add("HSV" to color.toHsv().css)
        add("CMYK" to color.toCmyk().css)
    }
    val context = LocalContext.current
    Column {
        codes.forEachIndexed { index, (label, code) ->
            if (index > 0) RowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = "Copy") { context.copyText(code, label) }
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(code, Modifier.weight(1f), style = MonoText.Body, textAlign = TextAlign.End)
            }
        }
    }
    Hint("Tap a line to copy it.")
}

/** One color of a list: sample, main text, second line. */
@Composable
fun ColorRow(color: Rgb, title: String, subtitle: String, clickLabel: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = clickLabel, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(Color(color.argb), Modifier.size(42.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Photo that gives the color under a tap, as ARGB, and marks the spot. */
@Composable
fun ColorTapPicture(image: LoadedImage, onPick: (Int) -> Unit) {
    var spot by remember(image) { mutableStateOf<Offset?>(null) }
    PictureBox(
        image.preview,
        "Photo to pick colors from",
        Modifier.pointerInput(image) {
            detectTapGestures { tap ->
                val across = (tap.x / size.width).coerceIn(0f, 1f)
                val down = (tap.y / size.height).coerceIn(0f, 1f)
                spot = Offset(across, down)
                val bitmap = image.bitmap
                onPick(
                    bitmap.getPixel(
                        (across * bitmap.width).toInt().coerceAtMost(bitmap.width - 1),
                        (down * bitmap.height).toInt().coerceAtMost(bitmap.height - 1),
                    ),
                )
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            spot?.let {
                val center = Offset(it.x * size.width, it.y * size.height)
                drawCircle(Color.Black, 11.dp.toPx(), center, style = Stroke(4.dp.toPx()))
                drawCircle(Color.White, 11.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
