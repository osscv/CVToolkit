package cv.toolkit.imaging

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.WeakHashMap

/** A finished picture. [write] produces the file and runs off the main thread. */
class ExportItem(val fileName: String, val mimeType: String, val write: (OutputStream) -> Unit) {
    constructor(fileName: String, mimeType: String, bytes: ByteArray) : this(fileName, mimeType, { it.write(bytes) })
}

private const val GALLERY_FOLDER = "CVToolkit"

/**
 * Saves pictures to Pictures/CVToolkit and shares them.
 *
 * From Android 10 the gallery takes files without a permission. Older versions would need the
 * storage permission, so there the system's own "save as" screen asks where to put the file.
 * Sharing hands over a temporary copy, so nothing is left in the gallery that wasn't asked for.
 */
@Stable
class ImageExporter internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    val snackbar: SnackbarHostState,
) {
    var busy by mutableStateOf(false)
        private set

    internal var askForFile: (ExportItem) -> Unit = {}
    internal var askForFolder: () -> Unit = {}

    private class Request(val items: List<ExportItem>) {
        /** Items that have no file yet. */
        var missing = items
    }

    private var waiting: Request? = null
    private val saved = WeakHashMap<ExportItem, Uri>()

    fun save(items: List<ExportItem>) = start(Request(items))

    fun share(items: List<ExportItem>) {
        if (busy || items.isEmpty()) return
        busy = true
        scope.launch {
            val result = try {
                imageWork { withContext(Dispatchers.IO) { copyForSharing(context, items) } }
            } finally {
                busy = false
            }
            result.onSuccess { send(items, it) }.onFailure { show(describeImageProblem(it)) }
        }
    }

    fun show(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    private fun start(request: Request) {
        if (busy || request.items.isEmpty()) return
        busy = true
        scope.launch {
            val resolver = context.contentResolver
            val missing = withContext(Dispatchers.IO) {
                request.items.filter { item -> saved[item]?.let { isThere(resolver, it) } != true }
            }
            request.missing = missing
            when {
                missing.isEmpty() -> finish(request, isNew = false)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> run(request) {
                    for (item in missing) {
                        ensureActive()
                        saved[item] = addToGallery(resolver, item)
                    }
                }
                else -> {
                    busy = false
                    waiting = request
                    try {
                        if (missing.size == 1) askForFile(missing.single()) else askForFolder()
                    } catch (_: ActivityNotFoundException) {
                        waiting = null
                        show("This phone has no file manager to save with.")
                    }
                }
            }
        }
    }

    internal fun onFileChosen(target: Uri?) {
        val request = waiting.also { waiting = null } ?: return
        if (target == null) return
        busy = true
        scope.launch {
            val item = request.missing.single()
            run(request) {
                writeTo(context.contentResolver, target, item)
                saved[item] = target
            }
        }
    }

    internal fun onFolderChosen(tree: Uri?) {
        val request = waiting.also { waiting = null } ?: return
        if (tree == null) return
        busy = true
        scope.launch {
            run(request) {
                val resolver = context.contentResolver
                val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                for (item in request.missing) {
                    ensureActive()
                    val target = DocumentsContract.createDocument(resolver, folder, item.mimeType, item.fileName)
                        ?: throw ImageProblem("Nothing can be saved in that folder. Choose another one.")
                    writeTo(resolver, target, item)
                    saved[item] = target
                }
            }
        }
    }

    private suspend fun run(request: Request, work: suspend CoroutineScope.() -> Unit) {
        val result = try {
            imageWork { withContext(Dispatchers.IO, work) }
        } finally {
            busy = false
        }
        result.onSuccess { finish(request, isNew = true) }.onFailure { show(describeImageProblem(it)) }
    }

    private fun finish(request: Request, isNew: Boolean) {
        busy = false
        val count = request.items.size
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> show(if (count == 1) "Saved" else "$count pictures saved")
            !isNew -> show("Already saved in Pictures/$GALLERY_FOLDER")
            count == 1 -> show("Saved to Pictures/$GALLERY_FOLDER")
            else -> show("$count pictures saved to Pictures/$GALLERY_FOLDER")
        }
    }

    private fun send(items: List<ExportItem>, uris: List<Uri>) {
        val type = items.map { it.mimeType }.distinct().singleOrNull() ?: "image/*"
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = type
        intent.clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, null))
    }
}

