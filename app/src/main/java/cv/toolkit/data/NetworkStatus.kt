package cv.toolkit.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import java.net.Inet4Address

enum class Transport { WIFI, CELLULAR, ETHERNET, VPN, OTHER, NONE }

data class NetworkStatus(
    val transport: Transport = Transport.NONE,
    val validated: Boolean = false,
    val localIp: String? = null,
    val gateway: String? = null,
    val dns: String? = null,
)

/** The device's active network, updated live. Needs only ACCESS_NETWORK_STATE. */
@Composable
fun rememberNetworkStatus(): State<NetworkStatus> {
    val context = LocalContext.current.applicationContext
    return produceState(NetworkStatus()) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                value = value.copy(
                    transport = caps.transport(),
                    validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
            }

            override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
                val addresses = link.linkAddresses.map { it.address }.filterNot { it.isLoopbackAddress }
                value = value.copy(
                    localIp = (addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull { !it.isLinkLocalAddress })?.hostAddress,
                    gateway = link.routes.firstOrNull { it.isDefaultRoute && it.gateway?.isAnyLocalAddress == false }?.gateway?.hostAddress,
                    dns = link.dnsServers.firstOrNull()?.hostAddress,
                )
            }

            override fun onLost(network: Network) {
                value = NetworkStatus()
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
        awaitDispose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}

private fun NetworkCapabilities.transport() = when {
    hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Transport.VPN
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
    hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
    hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
    else -> Transport.OTHER
}
