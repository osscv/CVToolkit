package cv.toolkit.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Field that opens a bottom sheet to pick one option. Replaces dropdown menus: the list
 * uses the full width, long lists get a search box, and the current choice is ticked.
 */
@Composable
fun <T> SelectField(
    label: String,
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    placeholder: String = "Select",
    optionSupporting: (T) -> String? = { null },
    optionLabel: (T) -> String = { it.toString() },
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val value = selected?.let(optionLabel) ?: placeholder
    Surface(
        onClick = { open = true },
        modifier = modifier.semantics { contentDescription = "$label: $value" },
        enabled = enabled && options.isNotEmpty(),
        shape = MaterialTheme.shapes.medium,
        color = if (LocalOnCard.current) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        border = if (LocalOnCard.current) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) {
        SelectSheet(
            title = label,
            options = options,
            selected = selected,
            onSelect = onSelect,
            onDismiss = { open = false },
            optionSupporting = optionSupporting,
            optionLabel = optionLabel,
        )
    }
}

/** The sheet behind [SelectField]; use directly when the trigger is a chip or a toolbar button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SelectSheet(
    title: String,
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    optionSupporting: (T) -> String? = { null },
    optionLabel: (T) -> String = { it.toString() },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = options.size <= 8)
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val searchable = options.size > 12
    val shown = remember(options, query) {
        if (query.isBlank()) options
        else options.filter {
            optionLabel(it).contains(query.trim(), ignoreCase = true) ||
                optionSupporting(it)?.contains(query.trim(), ignoreCase = true) == true
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (options.indexOf(selected) - 2).coerceAtLeast(0),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp),
        )
        if (searchable) {
            SearchField(query, { query = it }, "Search", Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.navigationBarsPadding(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "Nothing matches “$query”",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(shown) { _, option ->
                val isSelected = option == selected
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = isSelected, role = Role.RadioButton) {
                                onSelect(option)
                                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                            }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(optionLabel(option), style = MaterialTheme.typography.titleSmall)
                            optionSupporting(option)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (isSelected) {
                            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/** Horizontally scrolling single-choice chips, for filters whose options are worth seeing at once. */
@Composable
fun <T> ChipSelector(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    enabled: Boolean = true,
    leading: (@Composable (T) -> Unit)? = null,
    label: (T) -> String = { it.toString() },
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            AppFilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                enabled = enabled,
                leadingIcon = leading?.let { { it(option) } },
                label = { Text(label(option)) },
            )
        }
    }
}

/** Segmented pill for two to four short, mutually exclusive options. */
@Composable
fun <T> PillTabs(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable (T) -> Unit)? = null,
    label: (T) -> String = { it.toString() },
) {
    AppSegmentedRow(modifier) {
        options.forEach { option ->
            AppSegment(
                selected = option == selected,
                onClick = { onSelect(option) },
                enabled = enabled,
                icon = icon?.let { { it(option) } },
            ) { Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    /** Use the surface colour when the field stands on the page instead of on a card or sheet. */
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    AppTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = if (value.isEmpty()) null else {
            { IconButton(onClick = { onValueChange("") }) { Icon(Icons.Filled.Close, "Clear search") } }
        },
        singleLine = true,
        shape = CircleShape,
        colors = appTextFieldColors(container),
    )
}
