package cv.toolkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import cv.toolkit.R
import cv.toolkit.data.SgPlace
import cv.toolkit.data.TrafficCamera
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.nearestArea
import cv.toolkit.data.readAreas
import cv.toolkit.data.readCameras
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.MapPreview
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"
private const val CAMERAS_URL = "https://api.data.gov.sg/v1/transport/traffic-images"

/** The feed gives a camera's number and position only, so the nearest town says where it is. */
private fun TrafficCamera.title(areas: Map<String, SgPlace>): String =
    place?.let { nearestArea(it, areas) }?.let { "Near $it" } ?: "Camera $id"

@Composable
fun SgTrafficScreen(navController: NavController) {
    val loader = rememberLiveLoader { refresh -> readCameras(singaporeLive(CAMERAS_URL, API_KEY, refresh)) }
    val areas by produceState(emptyMap<String, SgPlace>()) {
        value = loadOrNull { readAreas(singaporeLive("two-hr-forecast", API_KEY, refresh = false)).places }.orEmpty()
    }
    var query by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val cameras = loader.data.orEmpty()

    DataPage(
        title = stringResource(R.string.sg_traffic_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Land Transport Authority, via data.gov.sg",
        filters = if (cameras.size <= 15) null else {
            { SearchField(query, { query = it }, "Search by town or camera number", container = MaterialTheme.colorScheme.surface) }
        },
    ) { all ->
        val words = query.trim()
        val found = all.filter { words.isEmpty() || it.title(areas).contains(words, ignoreCase = true) || words in it.id }
        if (found.isEmpty()) {
            item(key = "empty") {
                if (words.isEmpty()) EmptyState(Icons.Filled.VideocamOff, "No cameras right now", message = "New pictures usually arrive every few minutes.")
                else EmptyState(Icons.Filled.VideocamOff, "No camera matches “$words”")
            }
        }
        items(found.chunked(2), key = { row -> row.first().id }) { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { camera -> CameraTile(camera, camera.title(areas), Modifier.weight(1f).fillMaxHeight()) { openId = camera.id } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    cameras.find { it.id == openId }?.let { camera -> CameraSheet(camera, camera.title(areas)) { openId = null } }
}

@Composable
private fun CameraTile(camera: TrafficCamera, title: String, modifier: Modifier, onClick: () -> Unit) {
    AppCard(onClick, modifier) {
        CameraPicture(camera, title, Modifier.fillMaxWidth().aspectRatio(16f / 9), ContentScale.Crop)
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(camera.id, singaporeTime(camera.time)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CameraPicture(camera: TrafficCamera, title: String, modifier: Modifier, scale: ContentScale) {
    var failed by remember(camera.image) { mutableStateOf(false) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (failed) {
            Text("Picture didn't load", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AsyncImage(
            model = camera.image,
            contentDescription = "Traffic, $title",
            modifier = Modifier.fillMaxSize(),
            contentScale = scale,
            onError = { failed = true },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraSheet(camera: TrafficCamera, title: String, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            CameraPicture(camera, title, Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(MaterialTheme.shapes.medium), ContentScale.Fit)
            Column {
                InfoRow("Camera", camera.id)
                RowDivider()
                InfoRow("Taken", dateAndTime(camera.time) ?: "–")
                camera.place?.let {
                    RowDivider()
                    InfoRow("Position", "${fixedNumber(it.latitude, 4)}, ${fixedNumber(it.longitude, 4)}")
                }
            }
            camera.place?.let { MapPreview(it.latitude, it.longitude, Modifier.clip(MaterialTheme.shapes.medium), zoom = 14) }
        }
    }
}
