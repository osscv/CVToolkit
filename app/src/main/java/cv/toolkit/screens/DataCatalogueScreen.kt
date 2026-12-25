package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BundledCatalogue
import cv.toolkit.data.BundledLists
import cv.toolkit.data.MalaysiaDataset
import java.io.File

@Composable
fun DataCatalogueScreen(navController: NavController) {
    val context = LocalContext.current
    // Id and title of the open dataset. Back returns to the list, where it was left.
    var opened by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val pages = rememberSaveableStateHolder()
    fun close() {
        opened?.let { pages.removeState(it.first) }
        opened = null
    }
    BackHandler(enabled = opened != null, onBack = ::close)

    val dataset = opened
    if (dataset == null) {
        val catalogue = remember {
            BundledCatalogue(
                key = "malaysia",
                credit = "data.gov.my and OpenDOSM",
                searchHint = "Search datasets",
                topicLabel = "Topic",
                load = { BundledLists.malaysia(context) },
            )
        }
        pages.SaveableStateProvider("list") {
            CatalogueView(
                title = stringResource(R.string.data_catalogue_title),
                source = catalogue,
                onBack = { navController.popBackStack() },
                onOpen = { id, title -> opened = id to title },
            )
        }
    } else {
        val (id, title) = dataset
        pages.SaveableStateProvider(id) {
            val source = remember(id) { MalaysiaDataset(id, title, File(context.cacheDir, "datasets")) }
            DatasetView(source, title, onBack = ::close)
        }
    }
}
