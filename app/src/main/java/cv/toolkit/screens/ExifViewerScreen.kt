package cv.toolkit.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.BusyCard
import cv.toolkit.imaging.CopyShareActions
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.Thumbnail
import cv.toolkit.imaging.altitudeText
import cv.toolkit.imaging.apertureText
import cv.toolkit.imaging.coordinateText
import cv.toolkit.imaging.decodeUpright
import cv.toolkit.imaging.exifDateText
import cv.toolkit.imaging.exposureProgramText
import cv.toolkit.imaging.exposureText
import cv.toolkit.imaging.flashText
import cv.toolkit.imaging.focalLengthText
import cv.toolkit.imaging.formatBytes
import cv.toolkit.imaging.meteringText
import cv.toolkit.imaging.open
import cv.toolkit.imaging.orientationText
import cv.toolkit.imaging.pictureTypeName
import cv.toolkit.imaging.queryFile
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.resolutionText
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.SectionCard

private class ExifSection(val title: String, val rows: List<Pair<String, String>>)

private class ExifReport(
    val name: String,
    val details: String,
    val thumbnail: Bitmap,
    val sections: List<ExifSection>,
    val place: DoubleArray?,
) {
    fun asText(): String = sections.joinToString("\n\n", prefix = "$name\n$details\n\n") { section ->
        section.title + "\n" + section.rows.joinToString("\n") { (label, value) -> "$label: $value" }
    }
}

@Composable
fun ExifViewerScreen(navController: NavController) {
    val context = LocalContext.current
    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // The document picker hands over the untouched file; the photo picker removes the location.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) uri = picked
    }
    fun pick() {
        try {
            picker.launch(arrayOf("image/*"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "This phone has no file manager to choose with.", Toast.LENGTH_LONG).show()
        }
    }
    val result = rememberComputed(uri, Unit) { uri?.let { readReport(context, it) } }
    val report = result.value

    ImageToolPage(
        stringResource(R.string.exif_viewer_title),
        { navController.popBackStack() },
        actions = {
            if (report != null && report.sections.isNotEmpty()) CopyShareActions(report.asText())
        },
    ) {
        result.problem?.let { ErrorCard(it) }
        if (report == null) {
            if (uri != null && result.problem == null) {
                BusyCard("Reading the photo")
            } else {
                PickCard(
                    Icons.Filled.AddPhotoAlternate,
                    "Choose a photo",
                    onClick = ::pick,
                    subtitle = "See when, where and how it was taken",
                )
            }
        } else {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(report.thumbnail, null, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            report.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                        Text(
                            report.details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = ::pick) { Icon(Icons.Filled.PhotoLibrary, "Choose another photo", Modifier.size(20.dp)) }
                }
            }
            if (report.sections.isEmpty()) {
                SectionCard(title = "No details stored") {
                    Text(
                        "Screenshots have none, and messaging apps usually remove them from photos.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            report.sections.forEach { section ->
                SectionCard(title = section.title) {
                    section.rows.forEach { (label, value) -> InfoRow(label, value) }
                    if (section.title == LOCATION && report.place != null) {
                        ActionButton(
                            "Open in maps",
                            onClick = { context.openMap(report.place[0], report.place[1]) },
                            modifier = Modifier.fillMaxWidth(),
                            tone = ActionTone.SECONDARY,
                        )
                    }
                }
            }
        }
    }
}

private const val LOCATION = "Location"

private fun Context.openMap(latitude: Double, longitude: Double) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, "geo:$latitude,$longitude?q=$latitude,$longitude".toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "This phone has no maps app.", Toast.LENGTH_LONG).show()
    }
}

private fun readReport(context: Context, uri: Uri): ExifReport {
    val resolver = context.contentResolver
    val file = queryFile(resolver, uri)
    val picture = decodeUpright(resolver, uri, maxPixels = 100_000)
    val exif = resolver.open(uri).use { ExifInterface(it) }
    val type = pictureTypeName(picture.mimeType, file.name)
    return ExifReport(
        file.name,
        "$type · ${picture.original.label} · ${formatBytes(file.size)}",
        picture.bitmap,
        exifSections(exif),
        exif.latLong,
    )
}

