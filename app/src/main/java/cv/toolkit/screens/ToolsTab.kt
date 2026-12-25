package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cv.toolkit.R
import cv.toolkit.navigation.Tool
import cv.toolkit.navigation.ToolCategory
import cv.toolkit.navigation.ToolRegistry
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.SearchField

/** Every tool, by category. Searching looks through open data as well. */
@Composable
fun ToolsTab(
    query: String,
    onQueryChange: (String) -> Unit,
    category: ToolCategory?,
    onCategoryChange: (ToolCategory?) -> Unit,
    focusSearch: Boolean,
    onSearchFocused: () -> Unit,
    onOpen: (Tool) -> Unit,
) {
    val resources = LocalResources.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            focusRequester.requestFocus()
            onSearchFocused()
        }
    }

    val words = remember(query) { query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val matches: (Tool) -> Boolean = { tool ->
        val text = resources.getString(tool.title) + " " + resources.getString(tool.description)
        words.all { text.contains(it, ignoreCase = true) }
    }
    val searching = words.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        TabTitle(stringResource(R.string.nav_tools))
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.search_all),
            modifier = Modifier.padding(horizontal = 16.dp).focusRequester(focusRequester),
        )
        if (!searching) {
            Spacer(Modifier.height(12.dp))
            ChipSelector(
                options = listOf<ToolCategory?>(null) + ToolCategory.entries,
                selected = category,
                onSelect = onCategoryChange,
                contentPadding = PaddingValues(horizontal = 16.dp),
                leading = { option -> if (option != null) Icon(option.icon, null, Modifier.size(18.dp)) },
                label = { option -> resources.getString(option?.label ?: R.string.category_all) },
            )
        }

        val categories = if (searching || category == null) ToolCategory.entries else listOf(category)
        val groups = categories.map { it.name to (resources.getString(it.label) to it.tools.filter { tool -> !searching || matches(tool) }) } +
            if (!searching) emptyList() else ToolRegistry.countries.map {
                it.name to (resources.getString(it.label) to it.tools.filter(matches))
            }

        val listState = rememberLazyListState()
        LaunchedEffect(category, query) { listState.scrollToItem(0) }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            if (searching && groups.all { it.second.second.isEmpty() }) {
                item { EmptyState(Icons.Filled.SearchOff, stringResource(R.string.no_results, query.trim())) }
            }
            groups.forEach { (key, group) -> toolGroup(key, group.first, group.second, onOpen) }
        }
    }
}
