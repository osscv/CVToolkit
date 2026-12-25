package cv.toolkit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import cv.toolkit.BuildConfig
import cv.toolkit.ui.theme.extendedColors
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

private val TILE = 192.dp

/** Tile coordinates of a point on the usual web map, as fractions: (x, y) at [zoom]. */
internal fun tilePosition(latitude: Double, longitude: Double, zoom: Int): Pair<Double, Double> {
    val tiles = 1 shl zoom
    // The square map ends at about 85 degrees.
    val latitudeRadians = Math.toRadians(latitude.coerceIn(-85.0511, 85.0511))
    return (longitude + 180.0) / 360.0 * tiles to (1.0 - asinh(tan(latitudeRadians)) / PI) / 2.0 * tiles
}

/** Turns light map tiles dark while water stays blue and parks stay green. */
private val darkMap = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.52f, -1.29f, -0.13f, 0f, 240f,
            -0.38f, -0.39f, -0.13f, 0f, 240f,
            -0.38f, -1.29f, 0.77f, 0f, 240f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** A still map centred on a point. The ring shows that the point is approximate. */
@Composable
fun MapPreview(latitude: Double, longitude: Double, modifier: Modifier = Modifier, zoom: Int = 9, height: Dp = 170.dp) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val filter = if (extendedColors.isDark) darkMap else null
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height).clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val (x, y) = tilePosition(latitude, longitude, zoom)
        val tiles = 1 shl zoom
        val halfWidth = maxWidth / 2 / TILE
        val halfHeight = maxHeight / 2 / TILE
        for (column in floor(x - halfWidth).toInt()..floor(x + halfWidth).toInt()) {
            for (row in floor(y - halfHeight).toInt()..floor(y + halfHeight).toInt()) {
                if (row !in 0 until tiles) continue
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data("https://tile.openstreetmap.org/$zoom/${column.mod(tiles)}/$row.png")
                        // OpenStreetMap asks apps to identify themselves.
                        .httpHeaders(NetworkHeaders.Builder().set("User-Agent", "CVToolkit/${BuildConfig.VERSION_NAME}").build())
                        .build(),
                    contentDescription = null,
                    modifier = Modifier
                        .offset(maxWidth / 2 + TILE * (column - x).toFloat(), maxHeight / 2 + TILE * (row - y).toFloat())
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .size(TILE),
                    colorFilter = filter,
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(accent.copy(alpha = 0.16f), 44.dp.toPx())
            drawCircle(accent.copy(alpha = 0.55f), 44.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            drawCircle(Color.White, 8.dp.toPx())
            drawCircle(accent, 5.5.dp.toPx())
        }
        Box(
            Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
