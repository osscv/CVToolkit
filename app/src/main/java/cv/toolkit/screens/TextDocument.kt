package cv.toolkit.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

// Plumbing shared by the text and the Markdown editor: the open file, undo, and asking before edits are lost.

/** Longest file the editors open. Beyond this every key press becomes slow. */
private const val MAX_FILE_BYTES = 1_000_000

/** The open file and its edits. A ViewModel, so turning the phone neither loses text nor stops a save. */
internal class TextDocument : ViewModel() {
    var value by mutableStateOf(TextFieldValue())
        private set
    var name by mutableStateOf<String?>(null)
        private set
    var uri by mutableStateOf<Uri?>(null)
        private set
    var size by mutableStateOf<Long?>(null)
        private set
    var format by mutableStateOf(TextFormat())
        private set
    var busy by mutableStateOf(false)
        private set
    /** Goes up whenever another text takes the place of the current one. */
    var openings by mutableIntStateOf(0)
        private set
    private var savedText by mutableStateOf<String?>("")
    private val history = EditHistory()
    val search = TextSearch(this)

    val text: String get() = value.text
    val modified: Boolean get() = value.text != savedText
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    /** [single] keeps this edit apart from the typing around it, so undo takes back exactly this. */
    fun edit(next: TextFieldValue, single: Boolean = false) {
        if (next.text != value.text) history.record(value, System.nanoTime() / 1_000_000, single)
        value = next
    }

    fun select(range: TextRange) {
        value = value.copy(selection = range)
    }

    fun undo() {
        value = history.undo(value) ?: return
    }

    fun redo() {
        value = history.redo(value) ?: return
    }

    fun startOver() = show("", null, null, null, TextFormat())

    private fun show(text: String, name: String?, uri: Uri?, size: Long?, format: TextFormat) {
        history.clear()
        value = TextFieldValue(text, TextRange.Zero)
        savedText = text
        this.name = name
        this.uri = uri
        this.size = size
        this.format = format
        openings++
    }

    /** Opens [source] and reports what went wrong, or null. */
    fun open(context: Context, source: Uri, onDone: (String?) -> Unit) = work(onDone) {
        val content = withContext(Dispatchers.IO) {
            keepAccess(context, source)
            val bytes = context.contentResolver.openInputStream(source)?.use { stream ->
                // One byte more than allowed is enough to know that the file is too long.
                val buffer = ByteArray(MAX_FILE_BYTES + 1)
                var length = 0
                while (length < buffer.size) {
                    val count = stream.read(buffer, length, buffer.size - length)
                    if (count < 0) break
                    length += count
                }
                buffer.copyOf(length)
            } ?: throw IOException("No stream")
            if (bytes.size > MAX_FILE_BYTES) throw ToolException("This file is larger than 1 MB, which is too long to edit here.")
            decodeText(bytes) ?: throw ToolException("This doesn't look like a text file.")
        }
        val label = withContext(Dispatchers.IO) { displayNameOf(context, source) }
        show(content.text, label, source, content.size.toLong(), content.format)
    }

    /** Writes the text to [target] and reports what went wrong, or null. */
    fun save(context: Context, target: Uri, onDone: (String?) -> Unit) = work(onDone) {
        val written = text
        val encoded = withContext(Dispatchers.IO + NonCancellable) {
            encodeText(written, format).also { result -> writeToUri(context, target) { it.write(result.bytes) } }
        }
        val label = withContext(Dispatchers.IO) {
            keepAccess(context, target)
            displayNameOf(context, target)
        }
        // Typing may have gone on meanwhile, so only what was written counts as saved.
        savedText = written
        uri = target
        name = label
        size = encoded.bytes.size.toLong()
        format = encoded.format
    }

    /** Writes something made from the text, which leaves the document itself as it is. */
    fun export(context: Context, target: Uri, content: () -> String, onDone: (String?) -> Unit) = work(onDone) {
        withContext(Dispatchers.IO + NonCancellable) {
            val bytes = content().toByteArray()
            writeToUri(context, target) { it.write(bytes) }
        }
    }

