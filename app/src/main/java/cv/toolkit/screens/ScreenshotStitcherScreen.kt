package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.BusyCard
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoStripCard
import cv.toolkit.imaging.PhotosStep
import cv.toolkit.imaging.PickedPhoto
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.RowProfile
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.StitchPart
import cv.toolkit.imaging.StitchPlan
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.findOverlap
import cv.toolkit.imaging.planStitch
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoList
import cv.toolkit.imaging.workingPixelLimit
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Taller pictures than this can't be shown by many phones. */
private const val TALLEST_PREVIEW = 4_000
private const val TALLEST_RESULT = 60_000

private data class StitchSettings(
    val photos: List<PickedPhoto>,
    val findRepeats: Boolean,
    val trimTop: Float,
    val trimBottom: Float,
)

private class Stitch(val parts: List<StitchPart>, val matched: Int, val preview: Bitmap)

@Composable
fun ScreenshotStitcherScreen(navController: NavController) {
    val context = LocalContext.current
    val exporter = rememberImageExporter()
    val list = rememberPhotoList(most = 30, previewPixels = 700_000)
    val photos = list.photos.toList()
    var findRepeats by rememberSaveable { mutableStateOf(true) }
    var trimTop by rememberSaveable { mutableFloatStateOf(0f) }
    var trimBottom by rememberSaveable { mutableFloatStateOf(0f) }

    ImageToolPage(stringResource(R.string.screenshot_stitcher_title), { navController.popBackStack() }, exporter) {
        PhotosStep(list, "Choose screenshots", "They are joined from top to bottom")
        if (photos.isNotEmpty()) PhotoStripCard(list, noun = "screenshot")
        if (photos.size == 1 && list.pending == 0) Hint("Add at least one more screenshot.")
        if (photos.size > 1) {
            val settings = StitchSettings(photos, findRepeats, trimTop, trimBottom)
            val profiles = remember { ConcurrentHashMap<PickedPhoto, RowProfile>() }
            val result = rememberComputed(Unit, settings.takeIf { list.pending == 0 }, settleMs = 60) { wanted ->
                wanted?.let { stitch(it) { photo -> profiles.getOrPut(photo) { readProfile(context, photo) } } }
            }
            val stitch = result.value
            val plan = remember(stitch) { stitch?.let { fullPlan(it.parts) } }
            if (stitch != null) {
                StitchPreview(stitch.preview)
            } else if (result.problem == null) {
                BusyCard("Joining the screenshots")
            }
            SectionCard {
                SwitchRow(
                    "Remove repeated parts",
                    findRepeats,
                    onCheckedChange = { findRepeats = it },
                    subtitle = "For screenshots taken while scrolling",
                )
                if (!findRepeats) {
                    TrimSlider("Trim top", trimTop) { trimTop = it }
                    TrimSlider("Trim bottom", trimBottom) { trimBottom = it }
                    Hint("The first screenshot keeps its top and the last one its bottom.")
                } else {
                    result.current?.let { Hint(repeatsText(it.matched, photos.size - 1)) }
                }
                if (plan != null) {
                    InfoRow("Size", plan.size.label)
                    if (plan.reduced) Hint("Made smaller to fit the memory of this phone.")
                }
            }
            result.problem?.let { ErrorCard(it) }
            val item = remember(stitch, result.upToDate) {
                if (stitch == null || plan == null || !result.upToDate) null else stitchItem(context, photos, stitch.parts, plan)
            }
            SaveShareRow(exporter, item.takeIf { list.pending == 0 })
        }
    }
}

@Composable
private fun TrimSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    AppSlider(label, value, onChange, "${(value * 100).roundToInt()}%", valueRange = 0f..0.4f)
}

/** At reading width, scrolling inside its own window. */
@Composable
private fun StitchPreview(preview: Bitmap) {
    SectionCard {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .clip(MaterialTheme.shapes.medium)
                .verticalScroll(rememberScrollState()),
        ) {
            Image(
                remember(preview) { preview.asImageBitmap() },
                "Joined screenshots",
                Modifier.fillMaxWidth(),
                contentScale = ContentScale.FillWidth,
            )
        }
    }
}

