package cv.toolkit.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class ActionTone {
    /** Filled accent. One per screen: the thing the tool does. */
    PRIMARY,

    /** Soft neutral fill. Everything that sits beside the primary action. */
    SECONDARY,

    /** Soft red fill. Stops, deletes or clears something. */
    DANGER,
}

/**
 * The app's button. A verb, one to three words. [icon] is for actions people know by their symbol
 * (start, stop, save, share, scan); leave it out otherwise. While [loading] it shows a spinner,
 * keeps its size and ignores taps.
 */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ActionTone = ActionTone.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = when (tone) {
        ActionTone.PRIMARY -> ButtonDefaults.buttonColors(
            disabledContainerColor = if (loading) scheme.primary else scheme.surfaceContainerHighest,
            disabledContentColor = if (loading) scheme.onPrimary else scheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
        ActionTone.SECONDARY -> ButtonDefaults.buttonColors(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
            disabledContainerColor = scheme.surfaceVariant,
            disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
        ActionTone.DANGER -> ButtonDefaults.buttonColors(
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            disabledContainerColor = scheme.surfaceVariant,
            disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
    AppButton(onClick = onClick, modifier = modifier, enabled = enabled && !loading, colors = colors) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two or three buttons side by side, equal widths: give each `Modifier.weight(1f)`. */
@Composable
fun ActionRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically, content)
}
