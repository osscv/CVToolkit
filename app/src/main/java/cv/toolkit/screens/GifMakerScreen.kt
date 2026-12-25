package cv.toolkit.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.BusyCard
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.FitMode
import cv.toolkit.imaging.GifWriter
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageProblem
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoStripCard
import cv.toolkit.imaging.PhotosStep
import cv.toolkit.imaging.PickedPhoto
import cv.toolkit.imaging.PictureBox
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.describeImageProblem
import cv.toolkit.imaging.flattenedOn
import cv.toolkit.imaging.formatBytes
import cv.toolkit.imaging.imageWork
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.placedIn
import cv.toolkit.imaging.queryFile
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoList
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private const val MOST_VIDEO_FRAMES = 30
private const val PREVIEW_LONGEST = 480

/** Everything a GIF is made from. [frameAt] reads one frame at full size and runs off the main thread. */
private class GifFrames(
    val name: String,
    val size: PixelSize,
    val previews: List<Bitmap>,
    val shapesDiffer: Boolean,
    val openReader: () -> FrameReader,
)

private interface FrameReader : Closeable {
    fun read(index: Int, target: PixelSize): Bitmap
}

private class VideoClip(val frames: GifFrames, val naturalDelay: Int)

private data class GifSettings(val delayMs: Int, val width: Int, val fit: FitMode)

@Composable
fun GifMakerScreen(navController: NavController) {
    val context = LocalContext.current
    val exporter = rememberImageExporter()
    val list = rememberPhotoList(most = 60)
    var fromVideo by rememberSaveable { mutableStateOf(false) }
    var video by remember { mutableStateOf<Uri?>(null) }
    var delayMs by rememberSaveable { mutableFloatStateOf(200f) }
    var width by rememberSaveable { mutableFloatStateOf(480f) }
    var fit by rememberSaveable { mutableStateOf(FitMode.PAD) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) video = it }
    fun pickVideo() {
        try {
            videoPicker.launch("video/*")
        } catch (_: ActivityNotFoundException) {
            exporter.show("This phone has no app to choose videos with.")
        }
    }
    val clip = rememberComputed(video, Unit) { video?.let { openVideo(context, it) } }
    LaunchedEffect(clip.value) { clip.value?.let { delayMs = it.naturalDelay.toFloat() } }

    ImageToolPage(stringResource(R.string.gif_maker_title), { navController.popBackStack() }, exporter) {
        PillTabs(listOf(false, true), fromVideo, onSelect = { fromVideo = it }) { if (it) "Video" else "Photos" }

        val photos = list.photos.toList()
        val frames: GifFrames? = if (fromVideo) {
            clip.problem?.let { ErrorCard(it) }
            if (clip.value == null) {
                if (video != null && clip.problem == null) {
                    BusyCard("Reading the video")
                } else {
                    PickCard(
                        Icons.Filled.VideoLibrary,
                        "Choose a video",
                        onClick = ::pickVideo,
                        subtitle = "Up to $MOST_VIDEO_FRAMES frames, spread over its length",
                    )
                }
            }
            clip.value?.frames
        } else {
            PhotosStep(list, "Choose photos", "Each one becomes a frame, in this order")
            if (photos.isNotEmpty()) PhotoStripCard(list, noun = "frame")
            if (photos.isNotEmpty() && photos.size < 2) Hint("Add at least one more photo.")
            remember(photos) { if (photos.size < 2) null else photoFrames(context, photos) }
        }
        if (frames == null) return@ImageToolPage

        val settings = GifSettings(delayMs.roundToInt(), width.roundToInt(), fit)
        FramesCard(frames, settings, onPickVideo = if (fromVideo) ::pickVideo else null)
        SectionCard {
            AppSlider(
                "Time per frame",
                delayMs,
                onValueChange = { delayMs = it },
                valueText = "${settings.delayMs} ms, ${framesPerSecond(settings.delayMs)} per second",
                valueRange = 50f..1000f,
                steps = 18,
            )
            AppSlider(
                "Width",
                width,
                onValueChange = { width = it },
                valueText = "${settings.width} px",
                valueRange = 160f..800f,
                steps = 7,
            )
            if (frames.shapesDiffer) {
                PillTabs(listOf(FitMode.PAD, FitMode.CROP), fit, onSelect = { fit = it }) {
                    if (it == FitMode.PAD) "Show whole photos" else "Fill the frame"
                }
            }
        }
        CreateSection(frames, settings) { gif ->
            SectionCard {
                InfoRow("Size", gif.size.label)
                InfoRow("File size", formatBytes(gif.bytes))
            }
            SaveShareRow(exporter, gif.item)
        }
    }
}

/** Plays the frames at the chosen speed. */
@Composable
private fun FramesCard(frames: GifFrames, settings: GifSettings, onPickVideo: (() -> Unit)?) {
    val shown = rememberComputed(frames, settings.fit) { fit ->
        val size = frames.size.fitLongest(PREVIEW_LONGEST)
        frames.previews.map { it.placedIn(size, fit, Color.WHITE) }
    }
    val pictures = shown.value ?: return
    var position by remember(frames) { mutableIntStateOf(0) }
    LaunchedEffect(frames, settings.delayMs) {
        while (true) {
            delay(settings.delayMs.toLong())
            position = (position + 1) % frames.previews.size
        }
    }
    SectionCard(
        title = "${pictures.size} frames, ${lengthText(pictures.size * settings.delayMs)}",
        trailing = {
            if (onPickVideo != null) {
                IconButton(onClick = onPickVideo) { Icon(Icons.Filled.VideoLibrary, "Choose another video", Modifier.size(20.dp)) }
            }
        },
    ) {
        PictureBox(pictures[position.coerceAtMost(pictures.lastIndex)], "Animated preview", maxHeight = 280.dp)
    }
}

