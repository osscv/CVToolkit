package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import cv.toolkit.data.SingaporeDataset
import java.io.File

@Composable
fun SgDatasetViewerScreen(navController: NavController, datasetId: String, datasetName: String) {
    val context = LocalContext.current
    val source = remember(datasetId) { SingaporeDataset(datasetId, datasetName, File(context.cacheDir, "datasets")) }
    DatasetView(source, datasetName, onBack = { navController.popBackStack() })
}