private const val SHARED_FOLDER = "shared"
private const val SHARED_KEPT_MS = 60 * 60 * 1000L

/** Writes the pictures to a folder only this app can list. Copies of earlier shares are cleared after an hour. */
private fun copyForSharing(context: Context, items: List<ExportItem>): List<Uri> {
    val now = System.currentTimeMillis()
    val root = File(context.cacheDir, SHARED_FOLDER)
    root.listFiles()?.filter { now - it.lastModified() > SHARED_KEPT_MS }?.forEach { it.deleteRecursively() }
    return items.mapIndexed { index, item ->
        // One folder each, so pictures with the same name don't overwrite each other.
        val folder = File(root, "$now-$index")
        if (!folder.mkdirs()) throw ImageProblem("The file couldn't be created. Try again.")
        val file = File(folder, item.fileName.replace('/', '_'))
        file.outputStream().buffered().use(item.write)
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
}

private fun isThere(resolver: ContentResolver, uri: Uri): Boolean =
    runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { true } }.getOrNull() ?: false

/** The entry stays hidden from other apps until the file is complete, and is removed if writing fails. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun addToGallery(resolver: ContentResolver, item: ExportItem): Uri {
    val entry = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, item.fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$GALLERY_FOLDER")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val uri = resolver.insert(collection, entry) ?: throw ImageProblem("The gallery didn't accept the file. Try again.")
    try {
        writeItem(resolver, uri, item)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
    return uri
}

private fun writeTo(resolver: ContentResolver, target: Uri, item: ExportItem) {
    try {
        writeItem(resolver, target, item)
    } catch (e: Throwable) {
        runCatching { DocumentsContract.deleteDocument(resolver, target) }
        throw e
    }
}

private fun writeItem(resolver: ContentResolver, uri: Uri, item: ExportItem) {
    val stream = resolver.openOutputStream(uri) ?: throw ImageProblem("The file couldn't be created. Try again.")
    stream.buffered().use(item.write)
}

private class CreateImageFile : ActivityResultContract<ExportItem, Uri?>() {
    override fun createIntent(context: Context, input: ExportItem): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.fileName)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

@Composable
fun rememberImageExporter(): ImageExporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = remember(context, scope) { ImageExporter(context, scope, SnackbarHostState()) }
    val file = rememberLauncherForActivityResult(remember { CreateImageFile() }, exporter::onFileChosen)
    val folder = rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenDocumentTree() }, exporter::onFolderChosen)
    SideEffect {
        exporter.askForFile = { file.launch(it) }
        exporter.askForFolder = { folder.launch(null) }
    }
    return exporter
}

/** The two things to do with a finished picture. Both wait while [item] is still being made. */
@Composable
fun SaveShareRow(exporter: ImageExporter, item: ExportItem?, modifier: Modifier = Modifier, saveText: String = "Save") =
    SaveShareRow(exporter, listOfNotNull(item), modifier, saveText)

@Composable
fun SaveShareRow(exporter: ImageExporter, items: List<ExportItem>, modifier: Modifier = Modifier, saveText: String = "Save") {
    ActionRow(modifier) {
        ActionButton(
            "Share",
            onClick = { exporter.share(items) },
            modifier = Modifier.weight(1f),
            tone = ActionTone.SECONDARY,
            icon = Icons.Filled.Share,
            enabled = items.isNotEmpty() && !exporter.busy,
        )
        ActionButton(
            saveText,
            onClick = { exporter.save(items) },
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.Save,
            enabled = items.isNotEmpty(),
            loading = exporter.busy,
        )
    }
}