private class FinishedGif(val size: PixelSize, val bytes: Long, val item: ExportItem)

@Composable
private fun CreateSection(frames: GifFrames, settings: GifSettings, finished: @Composable (FinishedGif) -> Unit) {
    val context = LocalContext.current
    var running by remember(frames, settings) { mutableStateOf(false) }
    var done by remember(frames, settings) { mutableIntStateOf(0) }
    var gif by remember(frames, settings) { mutableStateOf<FinishedGif?>(null) }
    var problem by remember(frames, settings) { mutableStateOf<String?>(null) }
    val folder = remember { File(context.cacheDir, "gif/${UUID.randomUUID()}") }
    DisposableEffect(folder) { onDispose { folder.deleteRecursively() } }

    LaunchedEffect(frames, settings, running) {
        if (!running) return@LaunchedEffect
        val file = File(folder, "${UUID.randomUUID()}.gif")
        val size = PixelSize(settings.width, frames.size.heightFor(settings.width))
        val result = imageWork {
            folder.mkdirs()
            frames.openReader().use { reader ->
                file.outputStream().buffered().use { out ->
                    val writer = GifWriter(out, size.width, size.height)
                    val pixels = IntArray(size.width * size.height)
                    for (index in frames.previews.indices) {
                        ensureActive()
                        val frame = reader.read(index, size).placedIn(size, settings.fit, Color.WHITE)
                        val opaque = if (frame.hasAlpha()) frame.flattenedOn(Color.WHITE) else frame
                        opaque.getPixels(pixels, 0, size.width, 0, 0, size.width, size.height)
                        writer.addFrame(pixels, settings.delayMs)
                        done = index + 1
                    }
                    writer.finish()
                }
            }
        }
        result.onSuccess {
            val item = ExportItem(outputName(frames.name, "animation", "gif"), "image/gif") { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            gif = FinishedGif(size, file.length(), item)
        }.onFailure { problem = describeImageProblem(it) }
        done = 0
        running = false
    }

    problem?.let { ErrorCard(it) }
    val result = gif
    if (running) {
        SectionCard(title = "Frame $done of ${frames.previews.size}") { ProgressBar(done / frames.previews.size.toFloat()) }
        ActionButton(
            "Stop",
            onClick = {
                running = false
                done = 0
            },
            modifier = Modifier.fillMaxWidth(),
            tone = ActionTone.DANGER,
            icon = Icons.Filled.Stop,
        )
    } else if (result == null) {
        ActionButton(
            "Create GIF",
            onClick = {
                problem = null
                running = true
            },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        finished(result)
    }
}

private fun framesPerSecond(delayMs: Int): String =
    String.format(Locale.US, "%.1f", 1000.0 / delayMs).removeSuffix(".0")

private fun lengthText(milliseconds: Int): String =
    String.format(Locale.US, "%.1f", milliseconds / 1000.0).removeSuffix(".0") + " s"

private fun photoFrames(context: Context, photos: List<PickedPhoto>): GifFrames {
    val first = photos.first().size
    return GifFrames(
        name = photos.first().name,
        size = first,
        previews = photos.map { it.preview },
        shapesDiffer = photos.any { first.heightFor(1000) != it.size.heightFor(1000) },
    ) {
        object : FrameReader {
            override fun read(index: Int, target: PixelSize): Bitmap =
                decodeUpright(context.contentResolver, photos[index].uri, maxPixels = target.pixels * 6).bitmap

            override fun close() = Unit
        }
    }
}

// ─── Video ──────────────────────────────────────────────────────────────────

private class VideoReader(context: Context, uri: Uri) : FrameReader {
    private val retriever = MediaMetadataRetriever().apply {
        try {
            setDataSource(context, uri)
        } catch (_: Exception) {
            release()
            throw ImageProblem("The phone can't read this video. Try another one.")
        }
    }
    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
    val count = (durationMs / 100).coerceIn(2, MOST_VIDEO_FRAMES.toLong()).toInt()

    /** A frame about as large as [target], or at its own size on old versions. */
    override fun read(index: Int, target: PixelSize): Bitmap {
        val time = durationMs * 1000 * index / count
        // The exact frame, not the nearest key frame: those are seconds apart and would repeat.
        val option = MediaMetadataRetriever.OPTION_CLOSEST
        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(time, option, target.width, target.height)
        } else {
            retriever.getFrameAtTime(time, option)
        }
        return frame ?: throw ImageProblem("Part of this video can't be read. Try another one.")
    }

    override fun close() = retriever.release()
}

private fun openVideo(context: Context, uri: Uri): VideoClip = VideoReader(context, uri).use { reader ->
    if (reader.durationMs <= 0) throw ImageProblem("This video has no length. Try another one.")
    val box = PixelSize(PREVIEW_LONGEST, PREVIEW_LONGEST)
    val previews = (0 until reader.count).map { index ->
        val frame = reader.read(index, box)
        frame.placedIn(PixelSize(frame.width, frame.height).fitLongest(PREVIEW_LONGEST), FitMode.STRETCH)
    }
    val first = previews.first()
    // Slider steps of 50 ms, as close to the real speed as they get.
    val delay = (reader.durationMs / reader.count / 50.0).roundToInt() * 50
    VideoClip(
        GifFrames(
            name = queryFile(context.contentResolver, uri).name,
            size = PixelSize(first.width, first.height),
            previews = previews,
            shapesDiffer = false,
        ) { VideoReader(context, uri) },
        delay.coerceIn(50, 1000),
    )
}
