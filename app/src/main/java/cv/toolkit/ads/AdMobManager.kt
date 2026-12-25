package cv.toolkit.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.edit
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Full-screen ads.
 *
 * Tools report finished runs through the `track…` functions. Once a tool passes its threshold
 * an interstitial becomes *due*, but it is only shown at a natural break: when the user goes
 * back to the home screen ([showDueInterstitial]). It never covers a result that just arrived.
 *
 * Every entry point may be called from any thread; the ads SDK itself is main-thread only.
 */
object AdMobManager {

    object AdUnitIds {
        const val BANNER = "ca-app-pub-6119901489929327/2561491835"
        const val INTERSTITIAL = "ca-app-pub-6119901489929327/1356329172"
        const val REWARDED = "ca-app-pub-6119901489929327/5207944279"
    }

    private enum class Usage(val key: String, val threshold: Int) {
        IP_LOOKUP("ip_lookup_count", 3),
        PING("ping_count", 5),
        TRACEROUTE("traceroute_count", 5),
        DNS("dns_count", 5),
        PORT_SCAN("port_scan_count", 4),
        DEVICE_DISCOVERY("device_discovery_count", 2),
        DRM_CODES("drm_codes_count", 2),
        DEVICE_INFO("device_info_count", 2),
    }

    private const val PREFS_NAME = "ad_usage_prefs"
    private const val KEY_IP_LOOKUP_REWARDED_COUNT = "ip_lookup_rewarded_count"
    private const val REWARDED_IP_LOOKUP_THRESHOLD = 12

    /** At most one full-screen ad per this interval, however much the tools are used. */
    private const val MIN_INTERVAL_MS = 3 * 60_000L

    /** The SDK rejects interstitials older than an hour. */
    private const val MAX_AD_AGE_MS = 55 * 60_000L

    private val mainHandler = Handler(Looper.getMainLooper())

    private var interstitialAd: InterstitialAd? = null
    private var interstitialLoadedAt = 0L
    private var isLoadingInterstitial = false
    private var interstitialDue = false
    private var lastShownAt = 0L

    private var rewardedAd: RewardedAd? = null
    private var isLoadingRewarded = false

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    /** Starts the SDK. Slow on first run, so call it off the main thread. */
    fun initialize(context: Context) {
        val app = context.applicationContext
        MobileAds.initialize(app) { onMain { loadInterstitialAd(app) } }
    }

    private fun loadInterstitialAd(context: Context) {
        if (SystemClock.elapsedRealtime() - interstitialLoadedAt > MAX_AD_AGE_MS) interstitialAd = null
        if (interstitialAd != null || isLoadingInterstitial) return
        isLoadingInterstitial = true
        InterstitialAd.load(
            context.applicationContext,
            AdUnitIds.INTERSTITIAL,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    interstitialLoadedAt = SystemClock.elapsedRealtime()
                    isLoadingInterstitial = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    isLoadingInterstitial = false
                }
            },
        )
    }

    /** Shows the interstitial if one is due, loaded, and enough time has passed. */
    fun showDueInterstitial(activity: Activity) = onMain {
        if (!interstitialDue || activity.isFinishing || activity.isDestroyed) return@onMain
        val now = SystemClock.elapsedRealtime()
        if (lastShownAt != 0L && now - lastShownAt < MIN_INTERVAL_MS) return@onMain
        val ad = interstitialAd?.takeIf { now - interstitialLoadedAt < MAX_AD_AGE_MS }
        if (ad == null) {
            loadInterstitialAd(activity)
            return@onMain
        }
        interstitialDue = false
        interstitialAd = null
        lastShownAt = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = loadInterstitialAd(activity)
            override fun onAdFailedToShowFullScreenContent(error: AdError) = loadInterstitialAd(activity)
        }
        ad.show(activity)
    }

    private fun track(activity: Activity, usage: Usage) = onMain {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(usage.key, 0) + 1
        val due = count >= usage.threshold
        prefs.edit { putInt(usage.key, if (due) 0 else count) }
        if (due) {
            interstitialDue = true
            loadInterstitialAd(activity)
        }
    }

    fun trackIpLookupUsage(activity: Activity) = track(activity, Usage.IP_LOOKUP)
    fun trackPingUsage(activity: Activity) = track(activity, Usage.PING)
    fun trackTracerouteUsage(activity: Activity) = track(activity, Usage.TRACEROUTE)
    fun trackDnsUsage(activity: Activity) = track(activity, Usage.DNS)
    fun trackPortScanUsage(activity: Activity) = track(activity, Usage.PORT_SCAN)
    fun trackDeviceDiscoveryUsage(activity: Activity) = track(activity, Usage.DEVICE_DISCOVERY)
    fun trackDrmCodesUsage(activity: Activity) = track(activity, Usage.DRM_CODES)
    fun trackDeviceInfoUsage(activity: Activity) = track(activity, Usage.DEVICE_INFO)

    // ── Rewarded ────────────────────────────────────────────────────────────

    /** Counts an IP lookup towards the rewarded prompt; [onShowReward] runs on every 12th. */
    fun trackIpLookupForReward(activity: Activity, onShowReward: () -> Unit, onSkip: () -> Unit) = onMain {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_IP_LOOKUP_REWARDED_COUNT, 0) + 1
        val due = count >= REWARDED_IP_LOOKUP_THRESHOLD
        prefs.edit { putInt(KEY_IP_LOOKUP_REWARDED_COUNT, if (due) 0 else count) }
        if (due) onShowReward() else onSkip()
    }

    fun loadRewardedAd(context: Context) = onMain {
        if (rewardedAd != null || isLoadingRewarded) return@onMain
        isLoadingRewarded = true
        RewardedAd.load(
            context.applicationContext,
            AdUnitIds.REWARDED,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isLoadingRewarded = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    isLoadingRewarded = false
                }
            },
        )
    }

    fun showRewardedAd(activity: Activity, onRewarded: () -> Unit, onDismissed: () -> Unit = {}) = onMain {
        val ad = rewardedAd
        if (ad == null) {
            loadRewardedAd(activity)
            onDismissed()
            return@onMain
        }
        rewardedAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                loadRewardedAd(activity)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                loadRewardedAd(activity)
                onDismissed()
            }
        }
        ad.show(activity) { onRewarded() }
    }

    fun isRewardedAdReady(): Boolean = rewardedAd != null
}
