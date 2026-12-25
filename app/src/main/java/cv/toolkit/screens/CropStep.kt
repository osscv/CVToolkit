package cv.toolkit.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, WHOLE }

private const val MIN_CROP = 0.05f

/** Moves a corner or the whole box by a fraction of the picture, keeping it inside and not too small. */
internal fun CropBox.dragged(handle: CropHandle, dx: Float, dy: Float): CropBox = when (handle) {
    CropHandle.TOP_LEFT -> copy(left = (left + dx).coerceIn(0f, right - MIN_CROP), top = (top + dy).coerceIn(0f, bottom - MIN_CROP))
    CropHandle.TOP_RIGHT -> copy(right = (right + dx).coerceIn(left + MIN_CROP, 1f), top = (top + dy).coerceIn(0f, bottom - MIN_CROP))
    CropHandle.BOTTOM_LEFT -> copy(left = (left + dx).coerceIn(0f, right - MIN_CROP), bottom = (bottom + dy).coerceIn(top + MIN_CROP, 1f))
    CropHandle.BOTTOM_RIGHT -> copy(right = (right + dx).coerceIn(left + MIN_CROP, 1f), bottom = (bottom + dy).coerceIn(top + MIN_CROP, 1f))
    CropHandle.WHOLE -> {
        val moveX = dx.coerceIn(-left, 1f - right)
        val moveY = dy.coerceIn(-top, 1f - bottom)
        CropBox(left + moveX, top + moveY, right + moveX, bottom + moveY)
    }
}

/** Crop view for one picture: drag the corners or the frame, then apply. */
@Composable
internal fun CropStep(image: PageImage, onApply: (CropBox) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var crop by remember(image.id) { mutableStateOf(image.crop) }
    var failed by remember(image.id) { mutableStateOf(false) }
    val picture by produceState<LoadedPageImage?>(null, image.id) {
        value = withContext(Dispatchers.IO) { runCatching { loadPageImage(context, image, 1280, CropBox()) }.getOrNull() }
        failed = value == null
    }
    Column(modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val loaded = picture
            when {
                loaded != null -> CropCanvas(loaded, { crop }) { crop = it }
                failed -> Text(
                    "This picture can't be shown.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> CircularProgressIndicator(strokeWidth = 3.dp)
            }
        }
        Text(
            "Drag a corner to resize the frame, or the middle to move it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ActionRow {
            ActionButton("Reset", { crop = CropBox() }, Modifier.weight(1f), ActionTone.SECONDARY, enabled = !crop.isWhole)
            ActionButton("Apply", { onApply(crop) }, Modifier.weight(1f), enabled = picture != null)
        }
    }
}

@Composable
private fun CropCanvas(picture: LoadedPageImage, crop: () -> CropBox, onChange: (CropBox) -> Unit) {
    val bitmap = remember(picture) { picture.bitmap.asImageBitmap() }
    val accent = MaterialTheme.colorScheme.primary

    // The handles stick out over the edge, so the picture leaves room for them.
    fun frame(size: Size, inset: Float): Rect {
        val scale = min((size.width - 2 * inset) / bitmap.width, (size.height - 2 * inset) / bitmap.height)
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        return Rect(Offset((size.width - width) / 2f, (size.height - height) / 2f), Size(width, height))
    }

    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = "Crop frame" }
            .pointerInput(picture) {
                var handle: CropHandle? = null
                val reach = 36.dp.toPx()
                detectDragGestures(
                    onDragStart = { start ->
                        val area = frame(Size(size.width.toFloat(), size.height.toFloat()), 12.dp.toPx())
                        val box = crop().on(area)
                        val corners = listOf(
                            CropHandle.TOP_LEFT to box.topLeft,
                            CropHandle.TOP_RIGHT to box.topRight,
                            CropHandle.BOTTOM_LEFT to box.bottomLeft,
                            CropHandle.BOTTOM_RIGHT to box.bottomRight,
                        )
                        val nearest = corners.minBy { (it.second - start).getDistance() }
                        handle = when {
                            (nearest.second - start).getDistance() <= reach -> nearest.first
                            box.contains(start) -> CropHandle.WHOLE
                            else -> null
                        }
                    },
                    onDragEnd = { handle = null },
                    onDragCancel = { handle = null },
                    onDrag = { event, amount ->
                        event.consume()
                        val area = frame(Size(size.width.toFloat(), size.height.toFloat()), 12.dp.toPx())
                        handle?.let { onChange(crop().dragged(it, amount.x / area.width, amount.y / area.height)) }
                    },
                )
            },
    ) {
        val area = frame(size, 12.dp.toPx())
        val box = crop().on(area)
        drawImage(
            bitmap,
            dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
            dstSize = IntSize(area.width.roundToInt().coerceAtLeast(1), area.height.roundToInt().coerceAtLeast(1)),
        )
        val shade = Color.Black.copy(alpha = 0.55f)
        drawRect(shade, area.topLeft, Size(area.width, box.top - area.top))
        drawRect(shade, Offset(area.left, box.bottom), Size(area.width, area.bottom - box.bottom))
        drawRect(shade, Offset(area.left, box.top), Size(box.left - area.left, box.height))
        drawRect(shade, Offset(box.right, box.top), Size(area.right - box.right, box.height))
        drawRect(Color.White, box.topLeft, box.size, style = Stroke(2.dp.toPx()))
        listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight).forEach {
            drawCircle(Color.White, 10.dp.toPx(), it)
            drawCircle(accent, 7.dp.toPx(), it)
        }
    }
}

private fun CropBox.on(area: Rect) = Rect(
    area.left + left * area.width,
    area.top + top * area.height,
    area.left + right * area.width,
    area.top + bottom * area.height,
)