    private fun work(onDone: (String?) -> Unit, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            val problem = try {
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: ToolException) {
                e.message
            } catch (_: Exception) {
                "This file can't be reached. It may have been moved or deleted."
            } catch (_: OutOfMemoryError) {
                "There isn't enough memory for this file."
            } finally {
                busy = false
            }
            onDone(problem)
        }
    }

    /** For the case that Android ends the app in the background. Text that is too long to keep is left out. */
    private fun toSaved(): ArrayList<Any?>? =
        if (text.length > MAX_KEPT_CHARS || (text.isEmpty() && uri == null)) null
        else arrayListOf(text, modified, name, uri?.toString(), size, format.charset.name(), format.mark, format.windowsLines)

    private fun fromSaved(state: List<Any?>) {
        if (openings > 0 || text.isNotEmpty()) return
        show(
            state[0] as String,
            state[2] as String?,
            (state[3] as String?)?.let(Uri::parse),
            state[4] as Long?,
            TextFormat(Charset.forName(state[5] as String), state[6] as Boolean, state[7] as Boolean),
        )
        if (state[1] as Boolean) savedText = null
    }

    companion object {
        private const val MAX_KEPT_CHARS = 100_000

        fun saver(document: TextDocument) = Saver<TextDocument, ArrayList<Any?>>(
            save = { it.toSaved() },
            restore = { state -> document.also { it.fromSaved(state) } },
        )
    }
}

/** Lets a file be saved again after the app was restarted. Not every storage app allows it. */
private fun keepAccess(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    } catch (_: SecurityException) {
        // The access that came with picking the file still lasts for this session.
    }
}

/** [key] keeps the documents of different editors apart. */
@Composable
internal fun rememberTextDocument(key: String): TextDocument {
    val document = viewModel<TextDocument>(key = key)
    return rememberSaveable(document, saver = TextDocument.saver(document)) { document }
}

// ─── New, open, save, leave ─────────────────────────────────────────────────

private enum class DocumentStep { NEW, OPEN, LEAVE }

internal class DocumentFiles(
    /** Start over with an empty text. */
    val new: () -> Unit,
    val open: () -> Unit,
    val save: () -> Unit,
    val saveAs: () -> Unit,
    /** Leave the page. Like [new] and [open], this asks first when there are unsaved edits. */
    val leave: () -> Unit,
)

@Composable
internal fun rememberDocumentFiles(
    document: TextDocument,
    snackbar: SnackbarHostState,
    mime: String,
    fallbackName: String,
    onLeave: () -> Unit,
): DocumentFiles {
    val context = LocalContext.current
    // What to go on with once the text is saved or given up.
    var asking by rememberSaveable { mutableStateOf<DocumentStep?>(null) }
    var afterSaving by rememberSaveable { mutableStateOf<DocumentStep?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        notice = null
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) document.open(context, picked) { problem -> notice = problem }
    }

    fun go(step: DocumentStep) {
        when (step) {
            DocumentStep.NEW -> document.startOver()
            // Markdown and code often come without a text type, so every file can be picked.
            DocumentStep.OPEN -> opener.launch(arrayOf("*/*"))
            DocumentStep.LEAVE -> onLeave()
        }
    }

    fun ask(step: DocumentStep) {
        if (document.modified) asking = step else go(step)
    }

    fun finishSave(problem: String?) {
        val next = afterSaving
        afterSaving = null
        notice = problem ?: "Saved"
        if (problem == null && next != null) go(next)
    }

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { picked ->
        if (picked == null) {
            afterSaving = null
        } else {
            document.save(context, picked, ::finishSave)
        }
    }

    fun saveAs() = creator.launch(document.name ?: fallbackName)

    fun save() {
        val target = document.uri
        if (target == null) {
            saveAs()
            return
        }
        document.save(context, target) { problem ->
            // A file that was only shared for reading can still be saved as a copy.
            if (problem == null) finishSave(null) else saveAs()
        }
    }

    asking?.let { step ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Save your changes?") },
            text = { Text("${document.name ?: "This text"} has changes that aren't saved yet.") },
            confirmButton = {
                TextButton(onClick = {
                    asking = null
                    afterSaving = step
                    save()
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { asking = null }) { Text("Cancel") }
                TextButton(onClick = {
                    asking = null
                    go(step)
                }) { Text("Don't save") }
            },
        )
    }

    return DocumentFiles(
        new = { ask(DocumentStep.NEW) },
        open = { ask(DocumentStep.OPEN) },
        save = ::save,
        saveAs = ::saveAs,
        leave = { ask(DocumentStep.LEAVE) },
    )
}

// ─── Undo ───────────────────────────────────────────────────────────────────

