package cv.toolkit.screens

import android.content.ContentResolver
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotosStep
import cv.toolkit.imaging.PickedPhoto
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.Thumbnail
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.encodeTo
import cv.toolkit.imaging.formatBytes
import cv.toolkit.imaging.formatForEdited
import cv.toolkit.imaging.open
import cv.toolkit.imaging.outputName
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoList
import cv.toolkit.imaging.stripMetadata
import cv.toolkit.imaging.workingPixelLimit
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.extendedColors
import java.io.ByteArrayInputStream
import java.io.OutputStream

private val privateTags = listOf(
    ExifInterface.TAG_MAKE,
    ExifInterface.TAG_MODEL,
    ExifInterface.TAG_SOFTWARE,
    ExifInterface.TAG_LENS_MAKE,
    ExifInterface.TAG_LENS_MODEL,
    ExifInterface.TAG_DATETIME,
    ExifInterface.TAG_DATETIME_ORIGINAL,
    ExifInterface.TAG_DATETIME_DIGITIZED,
    ExifInterface.TAG_GPS_LATITUDE,
    ExifInterface.TAG_GPS_LONGITUDE,
    ExifInterface.TAG_GPS_ALTITUDE,
    ExifInterface.TAG_GPS_TIMESTAMP,
    ExifInterface.TAG_GPS_DATESTAMP,
    ExifInterface.TAG_EXPOSURE_TIME,
    ExifInterface.TAG_F_NUMBER,
    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
    ExifInterface.TAG_FOCAL_LENGTH,
    ExifInterface.TAG_FLASH,
    ExifInterface.TAG_WHITE_BALANCE,
    ExifInterface.TAG_METERING_MODE,
    ExifInterface.TAG_EXPOSURE_PROGRAM,
    ExifInterface.TAG_ARTIST,
    ExifInterface.TAG_COPYRIGHT,
    ExifInterface.TAG_IMAGE_DESCRIPTION,
    ExifInterface.TAG_USER_COMMENT,
)

/** Formats [stripMetadata] can clean without touching the picture itself. */
private val editedInPlace = setOf("image/jpeg", "image/png", "image/webp")

private data class PhotoMetadata(val entries: Int, val hasLocation: Boolean)

@Composable
fun ExifRemoverScreen(navController: NavController) {
    val context = LocalContext.current
    val exporter = rememberImageExporter()
    val list = rememberPhotoList(previewPixels = 60_000)
    val photos = list.photos.toList()
    // Read again for the whole list when it changes; each file takes a few milliseconds.
    val metadata = rememberComputed(Unit, photos) { all -> all.associateWith { readMetadata(context.contentResolver, it) } }

    ImageToolPage(stringResource(R.string.exif_remover_title), { navController.popBackStack() }, exporter) {
        PhotosStep(list, "Choose photos", "Save copies without location, camera and date")
        if (photos.isNotEmpty()) {
            SectionCard(
                title = if (photos.size == 1) "1 photo" else "${photos.size} photos",
                trailing = {
                    IconButton(onClick = list::replace) { Icon(Icons.Filled.PhotoLibrary, "Choose other photos", Modifier.size(20.dp)) }
                },
            ) {
                photos.forEachIndexed { index, photo ->
                    if (index > 0) RowDivider(Modifier.padding(start = 62.dp))
                    PhotoRow(photo, metadata.value?.get(photo))
                }
                if (list.pending > 0) Hint("Opening ${list.pending} more")
            }
            Hint(
                if (photos.all { it.mimeType in editedInPlace }) {
                    "The originals stay as they are. The copies have the same quality."
                } else {
                    "The originals stay as they are. HEIC and similar photos are saved as JPEG."
                },
            )
            val items = remember(photos) { photos.map { cleanCopy(context, it) } }
            SaveShareRow(
                exporter,
                if (list.pending == 0) items else emptyList(),
                saveText = if (photos.size == 1) "Save" else "Save all",
            )
        }
    }
}

@Composable
private fun PhotoRow(photo: PickedPhoto, metadata: PhotoMetadata?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Thumbnail(photo.preview, null)
        Column(Modifier.weight(1f)) {
            Text(
                photo.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Hint(
                formatBytes(photo.fileSize) + when (metadata?.entries) {
                    null -> ""
                    0 -> ", no details found"
                    1 -> ", 1 detail to remove"
                    else -> ", ${metadata.entries} details to remove"
                },
            )
        }
        if (metadata?.hasLocation == true) StatusBadge("Location", extendedColors.warning, showDot = false)
    }
}

private fun readMetadata(resolver: ContentResolver, photo: PickedPhoto): PhotoMetadata = runCatching {
    val exif = resolver.open(photo.uri).use { ExifInterface(it) }
    PhotoMetadata(privateTags.count { exif.getAttribute(it) != null }, exif.latLong != null)
}.getOrDefault(PhotoMetadata(0, false))

private fun cleanCopy(context: Context, photo: PickedPhoto): ExportItem {
    val format = when (photo.mimeType) {
        "image/jpeg" -> PictureFormat.JPEG
        "image/png" -> PictureFormat.PNG
        "image/webp" -> PictureFormat.WEBP
        else -> formatForEdited(photo.mimeType, transparent = false)
    }
    return ExportItem(outputName(photo.name, "clean", format.extension), format.mimeType) { out ->
        writeClean(context.contentResolver, photo, format, out)
    }
}

private fun writeClean(resolver: ContentResolver, photo: PickedPhoto, format: PictureFormat, out: OutputStream) {
    val file = resolver.open(photo.uri).use { it.readBytes() }
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(file)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    val clean = stripMetadata(file, orientation)
    if (clean != null) {
        out.write(clean)
    } else {
        decodeUpright(resolver, photo.uri, workingPixelLimit()).bitmap.encodeTo(out, format)
    }
}
