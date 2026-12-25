package cv.toolkit.imaging

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.theme.NumberText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

// ─── Picking ────────────────────────────────────────────────────────────────

private const val NO_PICKER = "This phone has no app to choose pictures with."

/** The one picture a tool works on. A new pick replaces a load that is still running. */
@Stable
class PhotoSource internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val maxPixels: Long,
) {
    var image by mutableStateOf<LoadedImage?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    internal var openPicker: () -> Unit = {}
    private var job: Job? = null

    fun pick() {
        try {
            openPicker()
        } catch (_: ActivityNotFoundException) {
            problem = NO_PICKER
        }
    }

    internal fun open(uri: Uri) {
        job?.cancel()
        loading = true
        problem = null
        job = scope.launch {
            imageWork { loadImage(context, uri, maxPixels) }
                .onSuccess { image = it }
                .onFailure { problem = describeImageProblem(it) }
            loading = false
        }
    }
}

@Composable
fun rememberPhotoSource(maxPixels: Long = workingPixelLimit()): PhotoSource {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val source = remember(context, scope) { PhotoSource(context, scope, maxPixels) }
    val picker = rememberLauncherForActivityResult(remember { ActivityResultContracts.GetContent() }) { uri ->
        uri?.let(source::open)
    }
    SideEffect { source.openPicker = { picker.launch("image/*") } }
    return source
}

/** Opens a picker for several files; [onPicked] is not called when the user backs out. */
@Composable
fun rememberPhotosPicker(onPicked: (List<Uri>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(remember { ActivityResultContracts.GetMultipleContents() }) { uris ->
        if (uris.isNotEmpty()) onPicked(uris)
    }
    return remember(context, picker) {
        {
            try {
                picker.launch("image/*")
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, NO_PICKER, Toast.LENGTH_LONG).show()
            }
        }
    }
}

// ─── Page ───────────────────────────────────────────────────────────────────

/** Tool page with a scrolling column of cards and room for "Saved" messages. */
@Composable
fun ImageToolPage(
    title: String,
    onBack: () -> Unit,
    exporter: ImageExporter? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ToolScaffold(
        title,
        onBack,
        actions = actions,
        snackbarHost = { exporter?.let { SnackbarHost(it.snackbar) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** Top bar actions for a result that can be passed on as text. */
@Composable
fun CopyShareActions(text: String) {
    val context = LocalContext.current
    IconButton(onClick = { context.copyText(text) }) { Icon(Icons.Filled.ContentCopy, "Copy all") }
    IconButton(onClick = { context.shareText(text) }) { Icon(Icons.Filled.Share, "Share") }
}

/** First step of every one-picture tool: asks for the photo, shows that it is opening, or why it could not. */
@Composable
fun PhotoStep(source: PhotoSource, subtitle: String, title: String = "Choose a photo") {
    source.problem?.let { ErrorCard(it) }
    if (source.image != null) return
    if (source.loading) {
        BusyCard("Opening the photo")
    } else {
        PickCard(Icons.Filled.AddPhotoAlternate, title, onClick = source::pick, subtitle = subtitle)
    }
}

/** Same shape as [PickCard], so nothing jumps while a file is opened. */
@Composable
fun BusyCard(text: String, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp).heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp) }
            Spacer(Modifier.width(14.dp))
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
    }
}

// ─── Showing pictures ───────────────────────────────────────────────────────

