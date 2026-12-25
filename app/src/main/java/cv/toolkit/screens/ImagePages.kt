package cv.toolkit.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import cv.toolkit.ui.components.AppCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Shared by Image to PDF and Slides to PDF: a list of pictures, one per page.

/** Part of a picture that is kept, as fractions of its width and height. */
internal data class CropBox(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val isWhole: Boolean get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f
}

/** [crop] is measured on the picture after [rotation] (clockwise degrees). */
internal data class PageImage(
    val id: Long,
    val uri: Uri,
    val name: String,
    val rotation: Int = 0,
    val crop: CropBox = CropBox(),
)

/** A quarter turn clockwise. The crop turns with the picture. */
internal fun PageImage.turned(): PageImage = copy(rotation = (rotation + 90) % 360, crop = crop.turned())

internal fun CropBox.turned() = CropBox(left = 1f - bottom, top = left, right = 1f - top, bottom = right)

internal enum class ImageFit(val label: String, val help: String) {
    FIT("Fit", "Shows the whole picture, as large as the page allows."),
    FILL("Fill", "Covers the page. Edges that don't fit are cut off."),
    ORIGINAL("Original", "Small pictures keep their size. Large ones are fitted to the page."),
}

/** Page in points (1/72 inch). [quality] is the JPEG quality of the pictures in the file. */
internal data class PageLayout(
    val width: Int,
    val height: Int,
    val margin: Int,
    val fit: ImageFit,
    val quality: Int = 92,
    val numbers: Boolean = false,
)

/** Where a picture goes on its page, in points from the top left corner. */
internal data class Placement(val x: Float, val y: Float, val width: Float, val height: Float)

internal fun placeImage(imageWidth: Int, imageHeight: Int, layout: PageLayout): Placement {
    val areaWidth = max(1f, (layout.width - 2 * layout.margin).toFloat())
    val areaHeight = max(1f, (layout.height - 2 * layout.margin).toFloat())
    val fitted = min(areaWidth / imageWidth, areaHeight / imageHeight)
    val scale = when (layout.fit) {
        ImageFit.FIT -> fitted
        ImageFit.FILL -> max(areaWidth / imageWidth, areaHeight / imageHeight)
        ImageFit.ORIGINAL -> min(1f, fitted)
    }
    val width = imageWidth * scale
    val height = imageHeight * scale
    return Placement((layout.width - width) / 2f, (layout.height - height) / 2f, width, height)
}

// ─── Reading pictures ───────────────────────────────────────────────────────

/** Largest power of two that still leaves the longer side at [maxSide] or more, within 16 megapixels. */
internal fun sampleSizeFor(width: Int, height: Int, maxSide: Int): Int {
    var sample = 1
    while (max(width, height) / (sample * 2) >= maxSide) sample *= 2
    while (width.toLong() * height / (sample.toLong() * sample) > 16_000_000L) sample *= 2
    return sample
}

/** [width] and [height] are the full size of the picture after turning and cropping. */
internal class LoadedPageImage(val bitmap: Bitmap, val width: Int, val height: Int)

/** Upright, turned and cropped picture with its longer side at most [maxSide] pixels. Call off the main thread. */
internal fun loadPageImage(context: Context, image: PageImage, maxSide: Int, crop: CropBox = image.crop): LoadedPageImage {
    val resolver = context.contentResolver
    fun open() = resolver.openInputStream(image.uri) ?: throw FileNotFoundException()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) throw ToolException("“${image.name}” isn't a picture this phone can read. Remove it and try again.")

    val exif = runCatching { open().use { ExifInterface(it) } }.getOrNull()
    val degrees = (exif?.rotationDegrees ?: 0) + image.rotation
    val kept = min(crop.right - crop.left, crop.bottom - crop.top).coerceIn(0.05f, 1f)
    val wanted = (maxSide / kept).roundToInt()
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, wanted) }
    val decoded = open().use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw ToolException("“${image.name}” isn't a picture this phone can read. Remove it and try again.")

    val matrix = Matrix().apply {
        if (exif?.isFlipped == true) postScale(-1f, 1f)
        postRotate(degrees.toFloat())
        val shrink = wanted.toFloat() / max(decoded.width, decoded.height)
        if (shrink < 1f) postScale(shrink, shrink)
    }
    val upright = if (matrix.isIdentity) decoded else {
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also { if (it !== decoded) decoded.recycle() }
    }

    val sideways = degrees % 180 != 0
    val fullWidth = if (sideways) bounds.outHeight else bounds.outWidth
    val fullHeight = if (sideways) bounds.outWidth else bounds.outHeight
    if (crop.isWhole) return LoadedPageImage(upright, fullWidth, fullHeight)

    val x = (crop.left * upright.width).toInt().coerceIn(0, upright.width - 1)
    val y = (crop.top * upright.height).toInt().coerceIn(0, upright.height - 1)
    val width = ((crop.right - crop.left) * upright.width).roundToInt().coerceIn(1, upright.width - x)
    val height = ((crop.bottom - crop.top) * upright.height).roundToInt().coerceIn(1, upright.height - y)
    val cropped = Bitmap.createBitmap(upright, x, y, width, height)
    if (cropped !== upright) upright.recycle()
    return LoadedPageImage(
        cropped,
        ((crop.right - crop.left) * fullWidth).roundToInt().coerceAtLeast(1),
        ((crop.bottom - crop.top) * fullHeight).roundToInt().coerceAtLeast(1),
    )
}

