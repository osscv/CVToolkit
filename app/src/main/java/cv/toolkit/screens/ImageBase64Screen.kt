package cv.toolkit.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CodecException
import cv.toolkit.data.ImageData
import cv.toolkit.data.base64Decode
import cv.toolkit.data.base64Encode
import cv.toolkit.data.decodeImage
import cv.toolkit.data.imageExtension
import cv.toolkit.data.readAtMost
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private enum class ImageCodecTab(val label: String) { ENCODE("Image to Base64"), DECODE("Base64 to image") }

private const val MAX_IMAGE_BYTES = 15 * 1024 * 1024

// Android's clipboard and share sheet take about 1 MB, and two bytes per character at worst.
private const val MAX_CLIPBOARD_CHARACTERS = 400_000

// A text field gets slow long before a photo's worth of Base64.
private const val MAX_FIELD_CHARACTERS = 20_000

@Composable
fun ImageBase64Screen(navController: NavController) {
    var tab by rememberSaveable { mutableStateOf(ImageCodecTab.ENCODE) }
    ToolPage(stringResource(R.string.image_base64_title), { navController.popBackStack() }) {
        PillTabs(ImageCodecTab.entries, tab, { tab = it }, label = { it.label })
        if (tab == ImageCodecTab.ENCODE) EncodeImage() else DecodeImage()
    }
}

private class EncodedImage(val name: String, val image: ImageData, val base64: String)

@Composable
private fun EncodeImage() {
    val context = LocalContext.current
    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var encoded by remember { mutableStateOf<EncodedImage?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var asDataUri by rememberSaveable { mutableStateOf(true) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) uri = it }

    LaunchedEffect(uri) {
        val source = uri ?: return@LaunchedEffect
        encoded = null
        problem = null
        try {
            encoded = withContext(Dispatchers.IO) { encodeImage(context, source) }
        } catch (e: CodecException) {
            problem = e.message
        } catch (_: IOException) {
            problem = "This image couldn't be read. It may have been moved or deleted."
        } catch (_: SecurityException) {
            problem = "The app that owns this image doesn't allow reading it. Choose it again."
        }
    }

    PickCard(
        icon = Icons.Filled.Image,
        title = encoded?.name ?: "Choose an image",
        subtitle = if (encoded == null) "Up to 15 MB. It stays on this phone." else "Tap to choose another image",
        onClick = { picker.launch(arrayOf("image/*")) },
    )
    problem?.let { ErrorCard(it) }
    if (uri != null && encoded == null && problem == null) HintText("Converting the image…", Modifier.padding(horizontal = 4.dp))
    encoded?.let { result ->
        val text = remember(result, asDataUri) {
            if (asDataUri) "data:${result.image.mimeType};base64,${result.base64}" else result.base64
        }
        val tooLong = text.length > MAX_CLIPBOARD_CHARACTERS
        val save = rememberTextSaver { text }
        SectionCard(
            title = "Base64",
            trailing = {
                IconButton(onClick = { save(result.name.substringBeforeLast('.') + ".txt") }) {
                    Icon(Icons.Filled.Save, "Save as text file", Modifier.size(20.dp))
                }
                if (!tooLong) CopyButton(text)
            },
        ) {
            Text(
                if (text.length > 400) text.take(400) + "…" else text,
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp),
                style = MonoText.Body,
            )
            val size = "${formatNumber(text.length.toDouble(), 0)} characters"
            HintText(if (tooLong) "$size. That is too long for the clipboard, so save it as a file." else size)
            SwitchRow("Data URI", asDataUri, { asDataUri = it }, subtitle = "Starts with the image type, ready for HTML and CSS")
        }
        ImageDetails(result.image, result.name)
    }
}

@Composable
private fun DecodeImage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by rememberTextInput()
    var image by remember { mutableStateOf<ImageData?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var saveProblem by remember { mutableStateOf(false) }

    LaunchedEffect(input) {
        image = null
        problem = null
        if (input.isBlank()) return@LaunchedEffect
        try {
            image = withContext(Dispatchers.Default) {
                decodeImage(base64Decode(input)) ?: throw CodecException("This is valid Base64, but it isn't an image this phone can show.")
            }
        } catch (e: CodecException) {
            problem = e.message
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { target ->
        val bytes = image?.bytes
        if (target != null && bytes != null) scope.launch { saveProblem = !writeFile(context, target, bytes) }
    }

    SectionCard {
        if (input.length > MAX_FIELD_CHARACTERS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pasted text", style = MaterialTheme.typography.titleSmall)
                    HintText("${formatNumber(input.length.toDouble(), 0)} characters")
                }
                IconButton(onClick = { input = "" }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) }
            }
            problem?.let { ErrorCard(it) }
        } else {
            PasteField(
                value = input,
                onValueChange = { input = it },
                label = "Base64 or data URI",
                placeholder = "data:image/png;base64,iVBORw0…",
                mono = true,
                error = problem,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
        }
    }
    image?.let { result ->
        ImageDetails(result, null) {
            IconButton(onClick = { saver.launch("image.${imageExtension(result.mimeType)}") }) {
                Icon(Icons.Filled.Save, "Save image", Modifier.size(20.dp))
            }
        }
        if (saveProblem) ErrorCard("The image couldn't be saved there. Choose another folder.")
    }
}

@Composable
private fun ImageDetails(image: ImageData, name: String?, action: @Composable () -> Unit = {}) {
    SectionCard(title = "Image", trailing = { action() }) {
        Image(
            image.preview.asImageBitmap(),
            contentDescription = name ?: "Decoded image",
            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(MaterialTheme.shapes.small),
            contentScale = ContentScale.Fit,
        )
        InfoRows(
            listOf(
                "Type" to image.mimeType,
                "Dimensions" to "${image.width} × ${image.height} px",
                "File size" to formatByteSize(image.bytes.size.toLong()),
                "Pixel format" to image.preview.config?.name,
            ),
        )
    }
}

/** Returns a function that asks where to save, then writes [text] there. */
@Composable
private fun rememberTextSaver(text: () -> String): (String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { target ->
        if (target != null) scope.launch { writeFile(context, target, text().toByteArray()) }
    }
    return { launcher.launch(it) }
}

private suspend fun writeFile(context: Context, target: Uri, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(target)?.use { it.write(bytes) } != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private fun encodeImage(context: Context, uri: Uri): EncodedImage {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
    } ?: "image"
    val input = resolver.openInputStream(uri) ?: throw IOException("No stream")
    val bytes = input.use { it.readAtMost(MAX_IMAGE_BYTES) } ?: throw CodecException("This image is larger than 15 MB. Choose a smaller one.")
    // The original file is encoded as it is, so decoding gives back the same bytes.
    val image = decodeImage(bytes) ?: throw CodecException("This phone can't read this kind of image.")
    return EncodedImage(name, image, base64Encode(bytes))
}