/** Large preview with the file underneath and a button to swap it for another photo. */
@Composable
fun PhotoCard(
    source: PhotoSource,
    image: LoadedImage,
    modifier: Modifier = Modifier,
    details: String = image.details,
    picture: @Composable () -> Unit = { PictureBox(image.preview, "Chosen photo") },
) {
    AppCard(modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { picture() }
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    image.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                image.note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (source.loading) {
                Box(Modifier.size(48.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
            } else {
                IconButton(onClick = source::pick) { Icon(Icons.Filled.PhotoLibrary, "Choose another photo", Modifier.size(20.dp)) }
            }
        }
    }
}

/**
 * Picture at its own shape, as wide as the card allows and no taller than [maxHeight]. The area
 * [modifier] and [overlay] get is exactly the picture, so touch positions map straight onto it.
 * [backdrop] fills the space beside a narrow one.
 */
@Composable
fun PictureBox(
    bitmap: Bitmap,
    description: String?,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 340.dp,
    backdrop: Color = MaterialTheme.colorScheme.surfaceVariant,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val picture = remember(bitmap) { bitmap.asImageBitmap() }
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(backdrop),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(max = maxHeight)
                .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                .then(if (bitmap.hasAlpha()) Modifier.checkerboard() else Modifier)
                .then(modifier),
        ) {
            Image(picture, description, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            overlay()
        }
    }
}

/** The usual sign for "nothing here" behind transparent pictures. */
@Composable
fun Modifier.checkerboard(square: Dp = 8.dp): Modifier {
    val light = MaterialTheme.colorScheme.surface
    val dark = MaterialTheme.colorScheme.surfaceContainerHighest
    return drawBehind {
        drawRect(light)
        val side = square.toPx()
        var row = 0
        while (row * side < size.height) {
            var column = row % 2
            while (column * side < size.width) {
                val corner = Offset(column * side, row * side)
                drawRect(dark, corner, Size(minOf(side, size.width - corner.x), minOf(side, size.height - corner.y)))
                column += 2
            }
            row++
        }
    }
}

private enum class CompareView { RESULT, ORIGINAL, BOTH }

