package cv.toolkit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import cv.toolkit.ads.AdMobManager
import cv.toolkit.ads.AnchoredBanner
import cv.toolkit.ads.rememberAnchoredBanner
import cv.toolkit.data.ToolPrefs
import cv.toolkit.navigation.NavGraph
import cv.toolkit.navigation.Screen
import cv.toolkit.navigation.ToolRegistry
import cv.toolkit.ui.theme.findActivity

/** Home has its own in-feed ad; the scanner needs the whole screen for the camera. */
private val routesWithoutBanner = setOf(Screen.Main.route, Screen.QrScanner.route)

/**
 * Everything around the navigation graph: keyboard insets, the one banner shared by all tool
 * screens, the recents list, and the full-screen ad shown when returning home.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoot(navController: NavHostController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    var cameFromTool by remember { mutableStateOf(false) }
    LaunchedEffect(route) {
        if (route == null) return@LaunchedEffect
        if (route == Screen.Main.route) {
            if (cameFromTool) context.findActivity()?.let(AdMobManager::showDueInterstitial)
            cameFromTool = false
        } else {
            cameFromTool = true
            if (ToolRegistry.find(route) != null) ToolPrefs.get(context).recordOpened(route)
        }
    }

    val banner = rememberAnchoredBanner()
    val showBanner = banner != null && !banner.failed &&
        route != null && route !in routesWithoutBanner && !WindowInsets.isImeVisible

    Column(modifier.fillMaxSize().imePadding()) {
        Box(
            Modifier.weight(1f).then(
                // The banner pads for the navigation bar itself.
                if (showBanner) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier,
            ),
        ) {
            NavGraph(navController)
        }
        if (showBanner) AnchoredBanner(banner)
    }
}
