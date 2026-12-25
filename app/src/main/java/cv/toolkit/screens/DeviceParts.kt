package cv.toolkit.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cv.toolkit.device.FactGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs [block] while the page is on screen: it stops in the background and starts again on return. */
@Composable
fun WhileVisible(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, block) }
}

/** What [read] finds out about the phone, off the main thread. Null until it is done. */
@Composable
fun <T : Any> rememberReading(vararg keys: Any?, read: (Context) -> T): State<T?> {
    val context = LocalContext.current
    return produceState<T?>(null, *keys) { value = withContext(Dispatchers.IO) { read(context) } }
}

/** Fact groups as one shareable text. */
fun factsReport(heading: String, groups: List<FactGroup>): String = resultReport(
    heading,
    groups.flatMap { group ->
        val facts = group.facts.filter { !it.second.isNullOrBlank() }
        if (facts.isEmpty()) emptyList() else listOf("" to "\n${group.title}") + facts
    },
)

/** Opens the first of the system settings [pages] this phone has. */
fun Context.openSettingsPage(vararg pages: String) {
    val intents = pages.map { Intent(it) } + Intent(Settings.ACTION_SETTINGS)
    for (intent in intents) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: RuntimeException) {
            // Not on this phone, or closed to other apps: try the next page.
        }
    }
}

/** This app's page in the settings, the only place to allow a permission after it was refused twice. */
fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: RuntimeException) {
        openSettingsPage()
    }
}
