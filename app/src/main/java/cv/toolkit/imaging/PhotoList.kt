package cv.toolkit.imaging

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One of several pictures. Only a small copy stays in memory; the file is read again for the result. */
class PickedPhoto(
    val uri: Uri,
    val name: String,
    val fileSize: Long,
    val mimeType: String,
    val size: PixelSize,
    val preview: Bitmap,
)

@Stable
class PhotoList internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val most: Int,
    private val previewPixels: Long,
) {
    val photos = mutableStateListOf<PickedPhoto>()

    /** Files still to be opened. */
    var pending by mutableIntStateOf(0)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    internal var openPicker: () -> Unit = {}
    private var replacing = false
    private var job: Job? = null

    fun replace() {
        replacing = true
        openPicker()
    }

    fun add() {
        replacing = false
        openPicker()
    }

    fun move(from: Int, to: Int) {
        if (from in photos.indices && to in photos.indices) photos.add(to, photos.removeAt(from))
    }

    internal fun open(picked: List<Uri>) {
        if (replacing) {
            job?.cancel()
            photos.clear()
            pending = 0
        }
        val uris = picked.take((most - photos.size - pending).coerceAtLeast(0))
        problem = if (uris.size < picked.size) "Up to $most pictures fit. The rest were left out." else null
        pending += uris.size
        val before = job
        job = scope.launch {
            before?.join()
            var failed = 0
            for (uri in uris) {
                imageWork { openSmall(uri) }.onSuccess { photos += it }.onFailure { failed++ }
                pending--
            }
            if (failed > 0) problem = if (failed == 1) "1 file couldn't be opened." else "$failed files couldn't be opened."
        }
    }

    private fun openSmall(uri: Uri): PickedPhoto {
        val file = queryFile(context.contentResolver, uri)
        val decoded = decodeUpright(context.contentResolver, uri, previewPixels)
        return PickedPhoto(uri, file.name, file.size, decoded.mimeType, decoded.original, decoded.bitmap)
    }
}

@Composable
fun rememberPhotoList(most: Int = 100, previewPixels: Long = 300_000): PhotoList {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = remember(context, scope) { PhotoList(context, scope, most, previewPixels) }
    list.openPicker = rememberPhotosPicker(list::open)
    return list
}

/** Picker, opening state and problems of a tool that works on several pictures. */
@Composable
fun PhotosStep(list: PhotoList, title: String, subtitle: String) {
    list.problem?.let { ErrorCard(it) }
    if (list.photos.isEmpty()) {
        if (list.pending > 0) {
            BusyCard("Opening the photos")
        } else {
            PickCard(Icons.Filled.AddPhotoAlternate, title, onClick = list::replace, subtitle = subtitle)
        }
    }
}

/** The chosen pictures in order. Tapping one offers to move or remove it. */
@Composable
fun PhotoStripCard(list: PhotoList, noun: String = "photo") {
    val photos = list.photos
    var chosen by remember { mutableStateOf<PickedPhoto?>(null) }
    val index = chosen?.let { photos.indexOf(it) } ?: -1
    SectionCard(
        title = if (photos.size == 1) "1 $noun" else "${photos.size} ${noun}s",
        trailing = {
            IconButton(onClick = list::add, enabled = list.pending == 0) {
                Icon(Icons.Filled.AddPhotoAlternate, "Add ${noun}s", Modifier.size(20.dp))
            }
        },
    ) {
        val outline = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEachIndexed { position, photo ->
                val isChosen = position == index
                Thumbnail(
                    photo.preview,
                    "${noun.replaceFirstChar(Char::uppercase)} ${position + 1}, ${photo.name}",
                    Modifier
                        .border(if (isChosen) outline else BorderStroke(2.dp, Color.Transparent), MaterialTheme.shapes.small)
                        .padding(4.dp)
                        .clip(MaterialTheme.shapes.small)
                        .selectable(isChosen, role = Role.RadioButton) { chosen = if (isChosen) null else photo },
                    size = 64.dp,
                )
            }
        }
        when {
            list.pending > 0 -> Hint("Opening ${list.pending} more")
            index < 0 -> Hint("Tap a $noun to move or remove it.")
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1} of ${photos.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { list.move(index, index - 1) }, enabled = index > 0) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Move earlier", Modifier.size(20.dp))
                }
                IconButton(onClick = { list.move(index, index + 1) }, enabled = index < photos.lastIndex) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "Move later", Modifier.size(20.dp))
                }
                IconButton(onClick = { photos.removeAt(index) }) { Icon(Icons.Filled.Delete, "Remove", Modifier.size(20.dp)) }
            }
        }
    }
}

/** One supporting line inside a card. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
