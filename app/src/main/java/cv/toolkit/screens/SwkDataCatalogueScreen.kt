package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CkanCatalogue
import cv.toolkit.data.CkanSite
import cv.toolkit.navigation.Screen

@Composable
fun SwkDataCatalogueScreen(navController: NavController) {
    CatalogueView(
        title = stringResource(R.string.swk_data_catalogue_title),
        source = remember { CkanCatalogue(CkanSite.SARAWAK) },
        onBack = { navController.popBackStack() },
        onOpen = { id, title -> navController.navigate(Screen.SwkDatasetViewer.createRoute(id, title)) },
    )
}
