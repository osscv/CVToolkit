package cv.toolkit.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

// Removed once every data screen uses StatGrid.
@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, subtitle: String? = null, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Metric(label, value, modifier, valueColor = valueColor)
}
