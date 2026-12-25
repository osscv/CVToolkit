package cv.toolkit.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NoPhotography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.CameraReading
import cv.toolkit.device.decimalText
import cv.toolkit.device.readCameras
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid

@Composable
fun CameraInfoScreen(navController: NavController) {
    var reads by remember { mutableIntStateOf(0) }
    val scan by rememberReading(reads) { readCameras(it) }
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val cameras = scan?.cameras.orEmpty()
    val camera = cameras.getOrNull(chosen) ?: cameras.firstOrNull()

    ToolPage(
        title = stringResource(R.string.camera_info_title),
        onBack = { navController.popBackStack() },
        actions = {
            if (camera != null) CopyButton(cameraReport(camera), description = "Copy camera info")
            ShareResultAction(cameras.isNotEmpty()) { cameras.joinToString("\n\n", transform = ::cameraReport) }
        },
    ) {
        when {
            scan == null -> LoadingState(message = "Reading camera details")
            scan?.isRefused == true -> ErrorState("The camera service gave no answer. Try again in a moment.", onRetry = { reads++ })
            camera == null -> EmptyState(Icons.Filled.NoPhotography, "No camera", message = "This device has no camera that apps can use.")
            else -> {
                if (cameras.size > 1) {
                    ChipSelector(cameras.indices.toList(), cameras.indexOf(camera), { chosen = it }) { cameraName(cameras, it) }
                }
                HeroStat(
                    label = "${camera.facing} camera",
                    value = camera.megapixels?.let { decimalText(it) } ?: "–",
                    unit = "MP".takeIf { camera.megapixels != null },
                )
                StatGrid(
                    listOf(
                        Stat("Aperture", camera.aperture ?: "–"),
                        Stat("Zoom", camera.zoom ?: "–"),
                        Stat("Stabilization", if (camera.hasOpticalStabilization) "Optical" else "None", note = "In the lens".takeIf { camera.hasOpticalStabilization }),
                        Stat("Flash", if (camera.hasFlash) "Yes" else "No"),
                    ),
                )
                for (group in camera.groups) InfoRowsCard(group.title, group.facts)
            }
        }
    }
}

/** Phones often have several cameras on one side; the view they give tells them apart. */
private fun cameraName(cameras: List<CameraReading>, index: Int): String {
    val camera = cameras[index]
    val twins = cameras.filter { it.facing == camera.facing }
    return when {
        twins.size == 1 -> camera.facing
        camera.equivalentMm != null && twins.count { it.equivalentMm == camera.equivalentMm } == 1 -> "${camera.facing} ${camera.equivalentMm} mm"
        else -> "${camera.facing} ${twins.indexOf(camera) + 1}"
    }
}

private fun cameraReport(camera: CameraReading): String = factsReport("${camera.facing} camera", camera.groups)
