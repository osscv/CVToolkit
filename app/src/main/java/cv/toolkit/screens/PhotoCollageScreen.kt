package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.CropBox
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoStripCard
import cv.toolkit.imaging.PhotosStep
import cv.toolkit.imaging.PickedPhoto
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.Swatch
import cv.toolkit.imaging.SwatchRow
import cv.toolkit.imaging.centerCrop
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoList
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import kotlin.math.roundToInt

/** [cells] are parts of the square, as fractions. */
private class CollageLayout(val name: String, val cells: List<CropBox>)

/** Rows of equally wide cells. */
private fun rows(vararg columns: Int): List<CropBox> = columns.flatMapIndexed { row, count ->
    List(count) { column ->
        CropBox(
            column / count.toFloat(),
            row / columns.size.toFloat(),
            (column + 1) / count.toFloat(),
            (row + 1) / columns.size.toFloat(),
        )
    }
}

private val collageLayouts = listOf(
    CollageLayout("Two side by side", rows(2)),
    CollageLayout("Two stacked", rows(1, 1)),
    CollageLayout(
        "One left, two right",
        listOf(CropBox(0f, 0f, 0.5f, 1f), CropBox(0.5f, 0f, 1f, 0.5f), CropBox(0.5f, 0.5f, 1f, 1f)),
    ),
    CollageLayout("One above, two below", rows(1, 2)),
    CollageLayout("Three side by side", rows(3)),
    CollageLayout("Grid of four", rows(2, 2)),
    CollageLayout("Two above, three below", rows(2, 3)),
    CollageLayout("Grid of six", rows(3, 3)),
    CollageLayout("Grid of nine", rows(3, 3, 3)),
)

private val backgrounds = listOf(
    Swatch("White", Color.White),
    Swatch("Black", Color.Black),
    Swatch("Light gray", Color(0xFFF5F5F5)),
    Swatch("Dark gray", Color(0xFF212121)),
    Swatch("Pink", Color(0xFFE91E63)),
    Swatch("Blue", Color(0xFF2196F3)),
    Swatch("Green", Color(0xFF4CAF50)),
    Swatch("Orange", Color(0xFFFF9800)),
)

/** [gap] is in pixels of a collage 1080 pixels wide, so it looks the same at every size. */
private data class CollageStyle(
    val photos: List<PickedPhoto>,
    val layout: CollageLayout,
    val gap: Int,
    val background: Int,
)

private const val COLLAGE_PREVIEW = 720

@Composable
fun PhotoCollageScreen(navController: NavController) {
    val context = LocalContext.current
    val exporter = rememberImageExporter()
    val list = rememberPhotoList(most = 9)
    val photos = list.photos.toList()
    var chosen by remember(photos.size) { mutableStateOf<CollageLayout?>(null) }
    var gap by rememberSaveable { mutableFloatStateOf(8f) }
    var side by rememberSaveable { mutableFloatStateOf(1080f) }
    var background by rememberSaveable { mutableIntStateOf(Color.White.toArgb()) }

    ImageToolPage(stringResource(R.string.photo_collage_title), { navController.popBackStack() }, exporter) {
        PhotosStep(list, "Choose photos", "Two to nine photos in one picture")
        if (photos.isNotEmpty()) PhotoStripCard(list)
        if (photos.size == 1 && list.pending == 0) Hint("Add at least one more photo.")
        if (photos.size > 1) {
            val layouts = collageLayouts.filter { it.cells.size <= photos.size }
            val layout = chosen ?: layouts.first { it.cells.size == layouts.maxOf { best -> best.cells.size } }
            val style = CollageStyle(photos.take(layout.cells.size), layout, gap.roundToInt(), background)
            val preview = rememberComputed(Unit, style) { wanted ->
                drawCollage(wanted, COLLAGE_PREVIEW) { photo, _ -> photo.preview }
            }
            SectionCard {
                preview.value?.let { PictureBox(it, "Collage preview") }
                LayoutPicker(layouts, layout, onSelect = { chosen = it })
                if (photos.size > layout.cells.size) Hint("Uses the first ${layout.cells.size} photos.")
            }
            SectionCard {
                AppSlider(
                    "Space between",
                    gap,
                    onValueChange = { gap = it },
                    valueText = style.gap.toString(),
                    valueRange = 0f..64f,
                    steps = 15,
                )
                val size = side.roundToInt()
                AppSlider(
                    "Size",
                    side,
                    onValueChange = { side = it },
                    valueText = PixelSize(size, size).label,
                    valueRange = 540f..2160f,
                    steps = 5,
                )
                SwatchRow("Background", backgrounds, Color(background), onSelect = { background = it.toArgb() })
            }
            preview.problem?.let { ErrorCard(it) }
            val item = remember(style, side) { collageItem(context, style, side.roundToInt()) }
            SaveShareRow(exporter, item.takeIf { list.pending == 0 })
        }
    }
}

/** Small drawings of the layouts say more than their names would. */
@Composable
private fun LayoutPicker(layouts: List<CollageLayout>, selected: CollageLayout, onSelect: (CollageLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        layouts.forEach { layout ->
            val isSelected = layout == selected
            val ink = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            androidx.compose.foundation.Canvas(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(layout) }
                    .semantics { contentDescription = layout.name }
                    .padding(6.dp)
                    .size(44.dp),
            ) {
                val inset = 1.5.dp.toPx()
                layout.cells.forEach { cell ->
                    drawRoundRect(
                        ink,
                        Offset(cell.left * size.width + inset, cell.top * size.height + inset),
                        Size(cell.width * size.width - 2 * inset, cell.height * size.height - 2 * inset),
                        CornerRadius(3.dp.toPx()),
                    )
                }
            }
        }
    }
}

private fun collageItem(context: Context, style: CollageStyle, side: Int) =
    ExportItem("collage.jpg", PictureFormat.JPEG.mimeType) { out ->
        val collage = drawCollage(style, side) { photo, cell ->
            // The photo is cropped to the cell, so it has to be larger than the cell itself.
            decodeUpright(context.contentResolver, photo.uri, maxPixels = cell.pixels * 6).bitmap
        }
        collage.encodeTo(out, PictureFormat.JPEG)
        collage.recycle()
    }

private fun drawCollage(style: CollageStyle, side: Int, open: (PickedPhoto, PixelSize) -> Bitmap): Bitmap {
    val collage = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    collage.eraseColor(style.background)
    val canvas = Canvas(collage)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Half the gap around every cell and around the whole gives the same gap everywhere.
    val half = style.gap * side / 1080f / 2
    val inner = side - 2 * half
    style.photos.zip(style.layout.cells) { photo, cell ->
        val target = RectF(
            half + cell.left * inner + half,
            half + cell.top * inner + half,
            half + cell.right * inner - half,
            half + cell.bottom * inner - half,
        )
        val size = PixelSize(target.width().roundToInt().coerceAtLeast(1), target.height().roundToInt().coerceAtLeast(1))
        val bitmap = open(photo, size)
        val part = centerCrop(PixelSize(bitmap.width, bitmap.height), size)
        canvas.drawBitmap(bitmap, Rect(part.left, part.top, part.right, part.bottom), target, paint)
        if (bitmap !== photo.preview) bitmap.recycle()
    }
    return collage
}
