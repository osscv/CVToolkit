package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.extendedColors

/** How a check turned out. The colour always comes with the icon and a word. */
enum class CheckLevel(val icon: ImageVector) {
    GOOD(Icons.Filled.CheckCircle),
    WARNING(Icons.Filled.Warning),
    BAD(Icons.Filled.Error),
    INFO(Icons.Filled.Info),
}

@Composable
fun checkColor(level: CheckLevel): Color = when (level) {
    CheckLevel.GOOD -> extendedColors.success
    CheckLevel.WARNING -> extendedColors.warning
    CheckLevel.BAD -> extendedColors.danger
    CheckLevel.INFO -> extendedColors.info
}

/** The answer first: a large status mark, the verdict and one sentence that explains it. */
@Composable
fun VerdictCard(
    level: CheckLevel,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val color = checkColor(level)
    SectionCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), Alignment.Center) {
                Icon(level.icon, null, Modifier.size(30.dp), tint = color)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        extra?.invoke(this)
    }
}

/** One check in a list: what was looked at, what was found, and the outcome as a word. */
@Composable
fun CheckRow(level: CheckLevel, title: String, detail: String, status: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckContent(level, title, detail, status)
    }
}

/** What is in a [CheckRow], for rows that open something. */
@Composable
fun RowScope.CheckContent(level: CheckLevel, title: String, detail: String, status: String) {
    Icon(level.icon, null, Modifier.size(20.dp), tint = checkColor(level))
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.width(8.dp))
    StatusBadge(status, checkColor(level), showDot = false)
}