/** Earlier and later versions of a text. Quick typing counts as one step until there is a pause. */
internal class EditHistory(private val maxSteps: Int = 50, private val maxChars: Int = 5_000_000) {
    private val past = ArrayDeque<TextFieldValue>()
    private val future = ArrayDeque<TextFieldValue>()
    private var groupStart = 0L
    private var lastEdit = 0L
    private var grouping = false

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /** Call before an edit with the text as it still is. [now] is in milliseconds. */
    fun record(before: TextFieldValue, now: Long, single: Boolean = false) {
        val sameGroup = grouping && !single && now - lastEdit < PAUSE && now - groupStart < LONGEST_GROUP
        if (!sameGroup) {
            past.addLast(before)
            groupStart = now
            while (past.size > maxSteps || (past.size > 1 && past.sumOf { it.text.length } > maxChars)) past.removeFirst()
        }
        lastEdit = now
        grouping = !single
        future.clear()
        update()
    }

    fun undo(current: TextFieldValue): TextFieldValue? = step(past, future, current)

    fun redo(current: TextFieldValue): TextFieldValue? = step(future, past, current)

    private fun step(from: ArrayDeque<TextFieldValue>, to: ArrayDeque<TextFieldValue>, current: TextFieldValue): TextFieldValue? {
        val next = from.removeLastOrNull() ?: return null
        to.addLast(current)
        grouping = false
        update()
        // Half-finished keyboard suggestions belong to the text that is being left.
        return next.copy(composition = null)
    }

    fun clear() {
        past.clear()
        future.clear()
        grouping = false
        update()
    }

    private fun update() {
        canUndo = past.isNotEmpty()
        canRedo = future.isNotEmpty()
    }

    private companion object {
        const val PAUSE = 500L
        const val LONGEST_GROUP = 5000L
    }
}

// ─── Encoding ───────────────────────────────────────────────────────────────

/** How a file writes its text, so that saving doesn't change more than the user did. */
internal data class TextFormat(val charset: Charset = Charsets.UTF_8, val mark: Boolean = false, val windowsLines: Boolean = false)

internal class DecodedText(val text: String, val format: TextFormat, val size: Int)

internal class EncodedText(val bytes: ByteArray, val format: TextFormat)

/** The marks some programs put first in a file to tell its encoding. */
private val byteOrderMarks = listOf(
    Charsets.UTF_8 to byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
    Charsets.UTF_16LE to byteArrayOf(0xFF.toByte(), 0xFE.toByte()),
    Charsets.UTF_16BE to byteArrayOf(0xFE.toByte(), 0xFF.toByte()),
)

/** Text of a file, with plain line breaks, or null when the bytes are something else than text. */
internal fun decodeText(bytes: ByteArray): DecodedText? {
    val marked = byteOrderMarks.firstOrNull { (_, mark) -> bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it] } }
    val charset: Charset
    val raw: String
    if (marked != null) {
        charset = marked.first
        val start = marked.second.size
        raw = String(bytes, start, bytes.size - start, charset)
    } else {
        // Text never contains zero bytes; pictures, archives and apps nearly always do.
        if (bytes.any { it == 0.toByte() }) return null
        val strict = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
        charset = if (strict != null) Charsets.UTF_8 else Charset.forName("windows-1252")
        raw = strict ?: String(bytes, charset)
    }
    val windowsLines = "\r\n" in raw
    val text = raw.replace("\r\n", "\n").replace('\r', '\n')
    return DecodedText(text, TextFormat(charset, marked != null, windowsLines), bytes.size)
}

/** The bytes to save. Falls back to UTF-8 when the old encoding has no way to write a new character. */
internal fun encodeText(text: String, format: TextFormat): EncodedText {
    val used = if (format.charset == Charsets.UTF_8 || format.charset.newEncoder().canEncode(text)) format else format.copy(charset = Charsets.UTF_8, mark = false)
    val body = (if (used.windowsLines) text.replace("\n", "\r\n") else text).toByteArray(used.charset)
    val mark = if (used.mark) byteOrderMarks.firstOrNull { it.first == used.charset }?.second else null
    return EncodedText(if (mark != null) mark + body else body, used)
}

// ─── Editing ────────────────────────────────────────────────────────────────

/** Puts [insert] where the cursor is, in place of the selection. */
internal fun TextFieldValue.withInserted(insert: String): TextFieldValue =
    TextFieldValue(text.replaceRange(selection.min, selection.max, insert), TextRange(selection.min + insert.length))
