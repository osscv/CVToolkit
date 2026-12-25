package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import cv.toolkit.data.CkanDataset
import cv.toolkit.data.CkanSite
import java.io.File

/** [resourceId] is the dataset's id; the page lets the user pick among its files. */
@Composable
fun SwkDatasetViewerScreen(navController: NavController, resourceId: String, datasetName: String) {
    val context = LocalContext.current
    val source = remember(resourceId) { CkanDataset(CkanSite.SARAWAK, resourceId, datasetName, File(context.cacheDir, "datasets")) }
    DatasetView(source, datasetName, onBack = { navController.popBackStack() })
}
