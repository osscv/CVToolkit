package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ComparePictures
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.ImageExporter
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.LONGEST_OUTPUT
import cv.toolkit.imaging.LoadedImage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoList
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PhotoStripCard
import cv.toolkit.imaging.PhotosStep
import cv.toolkit.imaging.PickedPhoto
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.PixelField
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.SizeChangeCard
import cv.toolkit.imaging.SizeFields
import cv.toolkit.imaging.Thumbnail
import cv.toolkit.imaging.decodePreview
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.describeImageProblem
import cv.toolkit.imaging.describeSizeChange
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.encodedAs
import cv.toolkit.imaging.formatBytes
import cv.toolkit.imaging.imageWork
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.parseOutputSize
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoList
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.imaging.resizedTo
import cv.toolkit.imaging.workingPixelLimit
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private val outputFormats = listOf(PictureFormat.JPEG, PictureFormat.PNG, PictureFormat.WEBP)

private enum class ResizeMode(val label: String) {
    ORIGINAL("Original size"),
    PERCENT("Percent"),
    EXACT("Width and height"),
    LONGEST("Longest side"),
}

private data class CompressSettings(
    val format: PictureFormat,
    val quality: Int,
    val mode: ResizeMode,
    val percent: Int,
    val exact: PixelSize?,
    val keepShape: Boolean,
    val longest: Int?,
) {
    /** Null while the typed size is not usable. [available] is what could be opened of the [original]. */
    fun sizeFor(original: PixelSize, available: PixelSize): PixelSize? = when (mode) {
        ResizeMode.ORIGINAL -> available
        ResizeMode.PERCENT -> original.scaledBy(percent / 100.0).fitLongest(available.longest)
        ResizeMode.EXACT -> if (exact != null && keepShape) original.fitInside(exact) else exact
        ResizeMode.LONGEST -> longest?.let { original.fitLongest(it).fitLongest(available.longest) }
    }
}

private class Compressed(val size: PixelSize, val bytes: Long, val preview: Bitmap?, val item: ExportItem)

private class BatchResult(val photo: PickedPhoto, val bytes: Long?, val item: ExportItem?, val problem: String?)

