package cv.toolkit.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import cv.toolkit.data.OpenData
import cv.toolkit.transit.GeoBox

/** Marker as the map page expects it. */
internal class MapVehicle(
    val k: String,
    val y: Double,
    val x: Double,
    val c: String,
    val t: String,
    val l: String,
    val b: Float?,
    val train: Boolean,
    val old: Boolean,
)

internal class MapStop(val y: Double, val x: Double, val n: String, val next: Boolean, val passed: Boolean)

internal class MapRoute(val color: String, val encoded: List<String>, val line: List<List<Double>>, val stops: List<MapStop>)

/** Talks to assets/transit_map.html. The last call of each kind is kept for when the page is ready or has to start again. */
internal class TransitMapState {
    private var webView: WebView? = null
    private val calls = LinkedHashMap<String, String>()
    var ready by mutableStateOf(false)
        private set

    fun setVehicles(vehicles: List<MapVehicle>) = call("setVehicles", vehicles)
    fun select(key: String?) = call("select", key)
    fun showRoute(route: MapRoute?) = call("showRoute", route)
    fun showTrail(points: List<Pair<Double, Double>>, color: String) = call("showTrail", points.map { it.toList() }, color)
    fun setMe(latitude: Double, longitude: Double) = call("setMe", latitude, longitude)
    fun flyTo(latitude: Double, longitude: Double, zoom: Int) = call("flyTo", latitude, longitude, zoom)
    fun showBox(box: GeoBox) = call("showBox", box.south, box.west, box.north, box.east)
    fun setDark(dark: Boolean) = call("setDark", dark)

    // Gson escapes <, > and quotes, so text from the feeds stays data.
    private fun call(function: String, vararg arguments: Any?) {
        val script = arguments.joinToString(",", "$function(", ")") { OpenData.gson.toJson(it) }
        val view = webView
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TransitMap(
    state: TransitMapState,
    dark: Boolean,
    onSelect: (String?) -> Unit,
    onMove: (GeoBox) -> Unit,
    modifier: Modifier = Modifier,
) {
    val select by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    LaunchedEffect(dark) { state.setDark(dark) }
    var process by remember { mutableIntStateOf(0) }
    key(process) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    val events = MapEvents(this, { select(it) }, { move(it) })
                    addJavascriptInterface(events, "Android")
                    webViewClient = MapClient(context, state::onReady) { process++ }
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

private const val PAGE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/transit_map.html"

/** Called by the page on a background thread. */
private class MapEvents(private val view: WebView, private val select: (String?) -> Unit, private val move: (GeoBox) -> Unit) {
    @JavascriptInterface
    fun onSelect(key: String) {
        view.post { select(key.ifEmpty { null }) }
    }

    @JavascriptInterface
    fun onMove(south: Double, west: Double, north: Double, east: Double) {
        view.post { move(GeoBox(south, west, north, east)) }
    }
}

private class MapClient(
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