private fun exifSections(exif: ExifInterface): List<ExifSection> {
    fun text(tag: String) = exif.getAttribute(tag)?.trim { it <= ' ' }?.ifEmpty { null }
    fun section(title: String, vararg rows: Pair<String, String?>) =
        ExifSection(title, rows.mapNotNull { (label, value) -> value?.let { label to it } })

    val resolutionUnit = exif.getAttributeInt(ExifInterface.TAG_RESOLUTION_UNIT, 2)
    val place = exif.latLong
    return listOf(
        section(
            "Camera",
            "Make" to text(ExifInterface.TAG_MAKE),
            "Model" to text(ExifInterface.TAG_MODEL),
            "Lens make" to text(ExifInterface.TAG_LENS_MAKE),
            "Lens" to text(ExifInterface.TAG_LENS_MODEL),
            "Software" to text(ExifInterface.TAG_SOFTWARE),
        ),
        section(
            "Settings",
            "Exposure time" to exposureText(text(ExifInterface.TAG_EXPOSURE_TIME)),
            "Aperture" to apertureText(text(ExifInterface.TAG_F_NUMBER)),
            "ISO" to text(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
            "Focal length" to focalLengthText(text(ExifInterface.TAG_FOCAL_LENGTH)),
            "35 mm equivalent" to focalLengthText(text(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)),
            "Flash" to flashText(text(ExifInterface.TAG_FLASH)),
            "White balance" to when (text(ExifInterface.TAG_WHITE_BALANCE)) {
                "0" -> "Auto"
                "1" -> "Manual"
                else -> null
            },
            "Metering" to meteringText(text(ExifInterface.TAG_METERING_MODE)),
            "Exposure program" to exposureProgramText(text(ExifInterface.TAG_EXPOSURE_PROGRAM)),
        ),
        section(
            "Date",
            "Taken" to exifDateText(text(ExifInterface.TAG_DATETIME_ORIGINAL)),
            "Digitized" to exifDateText(text(ExifInterface.TAG_DATETIME_DIGITIZED)),
            "Changed" to exifDateText(text(ExifInterface.TAG_DATETIME)),
        ),
        section(
            LOCATION,
            "Latitude" to place?.let { coordinateText(it[0], "N", "S") },
            "Longitude" to place?.let { coordinateText(it[1], "E", "W") },
            "Altitude" to altitudeText(
                text(ExifInterface.TAG_GPS_ALTITUDE),
                exif.getAttributeInt(ExifInterface.TAG_GPS_ALTITUDE_REF, 0),
            ),
            "GPS date" to exifDateText(text(ExifInterface.TAG_GPS_DATESTAMP)),
            "GPS time (UTC)" to text(ExifInterface.TAG_GPS_TIMESTAMP),
        ),
        section(
            "Picture",
            "Orientation" to orientationText(exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)),
            "Horizontal resolution" to resolutionText(text(ExifInterface.TAG_X_RESOLUTION), resolutionUnit),
            "Vertical resolution" to resolutionText(text(ExifInterface.TAG_Y_RESOLUTION), resolutionUnit),
            "Color space" to when (text(ExifInterface.TAG_COLOR_SPACE)) {
                "1" -> "sRGB"
                "65535" -> "Uncalibrated"
                else -> null
            },
        ),
        section(
            "Author",
            "Artist" to text(ExifInterface.TAG_ARTIST),
            "Copyright" to text(ExifInterface.TAG_COPYRIGHT),
            "Description" to text(ExifInterface.TAG_IMAGE_DESCRIPTION),
            "Comment" to text(ExifInterface.TAG_USER_COMMENT),
        ),
    ).filter { it.rows.isNotEmpty() }
}
