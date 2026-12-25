package cv.toolkit.screens

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cv.toolkit.data.CodecException
import cv.toolkit.data.HttpAnswer
import cv.toolkit.data.NamedValue
import cv.toolkit.data.named
import cv.toolkit.data.parseJson
import cv.toolkit.data.statusText
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.OutputCard
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

val headerNames = listOf(
    "Content-Type", "Authorization", "Accept", "Accept-Language", "Accept-Encoding", "Cache-Control", "Cookie", "User-Agent",
    "Referer", "Origin", "X-API-Key", "X-Auth-Token", "X-Requested-With", "If-None-Match", "If-Modified-Since",
)

private val contentTypes = listOf(
    "application/json", "application/x-www-form-urlencoded", "multipart/form-data", "text/plain", "text/html", "text/xml", "application/xml",
)

fun headerValues(name: String): List<String> = when (name.trim().lowercase()) {
    "content-type" -> contentTypes
    "accept" -> listOf("application/json", "text/html", "*/*")
    "authorization" -> listOf("Bearer ")
    "accept-encoding" -> listOf("gzip", "identity")
    "cache-control" -> listOf("no-cache", "no-store")
    "x-requested-with" -> listOf("XMLHttpRequest")
    else -> emptyList()
}

val namedValuesSaver = listSaver<List<NamedValue>, String>(
    save = { pairs -> pairs.flatMap { listOf(it.first, it.second) } },
    restore = { flat -> flat.chunked(2) { it[0] to it[1] } },
)

/** Headers or parameters as rows: tap one to change it, the cross removes it. */
@Composable
fun NamedValueList(
    items: List<NamedValue>,
    onChange: (List<NamedValue>) -> Unit,
    noun: String,
    modifier: Modifier = Modifier,
    nameLabel: String = "Name",
    suggestedNames: List<String> = emptyList(),
    suggestedValues: (String) -> List<String> = { emptyList() },
    problem: (String, String) -> String? = { name, _ -> if (name.isBlank()) "Enter a name." else null },
    moreActions: @Composable RowScope.() -> Unit = {},
) {
    // The position being edited; items.size adds a new one.
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { index, (name, value) ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Edit $noun") { editing = index }.heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        value.ifEmpty { "Empty" },
                        style = MonoText.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onChange(items.filterIndexed { at, _ -> at != index }) }) {
                    Icon(Icons.Filled.Close, "Remove $name", Modifier.size(20.dp))
                }
            }
        }
    }
    ActionRow {
        moreActions()
        ActionButton("Add $noun", { editing = items.size }, Modifier.weight(1f), ActionTone.SECONDARY, Icons.Filled.Add)
    }
    editing?.let { index ->
        NamedValueDialog(
            title = if (index < items.size) "Edit $noun" else "Add $noun",
            initial = items.getOrNull(index) ?: ("" to ""),
            onSave = { pair ->
                onChange(if (index < items.size) items.mapIndexed { at, old -> if (at == index) pair else old } else items + pair)
                editing = null
            },
            onDismiss = { editing = null },
            nameLabel = nameLabel,
            suggestedNames = suggestedNames,
            suggestedValues = suggestedValues,
            problem = problem,
        )
    }
}

@Composable
fun NamedValueDialog(
    title: String,
    initial: NamedValue,
    onSave: (NamedValue) -> Unit,
    onDismiss: () -> Unit,
    nameLabel: String = "Name",
    suggestedNames: List<String> = emptyList(),
    suggestedValues: (String) -> List<String> = { emptyList() },
    problem: (String, String) -> String? = { name, _ -> if (name.isBlank()) "Enter a name." else null },
) {
    var name by remember { mutableStateOf(initial.first) }
    var value by remember { mutableStateOf(initial.second) }
    var error by remember { mutableStateOf<String?>(null) }
    fun save() {
        error = problem(name, value)
        if (error == null) onSave(name.trim() to value.trim())
    }
    val names = suggestedNames.filter { it.contains(name.trim(), ignoreCase = true) && it != name }
    val values = suggestedValues(name).filter { it != value }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(nameLabel) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                )
                if (names.isNotEmpty()) ChipSelector(names, null, { it?.let { chosen -> name = chosen } }, label = { it.orEmpty() })
                AppTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Value") },
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                if (values.isNotEmpty()) ChipSelector(values, null, { it?.let { chosen -> value = chosen } }, label = { it.orEmpty() })
            }
        },
        confirmButton = { TextButton(onClick = ::save) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for a block of text to take over. [onImport] returns what is wrong with it, or null when it was used. */
@Composable
fun ImportTextDialog(
    title: String,
    label: String,
    placeholder: String,
    onImport: (String) -> String?,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            PasteField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = label,
                placeholder = placeholder,
                mono = true,
                maxLines = 8,
                error = error,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                error = onImport(text)
                if (error == null) onDismiss()
            }) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

