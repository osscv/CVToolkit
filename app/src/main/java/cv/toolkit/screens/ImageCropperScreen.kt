package cv.toolkit.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.CropBox
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PixelRect
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.gripAt
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.resizedBy
import cv.toolkit.imaging.startingCrop
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.SectionCard

private class CropShape(val label: String, val ratio: Float?)

private val cropShapes = listOf(
    CropShape("Free", null),
    CropShape("1:1", 1f),
    CropShape("4:3", 4f / 3),
    CropShape("3:4", 3f / 4),
    CropShape("16:9", 16f / 9),
    CropShape("9:16", 9f / 16),
    CropShape("3:2", 3f / 2),
    CropShape("2:3", 2f / 3),
    CropShape("5:4", 5f / 4),
    CropShape("4:5", 4f / 5),
)

@Composable
fun ImageCropperScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var shapeIndex by rememberSaveable { mutableIntStateOf(0) }

    ImageToolPage(stringResource(R.string.image_cropper_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Cut out the part you want to keep")
        source.image?.let { image ->
            val shape = cropShapes[shapeIndex]
            val aspect = shape.ratio?.let { it * image.size.height / image.size.width }
            var box by remember(image, shape) { mutableStateOf(startingCrop(aspect)) }
            val part = box.toPixels(image.size)
            PhotoCard(source, image) { CropPicture(image.preview, box, aspect, onChange = { box = it }) }
            SectionCard {
                ChipSelector(cropShapes, shape, onSelect = { shapeIndex = cropShapes.indexOf(it) }) { it.label }
                InfoRow("New size", PixelSize(part.width, part.height).label)
                Hint("Drag a corner or an edge to resize, the middle to move.")
            }
            val item = remember(image, part) { croppedItem(image, part) }
            SaveShareRow(exporter, item)
        }
    }
}

private fun croppedItem(image: LoadedImage, part: PixelRect): ExportItem {
    val format = formatForEdited(image.mimeType, image.hasTransparency)
    return ExportItem(outputName(image.name, "cropped", format.extension), format.mimeType) { out ->
        val cropped = Bitmap.createBitmap(image.bitmap, part.left, part.top, part.width, part.height)
        cropped.encodeTo(out, format)
        if (cropped !== image.bitmap) cropped.recycle()
    }
}

@Composable
private fun CropPicture(picture: Bitmap, box: CropBox, aspect: Float?, onChange: (CropBox) -> Unit) {
    val newestBox by rememberUpdatedState(box)
    val newestChange by rememberUpdatedState(onChange)
    val shade = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
    PictureBox(
        picture,
        "Photo with crop frame",
        Modifier.pointerInput(picture, aspect) {
            val reach = 28.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                val grip = newestBox.gripAt(
                    down.position.x / size.width,
                    down.position.y / size.height,
                    reach / size.width,
                    reach / size.height,
                ) ?: return@awaitEachGesture // outside the frame the page may scroll
                down.consume()
                drag(down.id) { change ->
                    val moved = change.positionChange()
                    change.consume()
                    newestChange(newestBox.resizedBy(grip, moved.x / size.width, moved.y / size.height, aspect))
                }
            }
        },
        maxHeight = 420.dp,
    ) {
        Canvas(Modifier.fillMaxSize()) { drawCropFrame(box, shade) }
    }
}

private fun DrawScope.drawCropFrame(box: CropBox, shade: Color) {
    val corner = Offset(box.left * size.width, box.top * size.height)
    val frame = Size(box.width * size.width, box.height * size.height)
    val end = Offset(corner.x + frame.width, corner.y + frame.height)
    drawRect(shade, Offset.Zero, Size(size.width, corner.y))
    drawRect(shade, Offset(0f, end.y), Size(size.width, size.height - end.y))
    drawRect(shade, Offset(0f, corner.y), Size(corner.x, frame.height))
    drawRect(shade, Offset(end.x, corner.y), Size(size.width - end.x, frame.height))

    for (third in 1..2) {
        val x = corner.x + frame.width * third / 3
        val y = corner.y + frame.height * third / 3
        drawLine(Color.White.copy(alpha = 0.45f), Offset(x, corner.y), Offset(x, end.y), 1.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.45f), Offset(corner.x, y), Offset(end.x, y), 1.dp.toPx())
    }
    drawRect(Color.White, corner, frame, style = Stroke(1.5.dp.toPx()))

    val arm = minOf(18.dp.toPx(), frame.width / 3, frame.height / 3)
    val thick = 4.dp.toPx()
    for ((x, inwardX) in listOf(corner.x to arm, end.x to -arm)) {
        for ((y, inwardY) in listOf(corner.y to arm, end.y to -arm)) {
            drawLine(Color.White, Offset(x, y), Offset(x + inwardX, y), thick)
            drawLine(Color.White, Offset(x, y), Offset(x, y + inwardY), thick)
        }
    }
}