@Composable
fun CompressImageScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    val list = rememberPhotoList()
    var several by rememberSaveable { mutableStateOf(false) }

    var format by rememberSaveable { mutableStateOf(PictureFormat.JPEG) }
    var quality by rememberSaveable { mutableFloatStateOf(80f) }
    var mode by rememberSaveable { mutableStateOf(ResizeMode.ORIGINAL) }
    var percent by rememberSaveable { mutableIntStateOf(50) }
    var width by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    var keepShape by rememberSaveable { mutableStateOf(true) }
    var longest by rememberSaveable { mutableStateOf("1920") }

    val image = source.image
    LaunchedEffect(image) {
        if (image != null) {
            width = image.original.width.toString()
            height = image.original.height.toString()
        }
    }
    val longestSide = longest.toIntOrNull()?.takeIf { it in 1..LONGEST_OUTPUT }
    val settings = CompressSettings(
        format,
        quality.roundToInt(),
        mode,
        percent,
        parseOutputSize(width, height),
        keepShape,
        longestSide,
    )

    ImageToolPage(stringResource(R.string.compress_image_title), { navController.popBackStack() }, exporter) {
        PillTabs(listOf(false, true), several, onSelect = { several = it }) { if (it) "Several photos" else "One photo" }

        val options = @Composable {
            SectionCard {
                PillTabs(outputFormats, format, onSelect = { format = it }) { it.label }
                if (format.hasQuality) {
                    AppSlider(
                        "Quality",
                        quality,
                        onValueChange = { quality = it },
                        valueText = "${quality.roundToInt()}%",
                        valueRange = 1f..100f,
                    )
                } else {
                    Text(
                        "PNG loses no detail, so only a smaller size makes the file much smaller.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ChipSelector(ResizeMode.entries, mode, onSelect = { mode = it }) { it.label }
                when (mode) {
                    ResizeMode.ORIGINAL -> Unit
                    ResizeMode.PERCENT -> PillTabs(listOf(25, 50, 75), percent, onSelect = { percent = it }) { "$it%" }
                    ResizeMode.EXACT -> SizeFields(
                        width,
                        height,
                        shape = if (several) null else image?.original,
                        keepShape = keepShape,
                        onSizeChange = { newWidth, newHeight ->
                            width = newWidth
                            height = newHeight
                        },
                        onKeepShapeChange = { keepShape = it },
                        keepShapeNote = if (several) "Each photo is made to fit inside this size" else null,
                    )
                    ResizeMode.LONGEST -> PixelField(
                        "Longest side",
                        longest,
                        isError = longestSide == null,
                        imeAction = ImeAction.Done,
                        supportingText = if (longestSide == null) "Use 1 to $LONGEST_OUTPUT" else "Smaller photos keep their size",
                    ) { longest = it }
                }
            }
        }

        if (several) {
            PhotosStep(list, "Choose photos", "All of them get the same settings")
            if (list.photos.isNotEmpty()) {
                PhotoStripCard(list)
                options()
                BatchSection(list, settings, exporter)
            }
        } else {
            PhotoStep(source, "Make the file smaller with less quality or fewer pixels")
            if (image != null) {
                val result = rememberComputed(image, settings, settleMs = 80) { compress(image, it) }
                PhotoCard(source, image) { ComparePictures(image.preview, result.value?.preview, "Compressed") }
                options()
                result.problem?.let { ErrorCard(it) }
                SizeChangeCard(
                    before = image.fileSize,
                    after = result.value?.bytes,
                    beforeLabel = image.original.label,
                    afterLabel = result.value?.size?.label ?: "Compressed",
                    busy = !result.upToDate,
                )
                SaveShareRow(exporter, result.current?.item)
            }
        }
    }
}

@Composable
private fun BatchSection(list: PhotoList, settings: CompressSettings, exporter: ImageExporter) {
    val context = LocalContext.current
    val photos = list.photos.toList()
    var running by remember(photos, settings) { mutableStateOf(false) }
    val results = remember(photos, settings) { mutableStateListOf<BatchResult>() }
    val folder = remember { File(context.cacheDir, "compressed/${UUID.randomUUID()}") }
    DisposableEffect(folder) { onDispose { folder.deleteRecursively() } }

    LaunchedEffect(photos, settings, running) {
        if (!running) return@LaunchedEffect
        for (photo in photos.drop(results.size)) {
            results += imageWork { compressToFile(context, photo, settings, folder) }
                .getOrElse { BatchResult(photo, null, null, describeImageProblem(it)) }
        }
        running = false
    }

    if (results.isNotEmpty()) {
        SectionCard(title = if (running) "${results.size} of ${photos.size}" else batchSummary(results)) {
            if (running) ProgressBar(results.size / photos.size.toFloat())
            results.forEachIndexed { index, result ->
                if (index > 0) RowDivider(Modifier.padding(start = 62.dp))
                BatchRow(result)
            }
        }
    }

    val finished = results.mapNotNull { it.item }
    when {
        running -> ActionButton(
            "Stop",
            onClick = { running = false },
            modifier = Modifier.fillMaxWidth(),
            tone = ActionTone.DANGER,
            icon = Icons.Filled.Stop,
        )
        results.size < photos.size -> {
            val usable = settings.sizeFor(photos.first().size, photos.first().size) != null
            ActionButton(
                if (results.isEmpty()) "Compress all" else "Continue",
                onClick = { running = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = usable && list.pending == 0,
            )
        }
        finished.isNotEmpty() -> SaveShareRow(exporter, finished, saveText = "Save all")
    }
}

@Composable
private fun BatchRow(result: BatchResult) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Thumbnail(result.photo.preview, null)
        Column(Modifier.weight(1f)) {
            Text(
                result.photo.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                if (result.bytes == null) {
                    result.problem.orEmpty()
                } else {
                    "${formatBytes(result.photo.fileSize)} → ${formatBytes(result.bytes)}, " +
                        describeSizeChange(result.photo.fileSize, result.bytes).lowercase()
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (result.bytes == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun batchSummary(results: List<BatchResult>): String {
    val done = results.filter { it.bytes != null }
    if (done.isEmpty()) return "Nothing could be compressed"
    val before = done.sumOf { it.photo.fileSize }
    val after = done.sumOf { it.bytes ?: 0 }
    return "${formatBytes(before)} → ${formatBytes(after)}, ${describeSizeChange(before, after).lowercase()}"
}

private fun compress(image: LoadedImage, settings: CompressSettings): Compressed? {
    val size = settings.sizeFor(image.original, image.size) ?: return null
    val resized = image.bitmap.resizedTo(size)
    val file = resized.encodedAs(settings.format, settings.quality)
    if (resized !== image.bitmap) resized.recycle()
    return Compressed(
        size,
        file.size.toLong(),
        decodePreview(file, size),
        ExportItem(compressedName(image.name, settings), settings.format.mimeType, file),
    )
}

/** Results of a batch wait on disk, since dozens of them would not fit in memory. */
private fun compressToFile(
    context: Context,
    photo: PickedPhoto,
    settings: CompressSettings,
    folder: File,
): BatchResult {
    val opened = decodeUpright(context.contentResolver, photo.uri, workingPixelLimit()).bitmap
    val size = checkNotNull(settings.sizeFor(photo.size, PixelSize(opened.width, opened.height)))
    val resized = opened.resizedTo(size)
    if (resized !== opened) opened.recycle()
    folder.mkdirs()
    val file = File(folder, UUID.randomUUID().toString())
    file.outputStream().buffered().use { resized.encodeTo(it, settings.format, settings.quality) }
    resized.recycle()
    val item = ExportItem(compressedName(photo.name, settings), settings.format.mimeType) { out ->
        file.inputStream().use { it.copyTo(out) }
    }
    return BatchResult(photo, file.length(), item, null)
}

private fun compressedName(original: String, settings: CompressSettings) =
    outputName(original, "compressed", settings.format.extension)