private fun repeatsText(matched: Int, joins: Int): String = when {
    matched == joins -> "Found the repeated part at every join."
    matched == 0 -> "Nothing repeats, so every screenshot is kept whole. Switch this off to trim them yourself."
    else -> "Found the repeated part at $matched of $joins joins. The others are kept whole."
}

private fun fullPlan(parts: List<StitchPart>) = planStitch(parts, workingPixelLimit(), TALLEST_RESULT)

private fun CoroutineScope.stitch(settings: StitchSettings, profileOf: (PickedPhoto) -> RowProfile): Stitch {
    val photos = settings.photos
    val cutTop = IntArray(photos.size)
    val cutBottom = IntArray(photos.size)
    var matched = 0
    if (settings.findRepeats) {
        var upper: RowProfile? = null
        photos.forEachIndexed { index, photo ->
            ensureActive()
            val lower = profileOf(photo)
            val overlap = upper?.let { findOverlap(it, lower) }
            if (overlap != null) {
                matched++
                // Very tall pictures are compared at a smaller size.
                val scale = photo.size.height / lower.rows.toFloat()
                cutBottom[index - 1] = (overlap.cutUpperBottom * scale).roundToInt()
                cutTop[index] = (overlap.cutLowerTop * scale).roundToInt()
            }
            upper = lower
        }
    } else {
        photos.forEachIndexed { index, photo ->
            if (index > 0) cutTop[index] = (photo.size.height * settings.trimTop).roundToInt()
            if (index < photos.lastIndex) cutBottom[index] = (photo.size.height * settings.trimBottom).roundToInt()
        }
    }
    val parts = photos.mapIndexed { index, photo -> StitchPart(photo.size, cutTop[index], cutBottom[index]) }
    val plan = planStitch(parts, maxPixels = 4_000_000, maxHeight = TALLEST_PREVIEW)
    return Stitch(parts, matched, drawStitch(plan, parts) { photos[it].preview })
}

private const val PROFILE_COLUMNS = 24

private fun readProfile(context: Context, photo: PickedPhoto): RowProfile {
    val bitmap = decodeUpright(context.contentResolver, photo.uri, workingPixelLimit()).bitmap
    val columns = minOf(PROFILE_COLUMNS, bitmap.width)
    val luma = ByteArray(bitmap.height * columns)
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
        for (column in 0 until columns) {
            val from = column * row.size / columns
            val to = (column + 1) * row.size / columns
            var sum = 0
            for (x in from until to) {
                val pixel = row[x]
                sum += (pixel shr 16 and 0xFF) * 3 + (pixel shr 8 and 0xFF) * 6 + (pixel and 0xFF)
            }
            luma[y * columns + column] = (sum / (10 * (to - from))).toByte()
        }
    }
    val rows = bitmap.height
    bitmap.recycle()
    return RowProfile(rows, columns, luma)
}

private fun stitchItem(context: Context, photos: List<PickedPhoto>, parts: List<StitchPart>, plan: StitchPlan): ExportItem {
    val format = if (photos.all { it.mimeType == "image/jpeg" }) PictureFormat.JPEG else PictureFormat.PNG
    return ExportItem("stitched_screenshots.${format.extension}", format.mimeType) { out ->
        val result = drawStitch(plan, parts, close = Bitmap::recycle) { index ->
            decodeUpright(context.contentResolver, photos[index].uri, workingPixelLimit()).bitmap
        }
        result.encodeTo(out, format)
        result.recycle()
    }
}

private fun drawStitch(
    plan: StitchPlan,
    parts: List<StitchPart>,
    close: (Bitmap) -> Unit = {},
    open: (Int) -> Bitmap,
): Bitmap {
    val result = Bitmap.createBitmap(plan.size.width, plan.size.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    plan.slots.forEachIndexed { index, slot ->
        val part = parts[index]
        if (slot.height > 0 && part.rows > 0) {
            val bitmap = open(index)
            val scale = bitmap.height.toFloat() / part.size.height
            val from = Rect(
                0,
                (part.cutTop * scale).roundToInt(),
                bitmap.width,
                ((part.size.height - part.cutBottom) * scale).roundToInt(),
            )
            canvas.drawBitmap(bitmap, from, Rect(0, slot.top, plan.size.width, slot.top + slot.height), paint)
            close(bitmap)
        }
    }
    return result
}
