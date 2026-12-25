package cv.toolkit.screens

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.DisplayReading
import cv.toolkit.device.FactGroup
import cv.toolkit.device.aspectRatio
import cv.toolkit.device.decimalText
import cv.toolkit.device.readDisplay
import cv.toolkit.device.refreshRateText
import cv.toolkit.device.yesNo
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import kotlin.math.roundToInt

@Composable
fun DisplayInfoScreen(navController: NavController) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val display by rememberReading(configuration) { readDisplay(it) }

    ToolPage(
        title = stringResource(R.string.display_info_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(display != null) { factsReport("Display", display?.let { displayFacts(it, context, configuration) }.orEmpty()) } },
    ) {
        val screen = display
        if (screen == null) {
            LoadingState()
            return@ToolPage
        }
        HeroStat(label = "Resolution", value = "${screen.heightPx} × ${screen.widthPx}", unit = "px")
        StatGrid(
            listOf(
                Stat("Screen size", screen.diagonalInches?.let { "${decimalText(it)}″" } ?: "–", note = "${aspectRatio(screen.heightPx, screen.widthPx)} shape"),
                Stat("Sharpness", screen.pixelsPerInch?.let { "${it.roundToInt()} ppi" } ?: "–", note = "Pixels per inch"),
                Stat("Refresh rate", screen.refreshRate?.let(::refreshRateText) ?: "–", note = screen.refreshRates.lastOrNull()?.let { "Up to ${refreshRateText(it)}" }),
                Stat("HDR", screen.hdrTypes?.let { if (it.isEmpty()) "No" else "Yes" } ?: "–", note = screen.hdrTypes?.joinToString(", ")?.ifEmpty { "Not supported" }),
            ),
        )
        for (group in displayFacts(screen, context, configuration)) InfoRowsCard(group.title, group.facts)
    }
}

@Suppress("DEPRECATION")
private fun displayFacts(screen: DisplayReading, context: Context, configuration: Configuration): List<FactGroup> = listOf(
    FactGroup(
        "Resolution and size",
        listOf(
            "Resolution" to "${screen.heightPx} × ${screen.widthPx} px",
            "Size in dp" to "${(screen.heightPx / screen.density).roundToInt()} × ${(screen.widthPx / screen.density).roundToInt()} dp",
            "Aspect ratio" to aspectRatio(screen.heightPx, screen.widthPx),
            "Diagonal" to screen.diagonalInches?.let { "${decimalText(it)} inches" },
            "Size class" to when (configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK) {
                Configuration.SCREENLAYOUT_SIZE_SMALL -> "Small"
                Configuration.SCREENLAYOUT_SIZE_NORMAL -> "Normal"
                Configuration.SCREENLAYOUT_SIZE_LARGE -> "Large"
                Configuration.SCREENLAYOUT_SIZE_XLARGE -> "Extra large"
                else -> null
            },
        ),
    ),
    FactGroup(
        "Density",
        listOf(
            "Density" to "${screen.densityDpi} dpi (${screen.densityName})",
            "Scale" to "${decimalText(screen.density.toDouble(), 2)}×",
            "Exact horizontal" to "${decimalText(screen.xDpi.toDouble())} dpi",
            "Exact vertical" to "${decimalText(screen.yDpi.toDouble())} dpi",
            "Font scale" to "${decimalText(configuration.fontScale.toDouble(), 2)}×",
            "Text scale" to "${decimalText(context.resources.displayMetrics.scaledDensity.toDouble(), 2)}×",
        ),
    ),
    FactGroup(
        "Refresh rate and color",
        listOf(
            "Refresh rate now" to screen.refreshRate?.let(::refreshRateText),
            "Supported rates" to screen.refreshRates.joinToString(", ", transform = ::refreshRateText),
            "HDR formats" to screen.hdrTypes?.joinToString(", ")?.ifEmpty { "Not supported" },
            "Wide color" to yesNo(screen.isWideColor),
        ),
    ),
    FactGroup(
        "Current settings",
        listOf(
            "Orientation" to when (configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> "Landscape"
                Configuration.ORIENTATION_PORTRAIT -> "Portrait"
                else -> null
            },
            "Theme" to when (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                Configuration.UI_MODE_NIGHT_YES -> "Dark"
                Configuration.UI_MODE_NIGHT_NO -> "Light"
                else -> null
            },
        ),
    ),
)
