package cv.toolkit.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import cv.toolkit.data.OpenData
import cv.toolkit.data.SgRegion
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.Loader
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.theme.extendedColors
import java.util.Locale

/** A dot on the map. [kind] picks its colour, [text] is what a tap on it shows. */
internal class MapPoint(val y: Double, val x: Double, val kind: Int = 0, val text: String? = null)

/** Talks to assets/sg_map.html. The last call of each kind is kept, in order, for when the page is ready or has to start again. */
internal class SgMapState {
    private var webView: WebView? = null
    private var ready = false
    private val calls = LinkedHashMap<String, String>()

    fun setPoints(points: List<MapPoint>, radius: Double) = call("setPoints", points, radius)
    fun showAll() = call("showAll")
    fun showRegion(region: SgRegion) = call("showArea", region.latitude, region.longitude)
    fun open(latitude: Double, longitude: Double) = call("openPoint", latitude, longitude)
    internal fun setTheme(dark: Boolean, colors: List<String>) = call("setTheme", dark, colors)
    internal fun setInset(bottom: Double) = call("setInset", bottom)

    // Gson escapes <, > and quotes, so text from the feeds stays data.
    private fun call(function: String, vararg arguments: Any) {
        val script = arguments.joinToString(",", "$function(", ")") { OpenData.gson.toJson(it) }
        val view = webView
        // Removed first, so that a repeated call moves behind the ones it builds on.
        calls.remove(function)
        calls[function] = script
        if (ready && view != null) view.evaluateJavascript(script, null)
    }

    internal fun attach(view: WebView) {
        ready = false
        webView = view
    }

    internal fun onReady() {
        ready = true
        calls.values.forEach { webView?.evaluateJavascript(it, null) }
    }

    internal fun detach(view: WebView) {
        if (webView === view) webView = null
    }
}

private fun Color.css(): String = String.format(Locale.US, "#%06x", toArgb() and 0xFFFFFF)

/**
 * A live page about places: the map fills it, [filters] stand above and a card with the answer
 * floats over its lower edge. The map stays usable while the first data loads or after an error.
 */
@Composable
internal fun <T : Any> LiveMapPage(
    title: String,
    onBack: () -> Unit,
    loader: Loader<T>,
    map: SgMapState,
    colors: List<Color>,
    source: String,
    share: @Composable (T) -> Unit,
    filters: @Composable (T) -> Unit = {},
    card: @Composable ColumnScope.(T) -> Unit,
) {
    val dark = extendedColors.isDark
    val density = LocalDensity.current
    LaunchedEffect(dark, colors) { map.setTheme(dark, colors.map { it.css() }) }
    ToolScaffold(
        title = title,
        onBack = onBack,
        actions = {
            loader.data?.let { share(it) }
            IconButton(onClick = loader::reload, enabled = !loader.loading) { Icon(Icons.Filled.Refresh, "Refresh") }
        },
    ) { padding ->
        val data = loader.data
        val error = loader.error
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (data != null) filters(data)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                SgMap(map, Modifier.fillMaxSize())
                AppCard(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { map.setInset(with(density) { it.height.toDp() }.value.toDouble() + 12) }
                        .padding(12.dp)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(3.dp)) {
                        if (loader.loading) LinearProgressIndicator(Modifier.fillMaxSize())
                    }
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (data != null) card(data)
                        when {
                            error != null -> {
                                Text(error, style = MaterialTheme.typography.bodyMedium)
                                ActionButton("Try again", loader::reload, Modifier.fillMaxWidth(), ActionTone.SECONDARY, enabled = !loader.loading)
                            }
                            data == null -> Text("Loading the latest positions", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            "Source: $source",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** What the figure in the floating card is, and when it was read. */
@Composable
internal fun CardHeading(label: String, time: String?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = muted)
        if (time != null) {
            Spacer(Modifier.width(8.dp))
            Text(time, style = MaterialTheme.typography.labelMedium, color = muted)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SgMap(state: SgMapState, modifier: Modifier) {
    var process by remember { mutableIntStateOf(0) }
    key(process) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = SgMapClient(context, state::onReady) { process++ }
                    state.attach(this)
                    loadUrl(PAGE)
                }
            },
            onRelease = {
                state.detach(it)
                it.destroy()
            },
        )
    }
}

private const val PAGE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/sg_map.html"

private class SgMapClient(
    context: Context,
    private val onReady: () -> Unit,
    private val onGone: () -> Unit,
) : WebViewClient() {
    private val assets = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        assets.shouldInterceptRequest(request.url)

    /** Links on the map, such as the OpenStreetMap credit, open in the browser. */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
        return true
    }

    override fun onPageFinished(view: WebView, url: String) = onReady()

    /** Android may end the page's process to free memory. Without an answer here it would end the app too. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onGone()
        return true
    }
}
