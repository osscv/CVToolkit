package cv.toolkit.screens

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Note
import cv.toolkit.data.NoteStore
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.appTextFieldColors
import cv.toolkit.ui.components.shareText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotePadScreen(navController: NavController) {
    val context = LocalContext.current
    val store = remember { NoteStore.get(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var notes by remember { mutableStateOf<List<Note>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loads by remember { mutableIntStateOf(0) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(loads) {
        failed = false
        try {
            notes = store.all()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    fun put(note: Note) {
        notes = notes.orEmpty().filter { it.id != note.id } + note
        store.save(note)
    }

    fun remove(note: Note) {
        notes = notes.orEmpty().filter { it.id != note.id }
        store.delete(note.id)
    }

    fun deleteWithUndo(note: Note) {
        remove(note)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val answer = snackbar.showSnackbar("Note deleted", "Undo", duration = SnackbarDuration.Long)
            if (answer == SnackbarResult.ActionPerformed) put(note)
        }
    }

    val loaded = notes
    val open = openId
    if (open != null && loaded != null) {
        key(open) {
            NoteEditor(
                initial = loaded.firstOrNull { it.id == open } ?: Note(open, "", "", open),
                onSave = ::put,
                onClose = { note ->
                    // Opening a new note and leaving it empty should not leave anything behind.
                    if (note.isBlank) remove(note)
                    openId = null
                },
                onDelete = { note ->
                    openId = null
                    if (note.isBlank) remove(note) else deleteWithUndo(note)
                },
            )
        }
        return
    }

    ToolScaffold(
        stringResource(R.string.note_pad_title),
        { navController.popBackStack() },
        bottomBar = {
            ActionButton(
                "New note",
                {
                    // The time doubles as the id, and as the date of a note that is never changed.
                    openId = System.currentTimeMillis()
                },
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                icon = Icons.Filled.Add,
                enabled = loaded != null,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            failed -> ErrorState("Your notes can't be opened right now.", { loads++ }, Modifier.padding(padding))
            loaded == null -> LoadingState(Modifier.padding(padding))
            loaded.isEmpty() -> EmptyState(
                Icons.AutoMirrored.Filled.StickyNote2,
                "No notes yet",
                Modifier.padding(padding),
                message = "Notes are saved on this phone while you type.",
            )
            else -> NoteList(loaded, query, { query = it }, padding) { openId = it.id }
        }
    }
}

@Composable
private fun NoteList(notes: List<Note>, query: String, onQuery: (String) -> Unit, padding: PaddingValues, onOpen: (Note) -> Unit) {
    val shown = remember(notes, query) { findNotes(notes, query) }
    LazyColumn(
        Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "search") { SearchField(query, onQuery, "Search notes", container = MaterialTheme.colorScheme.surface) }
        if (shown.isEmpty()) {
            item(key = "none") { EmptyState(Icons.Filled.Search, "No matching notes", message = "No note contains “${query.trim()}”.") }
        }
        items(shown, key = { it.id }) { note -> NoteCard(note) { onOpen(note) } }
    }
}

@Composable
private fun NoteCard(note: Note, onOpen: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(headingOf(note), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note.pinned) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(20.dp), tint = muted)
                }
            }
            val preview = previewOf(note)
            if (preview.isNotEmpty()) {
                Text(preview, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(changedText(note.updated), style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

@Composable
private fun NoteEditor(initial: Note, onSave: (Note) -> Unit, onClose: (Note) -> Unit, onDelete: (Note) -> Unit) {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(initial) }
    var title by remember { mutableStateOf(initial.title) }
    var body by remember { mutableStateOf(initial.body) }
    val startTyping = remember { FocusRequester() }

    fun current() = if (title == saved.title && body == saved.body) saved else saved.copy(title = title, body = body, updated = System.currentTimeMillis())

    fun save() {
        val note = current()
        if (note == saved || (note.isBlank && saved.isBlank)) return
        saved = note
        onSave(note)
    }

    fun close() {
        save()
        onClose(saved)
    }

    LaunchedEffect(title, body) {
        delay(500)
        save()
    }
    // Android may end the app any time after this.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() }
    BackHandler { close() }

    ToolScaffold(
        if (initial.isBlank) "New note" else "Edit note",
        { close() },
        actions = {
            IconButton(onClick = {
                saved = current().copy(pinned = !saved.pinned)
                onSave(saved)
            }) {
                if (saved.pinned) Icon(Icons.Filled.PushPin, "Unpin note") else Icon(Icons.Outlined.PushPin, "Pin note")
            }
            IconButton(onClick = { context.shareText(listOf(title, body).filter { it.isNotBlank() }.joinToString("\n\n")) }, enabled = !current().isBlank) {
                Icon(Icons.Filled.Share, "Share note")
            }
            IconButton(onClick = { onDelete(current()) }) { Icon(Icons.Filled.DeleteOutline, "Delete note") }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Has to run next to the field: outside the scaffold it would come before the field exists.
            LaunchedEffect(Unit) { if (initial.isBlank) startTyping.requestFocus() }
            val colors = appTextFieldColors(MaterialTheme.colorScheme.surface)
            AppTextField(
                value = title,
                onValueChange = { title = it.take(200) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = { Text("Title") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                colors = colors,
            )
            AppTextField(
                value = body,
                onValueChange = { body = it.take(NoteStore.MAX_LENGTH) },
                modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(startTyping),
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = { Text("Write something") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = colors,
            )
            Text(
                when {
                    body.length >= NoteStore.MAX_LENGTH -> "This note is full. Go on in a new one."
                    current().isBlank -> "Saved while you type"
                    current() == saved -> "Saved"
                    else -> "Saving"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ─── Notes as text ──────────────────────────────────────────────────────────

/** Pinned notes first, then the ones changed last. Every word of [query] has to appear somewhere. */
internal fun findNotes(notes: List<Note>, query: String): List<Note> {
    val words = query.split(' ', '\n').filter { it.isNotBlank() }
    return notes
        .filter { note -> words.all { note.title.contains(it, ignoreCase = true) || note.body.contains(it, ignoreCase = true) } }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updated })
}

/** The title, or the first line with text when there is none. */
internal fun headingOf(note: Note): String =
    note.title.trim().ifEmpty { note.body.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(200) ?: "Untitled" }

/** The start of the text, without the line that already serves as the heading. */
internal fun previewOf(note: Note): String {
    val lines = note.body.lineSequence().filter { it.isNotBlank() }
    return (if (note.title.isBlank()) lines.drop(1) else lines).take(3).joinToString(" ") { it.trim().take(200) }
}

private fun changedText(time: Long): String =
    if (DateUtils.isToday(time)) SimpleDateFormat("'Today,' HH:mm", Locale.getDefault()).format(Date(time)) else dayText(time)
