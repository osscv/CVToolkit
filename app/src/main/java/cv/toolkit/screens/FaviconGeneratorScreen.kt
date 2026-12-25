package cv.toolkit.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.imaging.ExportItem
import cv.toolkit.imaging.FitMode
import cv.toolkit.imaging.Hint
import cv.toolkit.imaging.ImageToolPage
import cv.toolkit.imaging.PhotoCard
import cv.toolkit.imaging.PhotoStep
import cv.toolkit.imaging.PictureFormat
import cv.toolkit.imaging.PixelSize
import cv.toolkit.imaging.SaveShareRow
import cv.toolkit.imaging.checkerboard
import cv.toolkit.imaging.encodedAs
import cv.toolkit.imaging.placedIn
import cv.toolkit.imaging.rememberComputed
import cv.toolkit.imaging.rememberImageExporter
import cv.toolkit.imaging.rememberPhotoSource
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard

/** Side length in pixels and where it is used. */
private val iconUses = listOf(
    16 to "Browser tab",
    32 to "Browser tab on sharp screens",
    48 to "Windows shortcut",
    64 to "Windows shortcut on sharp screens",
    96 to "Google TV",
    120 to "iPhone home screen",
    128 to "Chrome Web Store",
    144 to "Windows tile",
    152 to "iPad home screen",
    167 to "iPad Pro home screen",
    180 to "Apple touch icon",
    192 to "Android home screen",
    256 to "Opera Speed Dial",
    384 to "Android, sharp screens",
    512 to "Web app install and splash screen",
)

private class FaviconFile(val side: Int, val bitmap: Bitmap, val item: ExportItem)

@Composable
fun FaviconGeneratorScreen(navController: NavController) {
    val exporter = rememberImageExporter()
    val source = rememberPhotoSource()
    var chosen by rememberSaveable { mutableStateOf(listOf(16, 32, 48, 128, 180, 192, 512)) }
    var fit by rememberSaveable { mutableStateOf(FitMode.PAD) }

    ImageToolPage(stringResource(R.string.favicon_generator_title), { navController.popBackStack() }, exporter) {
        PhotoStep(source, "A simple square logo works best", title = "Choose a logo")
        source.image?.let { image ->
            val icons = rememberComputed(image, fit) { mode ->
                iconUses.map { (side, _) -> makeIcon(image.bitmap, side, mode) }
            }
            PhotoCard(source, image)
            if (image.size.width != image.size.height) {
                SectionCard {
                    PillTabs(listOf(FitMode.PAD, FitMode.CROP), fit, onSelect = { fit = it }) { it.label }
                    Hint(
                        if (fit == FitMode.PAD) {
                            "Shows the whole picture with transparent space beside it."
                        } else {
                            "Fills the square and cuts off what sticks out."
                        },
                    )
                }
            }
            SectionCard(
                title = if (chosen.size == 1) "1 size" else "${chosen.size} sizes",
                trailing = {
                    val all = chosen.size == iconUses.size
                    TextButton(onClick = { chosen = if (all) emptyList() else iconUses.map { it.first } }) {
                        Text(if (all) "Select none" else "Select all")
                    }
                },
            ) {
                Column {
                    iconUses.forEachIndexed { index, (side, use) ->
                        SizeRow(side, use, icons.value?.getOrNull(index)?.bitmap, side in chosen) { checked ->
                            chosen = if (checked) chosen + side else chosen - side
                        }
                    }
                }
            }
            icons.problem?.let { ErrorCard(it) }
            SaveShareRow(exporter, icons.current.orEmpty().filter { it.side in chosen }.map { it.item })
        }
    }
}

@Composable
private fun SizeRow(side: Int, use: String, icon: Bitmap?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(PixelSize(side, side).label, style = MaterialTheme.typography.titleSmall)
            Hint(use)
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Image(
                    remember(icon) { icon.asImageBitmap() },
                    null,
                    Modifier.size(minOf(side, 48).dp).checkerboard(4.dp),
                )
            }
        }
    }
}

private fun makeIcon(picture: Bitmap, side: Int, fit: FitMode): FaviconFile {
    val bitmap = picture.placedIn(PixelSize(side, side), fit)
    val file = bitmap.encodedAs(PictureFormat.PNG)
    return FaviconFile(side, bitmap, ExportItem("favicon-${side}x$side.png", PictureFormat.PNG.mimeType, file))
}