/** Switches between the result, the original and both next to each other. */
@Composable
fun ComparePictures(
    original: Bitmap,
    result: Bitmap?,
    resultName: String,
    originalPicture: @Composable () -> Unit = { PictureBox(original, "Original photo") },
) {
    var view by rememberSaveable { mutableStateOf(CompareView.RESULT) }
    PillTabs(CompareView.entries, view, onSelect = { view = it }) {
        when (it) {
            CompareView.RESULT -> resultName
            CompareView.ORIGINAL -> "Original"
            CompareView.BOTH -> "Side by side"
        }
    }
    val shown = result ?: original
    when (view) {
        CompareView.RESULT -> PictureBox(shown, "$resultName photo")
        CompareView.ORIGINAL -> originalPicture()
        CompareView.BOTH -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Original" to original, resultName to shown).forEach { (name, picture) ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PictureBox(picture, "$name photo", maxHeight = 260.dp)
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Small square picture for rows and strips. */
@Composable
fun Thumbnail(bitmap: Bitmap, description: String?, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Image(
        remember(bitmap) { bitmap.asImageBitmap() },
        description,
        modifier.size(size).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant),
        contentScale = ContentScale.Crop,
    )
}

// ─── Work that follows the settings ─────────────────────────────────────────

/** @property upToDate false while the value for the newest settings is still being made */
class Computed<T>(val value: T?, val upToDate: Boolean, val problem: String?) {
    /** The value, but only when it matches what is on screen. */
    val current: T? get() = value.takeIf { upToDate }
}

private class Finished<S, T>(val settings: S, val value: T?, val problem: String?)

/**
 * Keeps [compute]'s result in step with [settings], off the main thread. While one run is busy
 * only the newest settings wait, so dragging a slider updates steadily instead of piling up work.
 * A new [source] starts from nothing. [settleMs] waits for typing or dragging to pause first.
 */
@Composable
fun <S, T : Any> rememberComputed(
    source: Any?,
    settings: S,
    settleMs: Long = 0,
    compute: suspend CoroutineScope.(S) -> T?,
): Computed<T> {
    var finished by remember(source) { mutableStateOf<Finished<S, T>?>(null) }
    val newest by rememberUpdatedState(settings)
    val work by rememberUpdatedState(compute)
    LaunchedEffect(source) {
        snapshotFlow { newest }.conflate().collect {
            if (settleMs > 0) delay(settleMs)
            val wanted = newest
            if (finished?.let { it.settings == wanted } == true) return@collect
            imageWork { work(wanted) }
                .onSuccess { finished = Finished(wanted, it, null) }
                .onFailure { finished = Finished(wanted, null, describeImageProblem(it)) }
        }
    }
    val last = finished
    return Computed(last?.value, last != null && last.settings == settings, last?.problem)
}

// ─── Small controls ─────────────────────────────────────────────────────────

/** Before and after sizes with the change in words. */
@Composable
fun SizeChangeCard(before: Long, after: Long?, beforeLabel: String, afterLabel: String, busy: Boolean) {
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SizeFigure(beforeLabel, formatBytes(before), Modifier.weight(1f))
            SizeFigure(afterLabel, after?.let(::formatBytes) ?: "–", Modifier.weight(1f))
        }
        Text(
            when {
                busy -> "Working out the new size"
                after == null -> "Check the settings above"
                else -> describeSizeChange(before, after)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SizeFigure(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = NumberText.Medium, maxLines = 1)
    }
}

/** Width and height in pixels. With [keepShape] one follows the other, going by [shape]. */
@Composable
fun SizeFields(
    width: String,
    height: String,
    shape: PixelSize?,
    keepShape: Boolean,
    onSizeChange: (width: String, height: String) -> Unit,
    onKeepShapeChange: (Boolean) -> Unit,
    keepShapeNote: String? = null,
) {
    fun side(typed: String) = typed.toIntOrNull()?.takeIf { it > 0 }
    val problem = outputSizeProblem(width, height)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PixelField("Width", width, problem != null, ImeAction.Next, Modifier.weight(1f)) { typed ->
                val follows = if (keepShape) side(typed)?.let { shape?.heightFor(it) } else null
                onSizeChange(typed, follows?.toString() ?: height)
            }
            PixelField("Height", height, problem != null, ImeAction.Done, Modifier.weight(1f)) { typed ->
                val follows = if (keepShape) side(typed)?.let { shape?.widthFor(it) } else null
                onSizeChange(follows?.toString() ?: width, typed)
            }
        }
        if (problem != null) {
            Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
    SwitchRow(
        "Keep proportions",
        keepShape,
        onCheckedChange = { keep ->
            onKeepShapeChange(keep)
            if (keep) side(width)?.let { shape?.heightFor(it) }?.let { onSizeChange(width, it.toString()) }
        },
        subtitle = keepShapeNote,
    )
}

@Composable
fun PixelField(
    label: String,
    value: String,
    isError: Boolean,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    onValueChange: (String) -> Unit,
) {
    AppTextField(
        value,
        onValueChange = { typed -> onValueChange(typed.filter { it in '0'..'9' }.take(5)) },
        modifier = modifier,
        label = { Text(label) },
        suffix = { Text("px") },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        singleLine = true,
    )
}

class Swatch(val name: String, val color: Color)

/** Picks one of a few named colours. */
@Composable
fun SwatchRow(label: String, swatches: List<Swatch>, selected: Color, onSelect: (Color) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(
                swatches.firstOrNull { it.color == selected }?.name ?: "Custom",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            swatches.forEach { swatch ->
                val isSelected = swatch.color == selected
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .selectable(isSelected, role = Role.RadioButton) { onSelect(swatch.color) }
                        .semantics { contentDescription = swatch.name },
                    contentAlignment = Alignment.Center,
                ) {
                    ColorDot(swatch.color, Modifier.size(34.dp)) {
                        if (isSelected) {
                            val ink = if (swatch.color.luminance() > 0.4f) Color.Black else Color.White
                            Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = ink)
                        }
                    }
                }
            }
        }
    }
}

/** Round sample of a colour, with a hairline so white and black stay visible on any card. */
@Composable
fun ColorDot(color: Color, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    Box(
        modifier.clip(CircleShape).background(color).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