class MenuAction(val label: String, val run: () -> Unit)

/** Less used actions of a page, behind the three dots in the top bar. */
@Composable
fun MoreMenu(actions: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    onClick = {
                        open = false
                        action.run()
                    },
                )
            }
        }
    }
}

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

private const val SHOWN_BODY = 40_000
private const val FORMATTED_BODY = 400_000

private class BodyText(val text: String?, val isFormatted: Boolean)

private suspend fun readableBody(answer: HttpAnswer): BodyText = withContext(Dispatchers.Default) {
    val text = answer.body.text
    val start = text?.trimStart()?.firstOrNull()
    val mayBeJson = text != null && !answer.body.isCut && text.length <= FORMATTED_BODY && (start == '{' || start == '[')
    val formatted = if (mayBeJson) try {
        parseJson(text.orEmpty()).format(2).text
    } catch (_: CodecException) {
        null
    } else {
        null
    }
    BodyText(formatted ?: text, formatted != null)
}

/** The answer to a request: status first, then body, headers and the way it got there. */
@Composable
fun AnswerCards(answer: HttpAnswer) {
    val requester = remember { BringIntoViewRequester() }
    val body by produceState<BodyText?>(null, answer) { value = readableBody(answer) }
    // The form can be longer than the screen, and the answer would arrive below it unseen.
    LaunchedEffect(answer) { requester.bringIntoView() }

    val size = formatByteSize(answer.body.bytes.size.toLong())
    VerdictCard(
        statusLevel(answer.code),
        answer.status,
        "Answered in ${answer.millis} ms, ${if (answer.body.isCut) "more than $size" else size}, over ${answer.protocol}.",
        Modifier.bringIntoViewRequester(requester),
    )
    body?.let { BodyCard(answer, it) }
    HeadersCard("${answer.headers.size} response headers", answer.headers)
    if (answer.redirects.isNotEmpty()) {
        SectionCard(title = "Redirects") {
            Column {
                answer.redirects.forEach { (code, url) ->
                    InfoRow(statusText(code), url)
                    RowDivider()
                }
                InfoRow("Ended at", answer.url)
            }
        }
    }
}

@Composable
private fun BodyCard(answer: HttpAnswer, body: BodyText) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val type = answer.headers.named("Content-Type")?.substringBefore(';')?.trim()?.takeIf { '/' in it && ' ' !in it } ?: "application/octet-stream"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type)) { target ->
        if (target != null) scope.launch {
            val saved = context.writeBytes(target, answer.body.bytes)
            context.toast(if (saved) "Saved" else "Couldn't save the file")
        }
    }
    val saveButton = @Composable {
        IconButton(onClick = { save.launch("response." + extensionOf(type)) }) {
            Icon(Icons.Filled.Save, "Save to a file", Modifier.size(20.dp))
        }
    }
    val text = body.text
    when {
        answer.body.bytes.isEmpty() -> SectionCard(title = "Body") { HintText("The answer has no body.") }
        text == null -> SectionCard(title = "Body", trailing = { saveButton() }) {
            InfoRow("Type", type)
            HintText("This isn't text, so it can't be shown here. You can save it to a file.")
        }
        else -> OutputCard(
            text = text.take(SHOWN_BODY),
            title = if (body.isFormatted) "JSON body" else "Body",
            actions = { saveButton() },
            footer = if (text.length > SHOWN_BODY) {
                { HintText("Only the beginning is shown. Save it to a file to see all of it.") }
            } else {
                null
            },
        )
    }
}

private fun extensionOf(type: String): String = when {
    "json" in type -> "json"
    "html" in type -> "html"
    "xml" in type && "svg" !in type -> "xml"
    type.startsWith("text/") -> "txt"
    else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "bin"
}

private suspend fun Context.writeBytes(target: Uri, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
    try {
        contentResolver.openOutputStream(target, "wt")?.use { it.write(bytes) } != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/** What was asked and what came back, for sharing. The request's headers stay out: they often hold a key. */
fun answerReport(method: String, answer: HttpAnswer): String {
    val rows = listOf("Status" to answer.status, "Time" to "${answer.millis} ms", "Protocol" to answer.protocol) + answer.headers
    val body = answer.body.text.orEmpty().take(SHOWN_BODY)
    return resultReport("$method ${answer.url}", rows) + if (body.isEmpty()) "" else "\n\n$body"
}