/** JPEG has no transparency, so see-through parts become white like the page. */
internal fun jpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
    val opaque = if (!bitmap.hasAlpha()) bitmap else {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
            AndroidCanvas(it).apply {
                drawColor(AndroidColor.WHITE)
                drawBitmap(bitmap, 0f, 0f, null)
            }
        }
    }
    val bytes = ByteArrayOutputStream().also { opaque.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    if (opaque !== bitmap) opaque.recycle()
    return bytes
}

// ─── Writing the PDF ────────────────────────────────────────────────────────

/**
 * One page per picture. The pictures go in as JPEG data: Android's own PdfDocument stores them
 * uncompressed, which made files many times larger and the quality setting useless.
 */
internal suspend fun writeImagesPdf(
    context: Context,
    images: List<PageImage>,
    layout: PageLayout,
    target: File,
    onPage: (Int) -> Unit,
) {
    PDFBoxResourceLoader.init(context.applicationContext)
    // 300 dots per inch on the longer side of the page, within what a phone can hold in memory.
    val maxSide = (max(layout.width, layout.height) / 72f * 300f).roundToInt().coerceIn(1000, 4000)
    PDDocument(pdfMemory()).use { document ->
        images.forEachIndexed { index, image ->
            currentCoroutineContext().ensureActive()
            onPage(index)
            val loaded = loadPageImage(context, image, maxSide)
            val place = placeImage(loaded.width, loaded.height, layout)
            val bytes = try {
                jpegBytes(loaded.bitmap, layout.quality)
            } finally {
                loaded.bitmap.recycle()
            }
            val page = PDPage(PDRectangle(layout.width.toFloat(), layout.height.toFloat()))
            document.addPage(page)
            val picture = JPEGFactory.createFromByteArray(document, bytes)
            PDPageContentStream(document, page).use { content ->
                content.saveGraphicsState()
                val margin = layout.margin.toFloat()
                content.addRect(margin, margin, layout.width - 2 * margin, layout.height - 2 * margin)
                content.clip()
                // PDF pages count upwards from the bottom edge.
                content.drawImage(picture, place.x, layout.height - place.y - place.height, place.width, place.height)
                content.restoreGraphicsState()
                if (layout.numbers) {
                    val text = "${index + 1}"
                    val size = layout.height * NUMBER_SIZE
                    val width = PDType1Font.HELVETICA.getStringWidth(text) / 1000f * size
                    content.beginText()
                    content.setFont(PDType1Font.HELVETICA, size)
                    content.newLineAtOffset((layout.width - width) / 2f, layout.height * NUMBER_BOTTOM)
                    content.showText(text)
                    content.endText()
                }
            }
        }
        currentCoroutineContext().ensureActive()
        document.save(target)
    }
}

/** Height and distance from the bottom edge of page numbers, as a share of the page height. */
private const val NUMBER_SIZE = 0.03f
private const val NUMBER_BOTTOM = 0.02f

// ─── On screen ──────────────────────────────────────────────────────────────

private val thumbnails = object : LruCache<String, LoadedPageImage>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: LoadedPageImage) = value.bitmap.byteCount
}

private class PictureState(val image: LoadedPageImage?, val loading: Boolean)

