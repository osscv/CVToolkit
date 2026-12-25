package cv.toolkit.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.HashAlgorithm
import cv.toolkit.data.fileHashes
import cv.toolkit.data.hashStream
import cv.toolkit.data.matchingHash
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.PickCard
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

private data class PickedFile(val name: String, val size: Long?, val mimeType: String?, val modified: Long?)

@Composable
fun FileHashScreen(navController: NavController) {
    val context = LocalContext.current
    val run = rememberToolRun()
    var file by remember { mutableStateOf<PickedFile?>(null) }
    var hashes by remember { mutableStateOf<Map<HashAlgorithm, String>>(emptyMap()) }
    var progress by remember { mutableFloatStateOf(0f) }
    var problem by remember { mutableStateOf<String?>(null) }
    var expected by rememberSaveable { mutableStateOf("") }
    var uppercase by rememberSaveable { mutableStateOf(false) }

    fun start(uri: Uri) {
        file = null
        hashes = emptyMap()
        problem = null
        progress = 0f
        run.start {
            try {
                val picked = withContext(Dispatchers.IO) { readFileDetails(context, uri) }
                file = picked
                hashes = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
                    var shown = 0f
                    input.use {
                        hashStream(it, fileHashes) { read ->
                            ensureActive()
                            val done = if (picked.size != null && picked.size > 0) read.toFloat() / picked.size else 0f
                            if (done - shown >= 0.01f) {
                                shown = done
                                progress = done
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                problem = "This file couldn't be read. It may have been moved or deleted."
            } catch (_: SecurityException) {
                problem = "The app that owns this file doesn't allow reading it. Pick it again."
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::start) }

    ToolPage(
        title = stringResource(R.string.file_hash_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(hashes.isNotEmpty()) {
                val picked = file
                resultReport(
                    picked?.name ?: "File hashes",
                    listOf("Size" to picked?.size?.let(::exactSize)) + hashes.map { it.key.label to it.value.inCase(uppercase) },
                )
            }
        },
    ) {
        PickCard(
            icon = fileIcon(file?.mimeType),
            title = file?.name ?: "Choose a file",
            subtitle = if (file == null) "Any type and size. It stays on this phone." else "Tap to choose another file",
            onClick = { picker.launch(arrayOf("*/*")) },
        )
        problem?.let { ErrorCard(it) }
        if (run.isRunning) {
            SectionCard(title = "Reading the file") {
                ProgressBar(progress)
                file?.let { picked ->
                    HintText(picked.size?.let { "${(progress * 100).toInt()}% of ${formatByteSize(it)}" } ?: "The size of this file isn't known.")
                }
                RunButton("Stop", running = true, onRun = {}, onStop = {
                    run.stop()
                    file = null
                })
            }
        }
        if (hashes.isNotEmpty()) {
            CompareCard(expected, { expected = it }, hashes)
            HashCard(hashes, uppercase)
            SectionCard { SwitchRow("Uppercase", uppercase, { uppercase = it }) }
        }
        file?.let { picked ->
            InfoRowsCard(
                "File",
                listOf(
                    "Name" to picked.name,
                    "Size" to picked.size?.let(::exactSize),
                    "Type" to picked.mimeType,
                    "Extension" to picked.name.substringAfterLast('.', "").uppercase(Locale.ROOT),
                    "Last modified" to picked.modified?.let(::dayTimeText),
                ),
            )
        }
    }
}

/** Checking a download is what most people need a file hash for. */
@Composable
private fun CompareCard(expected: String, onChange: (String) -> Unit, hashes: Map<HashAlgorithm, String>) {
    val match = matchingHash(expected, hashes)
    SectionCard(title = "Compare") {
        PasteField(
            value = expected,
            onValueChange = onChange,
            label = "Expected hash",
            placeholder = "From the download page",
            mono = true,
            minLines = 1,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        if (expected.isNotBlank()) {
            if (match != null) {
                CheckRow(CheckLevel.GOOD, "The file is intact", "Same as its ${match.label} hash", "Match")
            } else {
                CheckRow(CheckLevel.BAD, "The file is different", "None of the hashes below is the same", "No match")
            }
        }
    }
}

private fun exactSize(bytes: Long): String =
    if (bytes < 1000) formatByteSize(bytes) else "${formatByteSize(bytes)} (${String.format(Locale.getDefault(), "%,d", bytes)} bytes)"

private fun fileIcon(mimeType: String?): ImageVector = when {
    mimeType == null -> Icons.AutoMirrored.Filled.InsertDriveFile
    mimeType.startsWith("image/") -> Icons.Filled.Image
    mimeType.startsWith("video/") -> Icons.Filled.VideoFile
    mimeType.startsWith("audio/") -> Icons.Filled.AudioFile
    mimeType.startsWith("text/") -> Icons.Filled.Description
    "pdf" in mimeType -> Icons.Filled.PictureAsPdf
    listOf("zip", "rar", "tar", "7z", "gzip").any { it in mimeType } -> Icons.Filled.FolderZip
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

private fun readFileDetails(context: Context, uri: Uri): PickedFile {
    var name: String? = null
    var size: Long? = null
    var modified: Long? = null
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            fun column(key: String) = cursor.getColumnIndex(key).takeIf { it >= 0 && !cursor.isNull(it) }
            name = column(OpenableColumns.DISPLAY_NAME)?.let(cursor::getString)
            size = column(OpenableColumns.SIZE)?.let(cursor::getLong)
            modified = column(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let(cursor::getLong)?.takeIf { it > 0 }
        }
    }
    val fileName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "File"
    val mimeType = context.contentResolver.getType(uri)
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase(Locale.ROOT))
    return PickedFile(fileName, size, mimeType, modified)
}
