package cv.toolkit.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.theme.MonoText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

// Shared by the network tools: running a test, long result lists and the rows in them.

/** Runs a tool's work, one run at a time. A new run waits until the old one has let go. */
@Stable
internal class Runner(private val scope: CoroutineScope) {
    private var job: Job? = null

    var running by mutableStateOf(false)
        private set

    /** [onEnd] runs once on the main thread, whether the work finished, failed or was stopped. */
    fun start(onEnd: () -> Unit = {}, work: suspend CoroutineScope.() -> Unit) {
        // Undispatched, so that a run stopped in the same frame still gets to its `finally`.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val previous = job
            val own = coroutineContext.job
            job = own
            running = true
            try {
                previous?.cancelAndJoin()
                coroutineScope(work)
            } finally {
                if (job === own) running = false
                onEnd()
            }
        }
    }

    /** The button changes back at once; a socket that is still closing does not hold it up. */
    fun stop() {
        job?.cancel()
        running = false
    }
}

@Composable
internal fun rememberRunner(): Runner {
    val scope = rememberCoroutineScope()
    return remember { Runner(scope) }
}

// ─── Page and lists ─────────────────────────────────────────────────────────

private val cardGap = 14.dp

/** A tool page whose results can be long. Fill it with [section] and [cardRows]. */
@Composable
internal fun ListPage(
    title: String,
    onBack: () -> Unit,
    state: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    ToolScaffold(title, onBack, actions = actions) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            content = content,
        )
    }
}

/** One card, or anything else that stands on its own. */
internal fun LazyListScope.section(key: String, content: @Composable () -> Unit) {
    item(key = key, contentType = key) { Box(Modifier.padding(bottom = cardGap)) { content() } }
}

/** One white card whose rows are only built when they scroll into view. */
internal fun <T> LazyListScope.cardRows(
    key: String,
    rows: List<T>,
    rowKey: (T) -> Any,
    header: @Composable ColumnScope.() -> Unit,
    row: @Composable (T) -> Unit,
) {
    item(key = "$key-top", contentType = "card-top") {
        val shape = MaterialTheme.shapes.large.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)
        Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), Arrangement.spacedBy(12.dp), content = header)
        }
    }
    items(rows, key = { "$key-${rowKey(it)}" }, contentType = { key }) { item ->
        Surface(Modifier.fillMaxWidth(), shape = RectangleShape, color = MaterialTheme.colorScheme.surface) { row(item) }
    }
    item(key = "$key-bottom", contentType = "card-bottom") {
        val shape = MaterialTheme.shapes.large.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)
        Surface(
            Modifier.fillMaxWidth().padding(bottom = cardGap).height(12.dp),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            content = {},
        )
    }
}

// ─── Rows ───────────────────────────────────────────────────────────────────

/** Row of a result list. With [onClick] it opens something, normally the actions for its host. */
@Composable
internal fun HostRow(onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Label on the left and an address on the right that opens the actions for it. Fills a card's width. */
@Composable
internal fun AddressRow(label: String, address: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(address, Modifier.weight(1f), style = MonoText.Body, textAlign = TextAlign.End)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            Modifier.padding(start = 4.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ─── Input ──────────────────────────────────────────────────────────────────

/** What a run is about, in place of its settings while it runs and after. */
@Composable
internal fun RunSummary(title: String, detail: String, onEdit: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Change settings", Modifier.size(20.dp)) }
        }
    }
}

/** Field for a whole number, with what may be entered or what is wrong underneath. */
@Composable
internal fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    hint: String? = null,
    error: String? = null,
) {
    AppTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.filter { it in '0'..'9' }.take(6)) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = (error ?: hint)?.let { { Text(it) } },
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        singleLine = true,
    )
}

/** Shown when the user said no to local network access, which Android 17 requires for devices nearby. */
internal const val LOCAL_NETWORK_DENIED =
    "Android blocks devices on your own network until you allow it. Turn on local network access for this app in Android settings, then try again."
