package cv.toolkit.ads

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import cv.toolkit.ui.components.AppCard
import kotlinx.coroutines.delay

/** Off in previews and screenshot tests, where the ads SDK is not available. */
val LocalAdsEnabled = staticCompositionLocalOf { true }

/** An [AdView] plus whether it has anything to show. */
class BannerState internal constructor(val view: AdView, val size: AdSize) {
    var failed by mutableStateOf(false)
        internal set
}

/**
 * One banner that outlives navigation. Creating it once at the root, instead of once per
 * screen, means a tool opens without a blank strip and without spending a new ad request.
 */
@Composable
private fun rememberBanner(key: Any?, size: (Context) -> AdSize): BannerState {
    val context = LocalContext.current
    val state = remember(key) {
        val adSize = size(context)
        val view = AdView(context).apply {
            setAdSize(adSize)
            adUnitId = AdMobManager.AdUnitIds.BANNER
        }
        BannerState(view, adSize).also { banner ->
            view.adListener = object : AdListener() {
                override fun onAdLoaded() { banner.failed = false }
                override fun onAdFailedToLoad(error: LoadAdError) { banner.failed = true }
            }
            view.loadAd(AdRequest.Builder().build())
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> state.view.resume()
                Lifecycle.Event.ON_PAUSE -> state.view.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.view.destroy()
        }
    }
    if (state.failed) {
        // A closed-up banner is detached, so the SDK's own refresh will not run. Retry here.
        LaunchedEffect(state) {
            while (true) {
                delay(60_000)
                state.view.loadAd(AdRequest.Builder().build())
            }
        }
    }
    return state
}

/** Full-width adaptive banner for the bottom of tool screens; hold it at the app root. */
@Composable
fun rememberAnchoredBanner(): BannerState? {
    if (!LocalAdsEnabled.current) return null
    val width = LocalConfiguration.current.screenWidthDp
    return rememberBanner(width) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(it, width) }
}

/**
 * The strip itself. It keeps its full height from the start, so nothing moves under the
 * user's finger when the ad arrives, and closes up if there is no ad to show.
 */
@Composable
fun AnchoredBanner(banner: BannerState, modifier: Modifier = Modifier) {
    if (banner.failed) return
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BannerView(banner, Modifier.padding(top = 4.dp))
    }
}

/** Banner that scrolls with the page, inside a card that says what it is. */
@Composable
fun InlineBannerCard(modifier: Modifier = Modifier) {
    if (!LocalAdsEnabled.current) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = (maxWidth - 24.dp).value.toInt()
        val banner = rememberBanner(width) { AdSize.getInlineAdaptiveBannerAdSize(width, 100) }
        if (!banner.failed) {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Ad",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    BannerView(banner, Modifier, reservedHeight = 100)
                }
            }
        }
    }
}

@Composable
private fun BannerView(banner: BannerState, modifier: Modifier, reservedHeight: Int = banner.size.height) {
    Box(modifier.fillMaxWidth().height(reservedHeight.dp), contentAlignment = Alignment.Center) {
        AndroidView(factory = {
            // The view is reused across compositions, so take it back from its old holder first.
            banner.view.apply { (parent as? ViewGroup)?.removeView(this) }
        })
    }
}
