package cv.toolkit.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.insideRotated
import cv.toolkit.imaging.normalizeAngle
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.rotatedBounds
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import kotlin.math.roundToInt

/** What to do with the empty corners a slanted picture leaves. */
private enum class Corners(val label: String) { TRIM("Cut off"), WHITE("White"), CLEAR("Transparent") }

/** Mirrored left to right first, then turned clockwise by [angle] degrees. */
private data class Turn(val angle: Float, val mirrored: Boolean, val corners: Corners) {
    val isSlanted: Boolean get() = angle % 90 != 0f
    val changesNothing: Boolean get() = angle == 0f && !mirrored
}

@Composable
fun ImageRotateFlipScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var angle by rememberSaveable { mutableFloatStateOf(0f) }
    var mirrored by rememberSaveable { mutableStateOf(false) }
    var corners by rememberSaveable { mutableStateOf(Corners.TRIM) }

    val image = source.image
    LaunchedEffect(image) {
        angle = 0f
        mirrored = false
    }

    ImageToolPage(stringResource(R.string.image_rotate_flip_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "Turn, straighten or mirror it")
        if (image != null) {
            val turn = Turn(angle, mirrored, corners)
            val preview = rememberComputed(image, turn) { turned(image.preview, it) }
            PhotoCard(source, image) { PictureBox(preview.value ?: image.preview, "Turned photo") }
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    IconButton(onClick = { angle = normalizeAngle(angle - 90) }) {
                        Icon(Icons.AutoMirrored.Filled.RotateLeft, "Rotate left")
                    }
                    IconButton(onClick = { angle = normalizeAngle(angle + 90) }) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, "Rotate right")
                    }
                    // Mirroring what is on screen also turns the slant the other way.
                    IconButton(
                        onClick = {
                            mirrored = !mirrored
                            angle = normalizeAngle(-angle)
                        },
                    ) { Icon(Icons.Filled.Flip, "Flip left to right") }
                    IconButton(
                        onClick = {
                            mirrored = !mirrored
                            angle = normalizeAngle(180 - angle)
                        },
                    ) { Icon(Icons.Filled.Flip, "Flip top to bottom", Modifier.rotate(90f)) }
                }
                AppSlider(
                    "Angle",
                    angle,
                    onValueChange = { angle = it.roundToInt().toFloat() },
                    valueText = "${angle.roundToInt()}°",
                    valueRange = -180f..180f,
                )
                if (turn.isSlanted) {
                    PillTabs(Corners.entries, corners, onSelect = { corners = it }) { it.label }
                }
            }
            preview.problem?.let { ErrorCard(it) }
            val item = remember(image, turn) { turnedItem(image, turn) }
            SaveShareRow(exporter, item)
        }
    }
}

private fun turnedItem(image: LoadedImage, turn: Turn): ExportItem {
    val transparent = image.hasTransparency || turn.isSlanted && turn.corners == Corners.CLEAR
    val format = formatForEdited(image.mimeType, transparent)
    return ExportItem(outputName(image.name, "rotated", format.extension), format.mimeType) { out ->
        val result = turned(image.bitmap, turn)
        result.encodeTo(out, format)
        if (result !== image.bitmap) result.recycle()
    }
}

private fun turned(bitmap: Bitmap, turn: Turn): Bitmap {
    if (turn.changesNothing) return bitmap
    val matrix = Matrix()
    if (!turn.isSlanted) {
        if (turn.mirrored) matrix.postScale(-1f, 1f)
        matrix.postRotate(turn.angle)
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
    val size = PixelSize(bitmap.width, bitmap.height)
    val canvasSize = if (turn.corners == Corners.TRIM) insideRotated(size, turn.angle) else rotatedBounds(size, turn.angle)
    matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
    if (turn.mirrored) matrix.postScale(-1f, 1f)
    matrix.postRotate(turn.angle)
    matrix.postTranslate(canvasSize.width / 2f, canvasSize.height / 2f)
    val result = Bitmap.createBitmap(canvasSize.width, canvasSize.height, Bitmap.Config.ARGB_8888)
    if (turn.corners == Corners.WHITE) result.eraseColor(Color.WHITE)
    Canvas(result).drawBitmap(bitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return result
}
