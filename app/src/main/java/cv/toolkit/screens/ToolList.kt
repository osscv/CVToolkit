package cv.toolkit.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cv.toolkit.R
import cv.toolkit.data.ToolPrefs
import cv.toolkit.navigation.Tool
import cv.toolkit.navigation.ToolAccent
import cv.toolkit.navigation.ToolRegistry
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.TintedIcon
import cv.toolkit.ui.theme.extendedColors

@Composable
fun ToolAccent.color(): Color = if (extendedColors.isDark) dark else light

/** Large page title used at the top of the main tabs. */
@Composable
fun TabTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

/** One tool: tap to open, touch and hold to pin. */
@Composable
fun ToolRow(tool: Tool, onOpen: (Tool) -> Unit, modifier: Modifier = Modifier) {
    val prefs = ToolPrefs.get(LocalContext.current)
    val pinned = prefs.isPinned(tool.route)
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(
                onLongClickLabel = stringResource(if (pinned) R.string.unpin_tool else R.string.pin_tool),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    prefs.togglePin(tool.route)
                },
                onClick = { onOpen(tool) },
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIcon(tool.icon, ToolRegistry.accent(tool).color())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(tool.title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(tool.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            if (pinned) Icons.Filled.PushPin else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (pinned) stringResource(R.string.home_pinned) else null,
            modifier = Modifier.size(if (pinned) 16.dp else 20.dp),
            tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
    }
}

/** A titled group of tools drawn as one rounded card, but lazily, row by row. */
fun LazyListScope.toolGroup(key: String, title: String?, tools: List<Tool>, onOpen: (Tool) -> Unit) {
    if (tools.isEmpty()) return
    if (title != null) {
        item(key = "$key-title", contentType = "title") {
            SectionTitle(title, Modifier.padding(top = 18.dp, bottom = 4.dp)) {
                Text(
                    tools.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    itemsIndexed(tools, key = { _, tool -> "$key-${tool.route}" }, contentType = { _, _ -> "tool" }) { index, tool ->
        val first = index == 0
        val last = index == tools.lastIndex
        val corner = MaterialTheme.shapes.large
        val square = CornerSize(0.dp)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = corner.copy(
                topStart = if (first) corner.topStart else square,
                topEnd = if (first) corner.topEnd else square,
                bottomStart = if (last) corner.bottomStart else square,
                bottomEnd = if (last) corner.bottomEnd else square,
            ),
        ) {
            Box {
                ToolRow(tool, onOpen)
                if (!last) RowDivider(Modifier.align(Alignment.BottomCenter).padding(start = 70.dp, end = 14.dp))
            }
        }
    }
}