@Composable
private fun rememberPicture(image: PageImage, maxSide: Int): PictureState {
    val context = LocalContext.current
    val key = "${image.uri}/${image.rotation}/${image.crop}/$maxSide"
    val state by produceState(PictureState(thumbnails.get(key), true), key) {
        value = PictureState(thumbnails.get(key), true)
        if (value.image == null) {
            val loaded = withContext(Dispatchers.IO) { runCatching { loadPageImage(context, image, maxSide) }.getOrNull() }
            if (loaded != null) thumbnails.put(key, loaded)
            value = PictureState(loaded, false)
        }
    }
    return state
}

/** Row of the list: picture, name, a menu for changes and a handle to reorder. */
@Composable
internal fun PageImageRow(
    image: PageImage,
    number: Int,
    reorder: ReorderState,
    enabled: Boolean,
    onMove: (Int) -> Unit,
    onRotate: () -> Unit,
    onRemove: () -> Unit,
    onCrop: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val picture = rememberPicture(image, 256)
    AppCard(Modifier.fillMaxWidth().reorderable(reorder, image.id)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val loaded = picture.image
                if (loaded != null) {
                    Image(loaded.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else if (!picture.loading) {
                    Icon(Icons.Filled.BrokenImage, "This picture can't be shown", tint = MaterialTheme.colorScheme.outline)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(image.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(
                    listOfNotNull(
                        "Page $number",
                        "turned ${image.rotation}°".takeIf { image.rotation != 0 },
                        "cropped".takeIf { !image.crop.isWhole },
                    ).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }, enabled = enabled) { Icon(Icons.Filled.MoreVert, "Change ${image.name}", Modifier.size(20.dp)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Rotate") }, { menu = false; onRotate() })
                    if (onCrop != null) DropdownMenuItem({ Text("Crop") }, { menu = false; onCrop() })
                    DropdownMenuItem({ Text("Remove") }, { menu = false; onRemove() })
                }
            }
            ReorderHandle(reorder, image.id, onMoveUp = { onMove(-1) }, onMoveDown = { onMove(1) })
        }
    }
}

/** The pages as they will be in the file, drawn from smaller copies of the pictures. */
@Composable
internal fun PagePreviews(images: List<PageImage>, layout: PageLayout, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { images.size }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp),
            pageSpacing = 16.dp,
        ) { index ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PagePreview(images[index], index + 1, layout)
            }
        }
        Text(
            "Page ${pager.currentPage + 1} of ${images.size}",
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun PagePreview(image: PageImage, number: Int, layout: PageLayout) {
    val picture = rememberPicture(image, 1024)
    val bitmap = remember(picture.image) { picture.image?.bitmap?.asImageBitmap() }
    val measurer = rememberTextMeasurer()
    Canvas(
        Modifier
            .aspectRatio(layout.width.toFloat() / layout.height)
            .background(Color.White)
            .semantics { contentDescription = "Page $number, ${image.name}" },
    ) {
        val scale = size.width / layout.width
        val loaded = picture.image
        if (loaded != null && bitmap != null) {
            val place = placeImage(loaded.width, loaded.height, layout)
            val margin = layout.margin * scale
            clipRect(margin, margin, size.width - margin, size.height - margin) {
                drawImage(
                    bitmap,
                    dstOffset = IntOffset((place.x * scale).roundToInt(), (place.y * scale).roundToInt()),
                    dstSize = IntSize((place.width * scale).roundToInt().coerceAtLeast(1), (place.height * scale).roundToInt().coerceAtLeast(1)),
                )
            }
        }
        if (layout.numbers) {
            val text = measurer.measure(
                "$number",
                TextStyle(color = Color.Black, fontSize = (size.height * NUMBER_SIZE).toSp()),
            )
            drawText(
                text,
                topLeft = Offset((size.width - text.size.width) / 2f, size.height * (1f - NUMBER_BOTTOM) - text.size.height),
            )
        }
    }
}

/** Turns picked files into pages with new ids. */
internal suspend fun pageImagesOf(context: Context, uris: List<Uri>, firstId: Long): List<PageImage> = withContext(Dispatchers.IO) {
    uris.mapIndexed { index, uri -> PageImage(firstId + index, uri, displayNameOf(context, uri) ?: "Image ${firstId + index + 1}") }
}
