package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BundledCatalogue
import cv.toolkit.data.BundledLists
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.singaporeDatasetCount
import cv.toolkit.navigation.Screen
import cv.toolkit.ui.components.formatNumber

private const val SG_API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

@Composable
fun SgDataCatalogueScreen(navController: NavController) {
    val context = LocalContext.current
    // The catalogue's own API can neither search nor filter, so the list comes with the app.
    val catalogue = remember {
        BundledCatalogue(
            key = "singapore",
            credit = "data.gov.sg",
            searchHint = "Search datasets or agencies",
            topicLabel = "Agency",
            opensOnTopics = true,
            load = { BundledLists.singapore(context) },
        )
    }
    val added by produceState(0) {
        val online = loadOrNull { singaporeDatasetCount(mapOf("x-api-key" to SG_API_KEY)) } ?: 0
        value = online - BundledLists.singapore(context).size
    }
    CatalogueView(
        title = stringResource(R.string.sg_data_catalogue_title),
        source = catalogue,
        onBack = { navController.popBackStack() },
        onOpen = { id, title -> navController.navigate(Screen.SgDatasetViewer.createRoute(id, title)) },
        notice = if (added > 0) "data.gov.sg has ${formatNumber(added.toDouble(), 0)} newer datasets that are not in this list yet." else null,
    )
}
